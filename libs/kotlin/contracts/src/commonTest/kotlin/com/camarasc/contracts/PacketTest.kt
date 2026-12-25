package com.camarasc.contracts

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PacketTest {
    @Test
    fun `la cabecera se escribe byte por byte como dice el contrato`() {
        val bytes = ByteArray(PacketHeader.BYTES)
        PacketHeader(
            PacketType.VIDEO_FRAME,
            length = 0x01020304,
            timeUs = 0x1122334455667788,
            keyframe = true,
            source = 0x0A0B,
        ).writeTo(bytes)
        val expected = listOf(3, 1, 0x0B, 0x0A, 4, 3, 2, 1, 0x88, 0x77, 0x66, 0x55, 0x44, 0x33, 0x22, 0x11)
        assertContentEquals(expected.map { it.toByte() }.toByteArray(), bytes)
    }

    @Test
    fun `la cabecera se lee igual que se escribió`() {
        val header = PacketHeader(PacketType.PONG, length = 8, timeUs = -5, source = 65_535)
        val bytes = ByteArray(PacketHeader.BYTES).also(header::writeTo)
        assertEquals(header, PacketHeader.read(bytes))
    }

    @Test
    fun `una longitud imposible corta y un tipo nuevo no`() {
        val bytes = ByteArray(PacketHeader.BYTES)
        bytes.putInt(4, -1)
        assertNull(PacketHeader.read(bytes))
        bytes.putInt(4, 10)
        bytes[0] = 99
        assertEquals(PacketHeader(type = null, length = 10), PacketHeader.read(bytes))
    }

    @Test
    fun `las descripciones de video y audio siguen el contrato`() {
        val video = VideoConfig(VideoCodec.HEVC, rotation = 270, width = 1920, height = 1080, parameters = byteArrayOf(7)).encode()
        assertContentEquals(byteArrayOf(2, 0, 14, 1, -128, 7, 56, 4, 7), video)
        assertContentEquals(byteArrayOf(-128, -69, 0, 0, 1, 0, 16, 0), AudioConfig(48_000, 1).encode())
    }

    @Test
    fun `la invitación se entiende y lo que no es una invitación no`() {
        val invitation = PairingUri("192.168.1.20", 9960, "ab".repeat(32), "un-codigo_1")
        assertEquals(invitation, PairingUri.parse(invitation.toString()))
        assertNull(PairingUri.parse("https://ejemplo.com/?v=1"))
        assertNull(PairingUri.parse(invitation.toString().replace("9960", "99600")))
        assertNull(PairingUri.parse(invitation.toString().replace("v=1", "v=2")))
        assertNull(PairingUri.parse("$invitation';reboot"))
    }
}
