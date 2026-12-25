package com.camarasc.phonelink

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
}
