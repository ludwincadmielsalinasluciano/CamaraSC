package com.camarasc.studio.adapters

import com.camarasc.contracts.AppState
import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.Role
import com.camarasc.servicekit.ControlClient
import com.camarasc.servicekit.DataFolder
import com.camarasc.studio.ports.Control
import kotlin.concurrent.thread

/** Conexión con `control`. Si no está abierto lo abre, y si se cae lo vuelve a abrir. */
class ControlKeeper(
    private val folder: DataFolder,
    listener: Control.Listener,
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
    private val keeper = thread(name = "control-keeper", isDaemon = true) { keepOpen() }

    override fun send(message: ControlMessage) {
        client.send(message)
    }

    override fun close() {
        open = false
        keeper.interrupt()
        client.close()
    }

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
            ProcessBuilder(ProgramFiles.serviceCommand("control"))
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
        builder.environment()[DataFolder.ENVIRONMENT] = folder.root.toString()
        builder.environment()["JAVA_TOOL_OPTIONS"] = SMALL_JVM
        builder.start()
    }

    private companion object {
        const val CHECK_MS = 100L

        /** Si `control` ya estaba abierto, se conecta en mucho menos que esto. */
        const val PATIENCE_MS = 900L
        const val START_TIME_MS = 5_000L

        /** Los servicios guardan muy poco: con esto cada uno ocupa una fracción de lo normal. */
        const val SMALL_JVM = "-Xms16m -Xmx192m -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
    }
}
