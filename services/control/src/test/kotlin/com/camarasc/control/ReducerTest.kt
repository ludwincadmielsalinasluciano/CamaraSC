package com.camarasc.control

import com.camarasc.contracts.CameraDescription
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.Capabilities
import com.camarasc.contracts.CaptureSize
import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.EngineStatus
import com.camarasc.contracts.Fit
import com.camarasc.contracts.OutputSettings
import com.camarasc.contracts.Phone
import com.camarasc.contracts.Role
import com.camarasc.contracts.ViewSettings
import com.camarasc.control.domain.ControlState
import com.camarasc.control.domain.RestartPolicy
import com.camarasc.control.domain.after
import com.camarasc.control.domain.maySend
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReducerTest {
    private fun phone(
        id: String,
        connected: Boolean = true,
    ) = Phone(id, "Teléfono $id", source = id.hashCode(), connected = connected)

    private fun stateWith(vararg phones: Phone) = ControlState().after(ControlMessage.LinkReport(phones.toList()))

    @Test
    fun `los valores fuera de rango se ajustan al límite`() {
        val view = ViewSettings(rotation = -90, zoom = 100f, panX = -3f, panY = 3f)
        val state =
            ControlState()
                .after(ControlMessage.SetView(view))
                .after(ControlMessage.SetOutput(OutputSettings(1281, 9000)))
                .toAppState()
        assertEquals(ViewSettings(rotation = 270, zoom = 8f, panX = -1f, panY = 1f), state.view)
        assertEquals(OutputSettings(1280, 3840), state.output)
    }

    @Test
    fun `de fábrica no se recorta la toma del teléfono`() {
        assertEquals(Fit.CONTAIN, ControlState().toAppState().view.fit)
    }

    @Test
    fun `sale el teléfono elegido y si se va sale otro hasta que vuelva`() {
        val chosen = stateWith(phone("a"), phone("b")).after(ControlMessage.SelectSource("b"))
        assertEquals("b", chosen.toAppState().activePhone)
        val alone = chosen.after(ControlMessage.LinkReport(listOf(phone("a"), phone("b", connected = false))))
        assertEquals("a", alone.toAppState().activePhone)
        val back = alone.after(ControlMessage.LinkReport(listOf(phone("a"), phone("b"))))
        assertEquals("b", back.toAppState().activePhone)
    }

    @Test
    fun `lo que se pide a la cámara se guarda completo y se reparte ajustado`() {
        val camera = CameraDescription("0", "Principal", sizes = listOf(CaptureSize(1920, 1080, 30)))
        val modest = phone("a").copy(capabilities = Capabilities(listOf(camera)))
        val asked = CameraSettings(width = 3840, height = 2160, fps = 60)
        val state = stateWith(modest).after(ControlMessage.SetCamera("a", asked))
        assertEquals(asked, state.choices.cameras["a"])
        assertEquals(
            listOf(1920, 30),
            state
                .toAppState()
                .cameras
                .getValue("a")
                .let { listOf(it.width, it.fps) },
        )
    }

    @Test
    fun `olvidar un teléfono dura hasta que link lo quita`() {
        val asked = stateWith(phone("a"), phone("b")).after(ControlMessage.ForgetPhone("a"))
        assertEquals(setOf("a"), asked.toAppState().forgotten)
        val done = asked.after(ControlMessage.LinkReport(listOf(phone("b"))))
        assertTrue(done.toAppState().forgotten.isEmpty())
    }

    @Test
    fun `lo que se pide para un teléfono desconocido se ignora`() {
        val state = stateWith(phone("a"))
        assertEquals(state, state.after(ControlMessage.SetCamera("x", CameraSettings())))
        assertEquals(state, state.after(ControlMessage.SelectSource("x")))
    }

    @Test
    fun `solo quien mide puede informar`() {
        assertTrue(Role.ENGINE.maySend(ControlMessage.EngineReport(EngineStatus())))
        assertFalse(Role.STUDIO.maySend(ControlMessage.EngineReport(EngineStatus())))
        assertFalse(Role.ENGINE.maySend(ControlMessage.LinkReport(emptyList())))
    }

    @Test
    fun `cada caída seguida espera más y un buen rato abierto lo reinicia`() {
        val policy = RestartPolicy()
        assertEquals(listOf(200L, 1_000L, 2_000L), List(3) { policy.delayAfterRunning(10) })
        assertEquals(200L, policy.delayAfterRunning(60_000))
        assertEquals(4, policy.restarts)
    }
}
