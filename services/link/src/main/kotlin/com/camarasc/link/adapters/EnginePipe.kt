package com.camarasc.link.adapters

import com.camarasc.link.ports.MediaSink
import java.io.Closeable
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/** La tubería por la que el motor recibe el video. Se reconecta sola. */
class EnginePipe(
    private val path: String,
    /** El motor acaba de llegar y no sabe nada: hay que volver a presentarle los teléfonos. */
    private val onConnected: () -> Unit,
) : MediaSink,
    Closeable {
    private var pipe: FileOutputStream? = null
    private var nextAttempt = System.nanoTime()

    /** Intenta conectar si hace falta. Lo llama un reloj, para que un motor caído no frene a los teléfonos. */
    fun keepConnected() {
        val isNew = synchronized(this) { pipe == null && connect() }
        if (isNew) onConnected()
    }

    @Synchronized
    override fun send(
        bytes: ByteArray,
        length: Int,
    ) {
        try {
            pipe?.write(bytes, 0, length)
        } catch (_: IOException) {
            close()
        }
    }

    @Synchronized
    override fun close() {
        try {
            pipe?.close()
        } catch (_: IOException) {
            // Ya estaba cortada.
        }
        pipe = null
    }

    private fun connect(): Boolean {
        if (System.nanoTime() < nextAttempt) return false
        nextAttempt = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(RETRY_MS)
        pipe =
            try {
                FileOutputStream(path)
            } catch (_: IOException) {
                null // El motor todavía no abre.
            }
        return pipe != null
    }

    private companion object {
        const val RETRY_MS = 200L
    }
}
