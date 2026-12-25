package com.camarasc.studio

import com.camarasc.contracts.AppState
import com.camarasc.contracts.EngineStatus
import com.camarasc.contracts.Phone
import com.camarasc.contracts.PhoneStatus
import com.camarasc.contracts.Thermal
import com.camarasc.contracts.Transport
import com.camarasc.studio.adapters.WindowsOutputSetup
import com.camarasc.studio.domain.connectionLabel
import com.camarasc.studio.domain.focusLabel
import com.camarasc.studio.domain.headline
import com.camarasc.studio.domain.healthLabel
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
