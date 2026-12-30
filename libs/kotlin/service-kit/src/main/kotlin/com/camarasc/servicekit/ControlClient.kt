package com.camarasc.servicekit

import com.camarasc.contracts.AppState
import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.Role
import com.camarasc.contracts.parseControlMessage
import com.camarasc.contracts.toJson
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import java.io.Closeable
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Conexión con `control`. Si se corta, vuelve a intentarlo sola. La ventana sigue a cualquier `control`; un servicio,
 * solo al que lo abrió: si se quedara con otro, ese no sabría que existe y abriría uno repetido.
 */
class ControlClient(
    private val folder: DataFolder,
    private val role: Role,
    private val listener: Listener,
) : Closeable {
    interface Listener {
        fun onState(state: AppState)

        fun onConnected() = Unit

        fun onLost() = Unit
    }

    @Volatile private var open = true

    @Volatile private var live: Connection? = null

    @Volatile private var lastSeen = System.nanoTime()

    @Volatile private var replaced = false
    private var owner: RunInfo? = null
    private val worker = thread(name = "control-client", isDaemon = true) { keepConnected() }

    val isConnected get() = live != null

    /** Cuánto lleva sin poder hablar con `control`. */
    val lostForMs: Long get() = if (isConnected) 0 else TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - lastSeen)

    /** El `control` que abrió este servicio ya no está. Hay que irse, para que el nuevo lo vuelva a abrir. */
    val isOrphan: Boolean get() = role != Role.STUDIO && (replaced || lostForMs > ALONE_LIMIT_MS)

    /** Falso si no hay conexión; el mensaje se pierde, porque al volver llega el estado completo. */
    fun send(message: ControlMessage): Boolean {
        val current = live?.takeIf { it.isOpen } ?: return false
        current.send(message.toJson())
        return true
    }

    override fun close() {
        open = false
        worker.interrupt()
        live?.close()
    }

    private fun keepConnected() {
        try {
            while (open) {
                RunInfo.load(folder)?.let { if (isMine(it)) stayWith(Connection(it)) }
                Thread.sleep(RETRY_MS)
            }
        } catch (_: InterruptedException) {
            // Se está cerrando.
        }
    }

    private fun isMine(found: RunInfo): Boolean {
        val mine = owner ?: found.also { owner = it }
        replaced = found != mine
        return role == Role.STUDIO || !replaced
    }

    private fun stayWith(candidate: Connection) {
        if (!candidate.connectBlocking(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)) return candidate.close()
        listener.onConnected()
        candidate.closed.await()
        listener.onLost()
    }

    private inner class Connection(
        info: RunInfo,
    ) : WebSocketClient(URI("ws://127.0.0.1:${info.port}/?token=${info.token}")) {
        val closed = CountDownLatch(1)

        init {
            isTcpNoDelay = true
            isDaemon = true
            connectionLostTimeout = 0 // Dentro de la PC, si el otro programa se cierra se nota al instante.
        }

        /** Primero el saludo: `control` ignora lo que llega de quien todavía no dijo quién es. */
        override fun onOpen(handshake: ServerHandshake) {
            send(ControlMessage.Hello(role).toJson())
            live = this
        }

        override fun onMessage(message: String) {
            (parseControlMessage(message) as? ControlMessage.State)?.let { listener.onState(it.state) }
        }

        override fun onClose(
            code: Int,
            reason: String,
            remote: Boolean,
        ) {
            if (live === this) {
                lastSeen = System.nanoTime()
                live = null
            }
            closed.countDown()
        }

        override fun onError(problem: Exception) = Unit // Siempre le sigue onClose.
    }

    private companion object {
        const val RETRY_MS = 300L
        const val CONNECT_TIMEOUT_MS = 2_000L
        const val ALONE_LIMIT_MS = 10_000L
    }
}
