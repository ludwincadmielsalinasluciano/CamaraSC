package com.camarasc.phonelink

import com.camarasc.contracts.Facing
import com.camarasc.contracts.PairingUri
import com.camarasc.contracts.PhoneMessage
import kotlin.test.Test
import kotlin.test.assertEquals

class PhoneRulesTest {
    private val invitation = PairingUri("192.168.1.20", 9960, "ab".repeat(32), "codigo")

    @Test
    fun `la imagen queda derecha con el teléfono de pie o acostado`() {
        // Casi todos los sensores traseros están montados a 90 grados y los frontales a 270.
        assertEquals(90, uprightRotation(90, deviceDegrees = 0, facesUser = false))
        assertEquals(0, uprightRotation(90, deviceDegrees = 270, facesUser = false))
        assertEquals(180, uprightRotation(90, deviceDegrees = 90, facesUser = false))
        assertEquals(270, uprightRotation(270, deviceDegrees = 0, facesUser = true))
        assertEquals(0, uprightRotation(270, deviceDegrees = 270, facesUser = true))
    }

    @Test
    fun `un teléfono inclinado no hace brincar la imagen`() {
        assertEquals(0, steadyQuarter(50, current = 0))
        assertEquals(90, steadyQuarter(61, current = 0))
        assertEquals(90, steadyQuarter(40, current = 90))
        assertEquals(0, steadyQuarter(350, current = 270))
        assertEquals(270, steadyQuarter(271, current = 0))
    }

    @Test
    fun `reconoce con qué reloj marca la cámara`() {
        val asleep = 1_000_000_000L
        assertEquals(4_990, CaptureClock().toPhoneClock(4_990, phoneClockUs = 5_000, sinceBootUs = asleep + 5_000))
        val clock = CaptureClock()
        assertEquals(4_990, clock.toPhoneClock(asleep + 4_990, phoneClockUs = 5_000, sinceBootUs = asleep + 5_000))
        assertEquals(38_000, clock.toPhoneClock(asleep + 38_000, phoneClockUs = 90_000, sinceBootUs = asleep + 90_000))
    }

    @Test
    fun `después de emparejar recuerda cómo volver a la PC`() {
        val welcome = PhoneMessage.Welcome("PC", key = "clave", addresses = listOf("192.168.1.20", "10.0.0.5"))
        val saved = SavedComputer.from(invitation.copy(host = "127.0.0.1")).after(welcome, "127.0.0.1")
        assertEquals("clave" to null, saved.key to saved.code)
        assertEquals(listOf("127.0.0.1", "192.168.1.20", "10.0.0.5"), saved.hostsToTry())
        val later = saved.after(PhoneMessage.Welcome("PC"), "10.0.0.5")
        assertEquals("clave", later.key)
        assertEquals(listOf("10.0.0.5", "192.168.1.20"), later.hosts)
    }

    @Test
    fun `la misma PC no obliga a empezar de cero y otra sí`() {
        val saved = SavedComputer.from(invitation).after(PhoneMessage.Welcome("PC", key = "clave"), "192.168.1.20")
        assertEquals("clave", saved.invitedAgain(invitation.copy(host = "127.0.0.1")).key)
        assertEquals(null, saved.invitedAgain(invitation.copy(pin = "cd".repeat(32))).key)
    }

    @Test
    fun `un lente que el teléfono repite recortado se ofrece una sola vez`() {
        // Lo que dice el Galaxy A34 de sus cámaras.
        val back = Lens("0", Facing.BACK, 4.65f, 1.8f, 6.4f, 4000)
        val front = Lens("1", Facing.FRONT, 3.39f, 2.2f, 4.62336f, 4128)
        val cropped = Lens("2", Facing.FRONT, 3.39f, 2.2f, 4.15744f, 3712)
        assertEquals(listOf(back, front), listOf(back, front, cropped).withoutRepeatedGlass())
        assertEquals(listOf(front, back), listOf(cropped, back, front).withoutRepeatedGlass())
        val wide = back.copy(cameraId = "5", focalLengthMm = 1.64f)
        assertEquals(listOf(back, wide), listOf(back, wide).withoutRepeatedGlass())
    }

    @Test
    fun `avisa que va lento solo si dura y deja de avisar solo si se recupera`() {
        val watch = SpeedWatch()

        fun after(vararg seconds: Int) = seconds.map { watch.isSlow(it, wanted = 30) }.last()
        assertEquals(false, after(30, 29, 31, 30, 30, 29, 30, 31, 30, 30))
        assertEquals(false, after(12, 30, 30, 17, 30, 29, 30, 30), "Dos tropiezos no son ir lento")
        // La cámara frontal del Galaxy A34 en 4K.
        assertEquals(true, after(28, 29, 28, 29, 28, 28, 29, 28, 29, 28))
        assertEquals(true, after(30, 30, 30))
        assertEquals(false, after(30, 30, 30, 30, 30, 30, 30))
        after(*IntArray(10) { 20 })
        watch.reset()
        assertEquals(false, after(20))
    }
}
