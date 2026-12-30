package com.camarasc.link.adapters

import com.camarasc.link.ports.UsbPhones
import java.io.Closeable
import java.io.IOException
import java.util.logging.Logger
import kotlin.concurrent.thread

/** Vigila los teléfonos conectados por USB y avisa cuando llega uno. */
class AdbUsbPhones(
    private val adb: AdbClient,
    private val server: AdbServer,
    private val log: Logger,
    private val onPlugged: (String) -> Unit,
) : UsbPhones,
    Closeable {
    @Volatile private var open = true

    @Volatile private var tracking: Closeable? = null

    @Volatile override var present = emptySet<String>()
        private set
    private val worker = thread(name = "usb", isDaemon = true) { watch() }

    override fun invite(
        serial: String,
        port: Int,
        invitation: String,
    ) {
        try {
            adb.reverse(serial, port)
            val installed = adb.shell(serial, "pm path $PACKAGE").startsWith("package:")
            if (installed) adb.shell(serial, "am start -a android.intent.action.VIEW -d '$invitation' $PACKAGE")
            log.info(if (installed) "Se invitó a un teléfono por USB" else "El teléfono por USB no tiene la app")
        } catch (problem: IOException) {
            log.warning("No se pudo invitar al teléfono por USB: ${problem.message}")
        }
    }

    override fun close() {
        open = false
        worker.interrupt()
        tracking?.close()
        server.stopIfOurs()
    }

    private fun watch() {
        try {
            while (open) {
                if (!adb.isRunning()) server.start()
                try {
                    adb.trackDevices({ tracking = it }) { ready ->
                        val arrived = ready - present
                        present = ready
                        arrived.forEach(onPlugged)
                    }
                } catch (_: IOException) {
                    present = emptySet()
                }
                Thread.sleep(RETRY_MS)
            }
        } catch (_: InterruptedException) {
            // Se está cerrando.
        }
    }

    companion object {
        private const val PACKAGE = "com.camarasc"
        private const val RETRY_MS = 3_000L
    }
}
