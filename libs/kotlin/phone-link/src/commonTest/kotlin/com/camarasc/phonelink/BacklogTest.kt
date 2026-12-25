package com.camarasc.phonelink

import com.camarasc.contracts.PacketType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BacklogTest {
    private val backlog = Backlog()

    private fun frame(
        ms: Long,
        keyframe: Boolean = false,
    ) = OutgoingPacket(PacketType.VIDEO_FRAME, ByteArray(1), ms * 1000, keyframe)

    private fun drain() = generateSequence { backlog.next() }.toList()

    @Test
    fun `con buena red todo sale en orden`() {
        val times = (0L..4L).map { it * 33 }
        times.forEach { assertEquals(Outcome.QUEUED, backlog.add(frame(it))) }
        assertEquals(times, drain().map { it.timeUs / 1000 })
        assertEquals(0, backlog.droppedFrames)
    }

    @Test
    fun `si se junta demasiado tira lo pendiente y espera un cuadro completo`() {
        (0L..4L).forEach { backlog.add(frame(it * 33, keyframe = it == 0L)) }
        backlog.add(OutgoingPacket(PacketType.JSON, ByteArray(0)))
        assertEquals(Outcome.OVERFLOWED, backlog.add(frame(200)))
        assertEquals(Outcome.DROPPED, backlog.add(frame(233)))
        assertEquals(Outcome.QUEUED, backlog.add(frame(266, keyframe = true)))
        assertEquals(Outcome.QUEUED, backlog.add(frame(300)))
        val sent = drain()
        assertEquals(listOf(PacketType.JSON, PacketType.VIDEO_FRAME, PacketType.VIDEO_FRAME), sent.map { it.type })
        assertEquals(266_000, sent[1].timeUs)
        assertEquals(7, backlog.droppedFrames)
    }

    @Test
    fun `del audio atrasado se tira lo más viejo`() {
        repeat(60) { backlog.add(OutgoingPacket(PacketType.AUDIO_CHUNK, ByteArray(0), it.toLong())) }
        assertEquals((10L..59L).toList(), drain().map { it.timeUs })
    }

    @Test
    fun `la calidad baja enseguida y sube despacio hasta lo pedido`() {
        val governor = BitrateGovernor(10_000)
        assertTrue(governor.onOverflow(0))
        assertEquals(7_000, governor.currentKbps)
        assertFalse(governor.onCalm(1_000_000))
        assertTrue(governor.onCalm(5_000_000))
        assertEquals(8_050, governor.currentKbps)
        (2..5).forEach { governor.onCalm(it * 5_000_000L) }
        assertEquals(10_000, governor.currentKbps)
        assertFalse(governor.onCalm(60_000_000))
    }
}
