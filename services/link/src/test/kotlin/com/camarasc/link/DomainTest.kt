package com.camarasc.link

import com.camarasc.contracts.PhoneMessage
import com.camarasc.contracts.Rejection
import com.camarasc.link.domain.Admission
import com.camarasc.link.domain.ClockEstimator
import com.camarasc.link.domain.KnownPhone
import com.camarasc.link.domain.PairingDesk
import com.camarasc.link.domain.PhoneBook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DomainTest {
    private var now = 0L
    private var codes = 0
    private val desk = PairingDesk({ now }) { "codigo-${codes++}" }
    private var saved = emptyList<KnownPhone>()
    private val book = PhoneBook(emptyList(), desk, { "clave-secreta" }) { saved = it }

    private fun hello(
        code: String? = null,
        key: String? = null,
        protocol: Int = 1,
    ) = PhoneMessage.Hello("a34", "Galaxy A34", "0.1.0", protocol, code, key)

    @Test
    fun `un código sirve una sola vez y el de pantalla se renueva`() {
        val first = desk.shownTicket().code
        assertEquals(first, desk.shownTicket().code)
        assertTrue(desk.redeem(first))
        assertFalse(desk.redeem(first))
        assertNotEquals(first, desk.shownTicket().code)
    }

    @Test
    fun `un código caduca a los cinco minutos y se renueva antes en pantalla`() {
        val old = desk.shownTicket().code
        now = 4 * 60_000L + 45_000
        val renewed = desk.shownTicket().code
        assertNotEquals(old, renewed)
        now = 5 * 60_000L
        assertFalse(desk.redeem(old))
        assertTrue(desk.redeem(renewed))
    }

    @Test
    fun `se empareja con código y después entra con su clave`() {
        val first = assertIs<Admission.Accepted>(book.admit(hello(code = desk.issue().code)))
        val key = assertNotNull(first.newKey)
        assertEquals(null, assertIs<Admission.Accepted>(book.admit(hello(key = key))).newKey)
        assertFalse(saved.single().keyHash.contains(key))
    }

    @Test
    fun `quien no trae clave ni código bueno no entra`() {
        assertEquals(Admission.Refused(Rejection.NOT_PAIRED), book.admit(hello()))
        assertEquals(Admission.Refused(Rejection.CODE_EXPIRED), book.admit(hello(code = "inventado")))
        book.admit(hello(code = desk.issue().code))
        assertEquals(Admission.Refused(Rejection.NOT_PAIRED), book.admit(hello(key = "otra clave")))
        assertEquals(Admission.Refused(Rejection.VERSION), book.admit(hello(key = "clave-secreta", protocol = 2)))
    }

    @Test
    fun `un teléfono olvidado tiene que emparejarse otra vez`() {
        book.admit(hello(code = desk.issue().code))
        assertTrue(book.forget("a34"))
        assertFalse(book.forget("a34"))
        assertTrue(saved.isEmpty())
        assertEquals(Admission.Refused(Rejection.NOT_PAIRED), book.admit(hello(key = "clave-secreta")))
    }

    @Test
    fun `el reloj se calcula con la respuesta más rápida`() {
        val clock = ClockEstimator()
        assertEquals(1_000_000, clock.add(askedAtUs = 1_000_000, phoneTimeUs = 1_000, answeredAtUs = 1_002_000))
        // Una respuesta que se atoró 100 ms de regreso no mueve el cálculo.
        assertEquals(1_000_000, clock.add(askedAtUs = 2_000_000, phoneTimeUs = 1_001_000, answeredAtUs = 2_102_000))
    }
}
