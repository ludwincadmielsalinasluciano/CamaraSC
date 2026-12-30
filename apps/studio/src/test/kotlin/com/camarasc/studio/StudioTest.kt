package com.camarasc.studio

import com.camarasc.contracts.AppState
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.EngineStatus
import com.camarasc.contracts.Fit
import com.camarasc.contracts.Phone
import com.camarasc.contracts.PhoneIssue
import com.camarasc.contracts.PhoneStatus
import com.camarasc.contracts.Thermal
import com.camarasc.contracts.Transport
import com.camarasc.contracts.ViewSettings
import com.camarasc.studio.adapters.WindowsOutputSetup
import com.camarasc.studio.domain.connectionLabel
import com.camarasc.studio.domain.focusLabel
import com.camarasc.studio.domain.headline
import com.camarasc.studio.domain.healthLabel
import com.camarasc.studio.domain.movedBy
import com.camarasc.studio.domain.shutterLabel
import com.camarasc.studio.ui.stageScale
import java.nio.file.Files
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StudioTest {
    private val phone =
        Phone("a", "Galaxy", 1, connected = true, Transport.USB, status = PhoneStatus(82, charging = true, thermal = Thermal.WARM))

    @Test
    fun `la frase de arriba dice qué está pasando`() {
        val connected = AppState(activePhone = "a", phones = listOf(phone))
        assertEquals("Abriendo…", null.headline())
        assertEquals("Sin teléfono", AppState().headline())
        assertEquals("Esperando video de Galaxy", connected.headline())
        assertEquals("Al aire", connected.copy(engine = EngineStatus(fps = 30.0)).headline())
    }

    @Test
    fun `si algo falla, la frase dice qué y no solo que espera`() {
        fun saying(issue: PhoneIssue) =
            AppState(
                activePhone = "a",
                phones = listOf(phone.copy(status = PhoneStatus(82, issue = issue))),
                cameras = mapOf("a" to CameraSettings(width = 3840, height = 2160, fps = 30)),
            ).headline()
        assertEquals("Otra app está usando la cámara de Galaxy", saying(PhoneIssue.CAMERA_TAKEN))
        assertEquals("Galaxy no pudo con 2160p a 30: elige menos", saying(PhoneIssue.ENCODER_FAILED))
        assertEquals(
            PhoneIssue.entries.size,
            PhoneIssue.entries
                .map(::saying)
                .distinct()
                .size,
        )
    }

    @Test
    fun `arrastrar mueve la imagen junto con la mano, hacia donde sobra`() {
        val zoomed = EngineStatus(visibleX = 0.5f, visibleY = 0.5f)
        assertEquals(ViewSettings(zoom = 2f, panX = -0.5f, panY = 0.25f), ViewSettings(zoom = 2f).movedBy(0.25f, -0.125f, zoomed))
        assertEquals(1f, ViewSettings(zoom = 2f).movedBy(-3f, 0f, zoomed).panX)
        assertEquals(0.5f, ViewSettings(zoom = 2f, mirror = true).movedBy(0.25f, 0f, zoomed).panX)
        // Llenando la pantalla con un teléfono de pie sobra solo de arriba abajo, aunque no haya acercamiento.
        val filled = ViewSettings(fit = Fit.FILL).movedBy(0.2f, 0.1f, EngineStatus(visibleX = 1f, visibleY = 0.5f))
        assertEquals(ViewSettings(fit = Fit.FILL, panY = -0.2f), filled)
        assertEquals(ViewSettings(), ViewSettings().movedBy(0.2f, 0.2f, EngineStatus()))
    }

    @Test
    fun `los datos del teléfono se leen como los diría una persona`() {
        assertEquals("Conectado por USB", phone.connectionLabel())
        assertEquals("82 %, cargando · tibio", phone.healthLabel())
        assertEquals("", phone.copy(connected = false).healthLabel())
        assertEquals(listOf("1/60 s", "1/1000 s", "0.5 s"), listOf(16_666L, 1_000L, 500_000L).map(::shutterLabel))
        assertEquals(listOf("Lejos", "2.0 m", "50 cm"), listOf(0f, 0.5f, 2f).map(::focusLabel))
    }

    @Test
    fun `la ventana se adapta a las pantallas de la casa`() {
        assertEquals(1f, stageScale(1536f, 912f))
        assertEquals(1.11f, stageScale(1920f, 1000f))
        assertEquals(0.76f, stageScale(800f, 540f))
    }

    @Test
    fun `el plugin queda donde OBS lo busca`() {
        val folder = Files.createTempDirectory("camarasc-obs")
        val native = Files.createDirectories(folder.resolve("nativo"))
        native.resolve("camarasc.dll").writeText("dll")
        Files.createDirectories(native.resolve("obs-data/locale")).resolve("es-ES.ini").writeText("texto")
        val setup = WindowsOutputSetup(native, sharedData = folder, programs = folder)
        assertFalse(setup.obsPluginInstalled())
        repeat(2) { assertTrue(setup.installObsPlugin().done) }
        assertTrue(setup.obsPluginInstalled())
        assertEquals("texto", folder.resolve("obs-studio/plugins/camarasc/data/locale/es-ES.ini").readText())
        folder.toFile().deleteRecursively()
    }
}
