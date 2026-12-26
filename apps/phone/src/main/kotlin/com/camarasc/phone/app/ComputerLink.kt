package com.camarasc.phone.app

import com.camarasc.contracts.PhoneMessage
import com.camarasc.contracts.Rejection
import com.camarasc.phone.BuildConfig
import com.camarasc.phone.adapters.ComputerStore
import com.camarasc.phonelink.Computer
import com.camarasc.phonelink.PhoneSession
import com.camarasc.phonelink.SavedComputer
import com.camarasc.phonelink.SessionEnd
import java.io.Closeable
import kotlin.concurrent.thread

/** Busca la PC por todos los caminos que conoce y, si la conexión se corta, vuelve a empezar. */
class ComputerLink(
    private val store: ComputerStore,
    private val events: Events,
) : Closeable {
    interface Events {
        fun onConnected(
            session: PhoneSession,
            computer: SavedComputer,
            byCable: Boolean,
        )

        fun onDisconnected()

        fun onRejected(reason: Rejection)

        /** Los mensajes de la PC durante la conexión. */
        val media: PhoneSession.Listener
    }

    @Volatile private var open = true

    @Volatile private var current: PhoneSession? = null
    private val worker = thread(name = "enlace") { keepConnected() }

    /** Hay una invitación nueva: se deja lo que se estaba haciendo y se usa. */
    fun restart() {
        current?.close()
        worker.interrupt()
    }

    override fun close() {
        open = false
        restart()
    }

    private fun keepConnected() {
        while (open) {
            store.computer?.hostsToTry()?.forEach(::tryHost)
            try {
                Thread.sleep(RETRY_MS)
            } catch (_: InterruptedException) {
                // Alguien llamó a restart(): no hay que esperar.
            }
        }
    }

    private fun tryHost(host: String) {
        val computer = store.computer?.takeIf { open } ?: return
        val hello =
            PhoneMessage.Hello(
                deviceId = store.deviceId,
                deviceName = store.deviceName,
                appVersion = BuildConfig.VERSION_NAME,
                code = computer.code,
                key = computer.key,
            )
        val listener = Welcoming(host, computer)
        val session = PhoneSession(Computer(host, computer.port, computer.pin), hello, listener)
        listener.session = session
        current = session
        val end = session.run()
        if (listener.welcomed) events.onDisconnected()
        if (end is SessionEnd.Rejected && store.forget(listener.computer)) events.onRejected(end.reason)
    }

    private inner class Welcoming(
        private val host: String,
        computer: SavedComputer,
    ) : PhoneSession.Listener by events.media {
        /** Lo que se sabe de la PC con la que se habla. */
        var computer = computer
            private set
        lateinit var session: PhoneSession
        var welcomed = false
            private set

        override fun onWelcome(welcome: PhoneMessage.Welcome) {
            welcomed = true
            computer = computer.after(welcome, host).also { store.computer = it }
            events.onConnected(session, computer, byCable = host == SavedComputer.USB_HOST)
        }
    }

    private companion object {
        const val RETRY_MS = 1_000L
    }
}
