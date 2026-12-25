package com.camarasc.framebus

import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.VarHandle

enum class FrameFormat(
    internal val code: Int,
) {
    NV12(1),
    BGRA(2),
    PCM_S16(3),
}

/** Un cuadro copiado del bus. En audio: width = muestras, height = canales. */
class SharedFrame(
    val sequence: Long,
    val width: Int,
    val height: Int,
    val format: FrameFormat,
    val data: ByteArray,
)

/** Lector de un bus de cuadros. Contrato: contracts/frame-bus.md */
class SharedFrames(
    private val name: String,
) : AutoCloseable {
    private var region: Region? = null

    /** Espera hasta [timeoutMs] un cuadro nuevo; siempre entrega el más reciente. Nulo si no llegó. */
    fun next(timeoutMs: Int): SharedFrame? {
        val current = region ?: Region.open(name).also { region = it }
        if (current == null) {
            Thread.sleep(timeoutMs.toLong()) // Quien escribe todavía no abre.
            return null
        }
        val frame = current.next(timeoutMs)
        if (frame == null && !current.writerIsAlive()) close() // Puede volver con otra memoria.
        return frame
    }

    override fun close() {
        region?.close()
        region = null
    }

    companion object {
        const val PROGRAM = "Local\\CamaraSC.Program"
        const val PREVIEW = "Local\\CamaraSC.Preview"
        const val AUDIO = "Local\\CamaraSC.Audio"
    }
}

private class Region(
    private val mapping: MemorySegment,
    private val view: MemorySegment,
    private val events: List<MemorySegment>,
) : AutoCloseable {
    private val slotCount = view.get(JAVA_INT, SLOT_COUNT)
    private val slotBytes = view.get(JAVA_INT, SLOT_BYTES)
    private val slotStride = (SLOT_HEADER_BYTES + slotBytes + ALIGNMENT - 1) / ALIGNMENT * ALIGNMENT
    private var last = 0L

    fun next(timeoutMs: Int): SharedFrame? {
        view.set(JAVA_LONG, READER_BEAT, SharedMemory.uptimeMs())
        if (latest() == last) SharedMemory.await(events[((last + 1) % 2).toInt()], timeoutMs)
        val sequence = latest()
        if (sequence == last) return null
        return copy(sequence)?.also { last = sequence }
    }

    fun writerIsAlive() = SharedMemory.uptimeMs() - view.get(JAVA_LONG, WRITER_BEAT) < STALE_MS

    private fun latest() = longs.getAcquire(view, LATEST) as Long

    /** Nulo si el escritor pasó por encima mientras se copiaba. */
    private fun copy(sequence: Long): SharedFrame? {
        val slot = view.asSlice(HEADER_BYTES + sequence % slotCount * slotStride, slotStride)
        val guard = longs.getAcquire(slot, 0L) as Long
        val bytes = slot.get(JAVA_INT, DATA_BYTES)
        val format = FrameFormat.entries.find { it.code == slot.get(JAVA_INT, FORMAT) }
        if (guard % 2 != 0L || bytes !in 1..slotBytes || format == null) return null
        val width = slot.get(JAVA_INT, WIDTH)
        val height = slot.get(JAVA_INT, HEIGHT)
        val data = slot.asSlice(SLOT_HEADER_BYTES, bytes.toLong()).toArray(JAVA_BYTE)
        VarHandle.acquireFence()
        val untouched = longs.getAcquire(slot, 0L) as Long == guard
        return if (untouched) SharedFrame(sequence, width, height, format, data) else null
    }

    override fun close() {
        SharedMemory.unmap(view)
        (events + mapping).forEach(SharedMemory::close)
    }

    companion object {
        private const val MAGIC = 0x42435343
        private const val VERSION = 1
        private const val VERSION_AT = 4L
        private const val HEADER_BYTES = 64L
        private const val SLOT_COUNT = 8L
        private const val SLOT_BYTES = 12L
        private const val LATEST = 16L
        private const val WRITER_BEAT = 24L
        private const val READER_BEAT = 48L

        private const val SLOT_HEADER_BYTES = 64L
        private const val WIDTH = 32L
        private const val HEIGHT = 36L
        private const val FORMAT = 44L
        private const val DATA_BYTES = 48L
        private const val ALIGNMENT = 64L

        private const val STALE_MS = 1_000L
        private val longs = JAVA_LONG.varHandle()

        /** Nulo si no existe o no es de esta versión. */
        fun open(name: String): Region? {
            val events = listOfNotNull(SharedMemory.openEvent("$name.Even"), SharedMemory.openEvent("$name.Odd"))
            val mapping = SharedMemory.openMapping(name)
            val view = mapping?.let(SharedMemory::map)
            val known = view != null && view.get(JAVA_INT, 0) == MAGIC && view.get(JAVA_INT, VERSION_AT) == VERSION
            if (known && events.size == 2) return Region(mapping, view, events)
            view?.let(SharedMemory::unmap)
            (events + listOfNotNull(mapping)).forEach(SharedMemory::close)
            return null
        }
    }
}
