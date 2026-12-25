package com.camarasc.phonelink

import com.camarasc.contracts.PacketType

enum class Outcome {
    QUEUED,

    /** Se tiró: depende de un cuadro que ya no se mandará. */
    DROPPED,

    /** Se juntó demasiado. Hace falta un cuadro completo y menos calidad. */
    OVERFLOWED,
}

/**
 * Lo que espera a salir por la red. Si se junta demasiado video lo tira completo: es mejor saltar que atrasarse.
 * No es segura entre hilos; quien la usa pone el candado.
 */
class Backlog(
    private val maxVideoUs: Long = MAX_VIDEO_US,
    private val maxAudioPackets: Int = MAX_AUDIO_PACKETS,
) {
    private val pending = ArrayDeque<OutgoingPacket>()
    private var waitingKeyframe = false
    var droppedFrames = 0
        private set

    val isEmpty get() = pending.isEmpty()

    fun next(): OutgoingPacket? = pending.removeFirstOrNull()

    /** Para respuestas que miden tiempo: salen antes que todo lo demás. */
    fun addFirst(packet: OutgoingPacket) = pending.addFirst(packet)

    fun add(packet: OutgoingPacket): Outcome =
        when (packet.type) {
            PacketType.VIDEO_FRAME -> addVideo(packet)
            PacketType.AUDIO_CHUNK -> addAudio(packet)
            else -> Outcome.QUEUED.also { pending.addLast(packet) }
        }

    private fun addVideo(packet: OutgoingPacket): Outcome {
        if (waitingKeyframe && !packet.keyframe) {
            droppedFrames++
            return Outcome.DROPPED
        }
        val oldest = pending.firstOrNull { it.type == PacketType.VIDEO_FRAME }
        val overflowed = oldest != null && packet.timeUs - oldest.timeUs > maxVideoUs
        if (overflowed) {
            droppedFrames += pending.count { it.type == PacketType.VIDEO_FRAME }
            pending.removeAll { it.type == PacketType.VIDEO_FRAME }
        }
        waitingKeyframe = overflowed && !packet.keyframe
        if (waitingKeyframe) droppedFrames++ else pending.addLast(packet)
        return if (overflowed) Outcome.OVERFLOWED else Outcome.QUEUED
    }

    private fun addAudio(packet: OutgoingPacket): Outcome {
        val full = pending.count { it.type == PacketType.AUDIO_CHUNK } >= maxAudioPackets
        if (full) pending.remove(pending.first { it.type == PacketType.AUDIO_CHUNK })
        pending.addLast(packet)
        return if (full) Outcome.DROPPED else Outcome.QUEUED
    }

    private companion object {
        const val MAX_VIDEO_US = 150_000L
        const val MAX_AUDIO_PACKETS = 50
    }
}
