package com.camarasc.control.app

import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.Role
import com.camarasc.control.adapters.WebSocketApi
import com.camarasc.control.domain.ControlState
import com.camarasc.control.domain.after
import com.camarasc.control.domain.maySend
import com.camarasc.control.ports.ChoicesStore
import com.camarasc.control.ports.ServiceLauncher
import com.camarasc.control.ports.ServiceSpec
import com.camarasc.servicekit.DataFolder
import com.camarasc.servicekit.RunInfo
import java.nio.file.Files
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.logging.Logger

/**
 * Guarda el estado, lo reparte y cuida a los demás servicios.
 * Todos los cambios pasan por un solo hilo, así que nunca hay dos a la vez.
 */
class ControlService(
    private val folder: DataFolder,
    private val store: ChoicesStore,
    services: List<ServiceSpec>,
    launcher: ServiceLauncher,
    private val log: Logger,
) : WebSocketApi.Listener {
    private val loop = Executors.newSingleThreadScheduledExecutor { Thread(it, "control") }
    private val token = newToken()
    private val api = WebSocketApi(token, this)
    private val supervisor =
        Supervisor(services, launcher, loop, log) { statuses -> update { copy(services = statuses) } }
    private val closed = CountDownLatch(1)
    private var savePending = false

    @Volatile private var published = ControlMessage.State(revision = 0, state = ControlState().toAppState())
    private var state = ControlState(choices = store.load())

    fun start() {
        val port = api.open()
        RunInfo(port, token).save(folder)
        loop.execute(supervisor::start)
        log.info("Listo en el puerto $port")
    }

    /** Se bloquea hasta que alguien pida cerrar todo. */
    fun awaitClose() = closed.await()

    override fun greeting() = published

    override fun onMessage(
        from: Role,
        message: ControlMessage,
    ) {
        if (from.maySend(message)) loop.execute { update { after(message) } }
    }

    private fun update(change: ControlState.() -> ControlState) {
        val next = state.change()
        if (next == state) return
        val previous = state
        state = next
        published = ControlMessage.State(published.revision + 1, next.toAppState())
        api.publish(published)
        if (next.choices != previous.choices) saveSoon()
        if (next.closing && !previous.closing) shutDown()
    }

    /** Mover un control manda muchos cambios seguidos: se guarda solo el último. */
    private fun saveSoon() {
        if (savePending) return
        savePending = true
        loop.schedule(::saveNow, SAVE_DELAY_MS, TimeUnit.MILLISECONDS)
    }

    private fun saveNow() {
        if (!savePending) return
        savePending = false
        try {
            store.save(state.choices)
        } catch (problem: java.io.IOException) {
            log.warning("No se pudo guardar lo elegido: ${problem.message}")
        }
    }

    private fun shutDown() {
        log.info("Cerrando")
        saveNow()
        supervisor.stop(PATIENCE_MS)
        Files.deleteIfExists(folder.runFile)
        api.stop(API_STOP_MS)
        loop.shutdownNow()
        closed.countDown()
    }

    private companion object {
        const val SAVE_DELAY_MS = 500L
        const val PATIENCE_MS = 3_000L
        const val API_STOP_MS = 500
        const val TOKEN_BYTES = 32

        fun newToken(): String {
            val bytes = ByteArray(TOKEN_BYTES).also(SecureRandom()::nextBytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }
    }
}
