package com.camarasc.studio.adapters

import com.camarasc.contracts.AppState
import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.Role
import com.camarasc.servicekit.ControlClient
import com.camarasc.servicekit.DataFolder
import com.camarasc.studio.ports.Control
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Conexión con `control`. Si no está abierto lo abre, y si se cae lo vuelve a abrir. */
class ControlKeeper(
    private val folder: DataFolder,
    listener: Control.Listener,
    private val command: List<String> = ProgramFiles.serviceCommand("control"),
    /** Cuánto se espera a un `control` recién abierto antes de darlo por perdido. */
    private val answerLimitMs: Long = 15_000,
) : Control {
    private val client =
        ControlClient(
            folder,
            Role.STUDIO,
            object : ControlClient.Listener {
                override fun onState(state: AppState) = listener.onState(state)

                override fun onLost() = listener.onLost()
            },
        )

    @Volatile private var open = true

    /** El `control` que abrió esta ventana. Nulo si ya había uno. */
    @Volatile private var launched: Process? = null
    private val keeper = thread(name = "control-keeper", isDaemon = true) { keepOpen() }

    override fun send(message: ControlMessage) {
        client.send(message)
    }

    override fun close() {
        open = false
        keeper.interrupt()
        client.close()
    }

    /**
     * Un `control` recién abierto tarda unos segundos en contestar. Si no se le esperara, terminaría de abrir solo, con
     * sus servicios, y nadie lo cerraría.
     */
    override fun shutDown() {
        open = false
        keeper.interrupt()
        keeper.join()
        val child = launched
        val asked = waitUntil({ if (child?.isAlive == true) answerLimitMs else PATIENCE_MS }) { client.send(ControlMessage.Shutdown) }
        if (asked) waitUntil({ CLOSE_LIMIT_MS }) { !client.isConnected && child?.isAlive != true }
        if (child?.isAlive == true) child.killTree()
        client.close()
    }

    private fun waitUntil(
        limitMs: () -> Long,
        done: () -> Boolean,
    ): Boolean {
        val start = System.nanoTime()
        while (!done()) {
            if (TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) > limitMs()) return false
            Thread.sleep(CHECK_MS)
        }
        return true
    }

    /** Primero la lista: al cerrar el de arriba se pierde de vista a los que abrió. */
    private fun Process.killTree() = (listOf(toHandle()) + descendants().toList()).forEach(ProcessHandle::destroyForcibly)

    private fun keepOpen() {
        try {
            while (open) {
                Thread.sleep(CHECK_MS)
                if (client.lostForMs < PATIENCE_MS) continue
                launch()
                Thread.sleep(START_TIME_MS)
            }
        } catch (_: InterruptedException) {
            // Se está cerrando.
        }
    }

    private fun launch() {
        val builder =
            ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
        builder.environment()[DataFolder.ENVIRONMENT] = folder.root.toString()
        builder.environment()["JAVA_TOOL_OPTIONS"] = SMALL_JVM
        launched = builder.start()
    }

    private companion object {
        const val CHECK_MS = 100L

        /** Si `control` ya estaba abierto, se conecta en mucho menos que esto. */
        const val PATIENCE_MS = 900L
        const val START_TIME_MS = 5_000L
        const val CLOSE_LIMIT_MS = 6_000L

        /** Los servicios guardan muy poco: con esto cada uno ocupa una fracción de lo normal. */
        const val SMALL_JVM = "-Xms16m -Xmx192m -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
    }
}
