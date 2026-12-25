package com.camarasc.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.camarasc.contracts.AppState
import com.camarasc.contracts.CameraDescription
import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.Capabilities
import com.camarasc.contracts.CaptureSize
import com.camarasc.contracts.ControlMessage
import com.camarasc.contracts.EngineStatus
import com.camarasc.contracts.Invitation
import com.camarasc.contracts.Pairing
import com.camarasc.contracts.Phone
import com.camarasc.contracts.PhoneStatus
import com.camarasc.contracts.Transport
import com.camarasc.contracts.VideoCodec
import com.camarasc.contracts.WhiteBalance
import com.camarasc.studio.app.StudioModel
import com.camarasc.studio.ports.Control
import com.camarasc.studio.ports.OutputSetup
import com.camarasc.studio.ports.PreviewFrame
import com.camarasc.studio.ports.PreviewSource
import com.camarasc.studio.ports.SetupResult
import com.camarasc.studio.ui.BrandPainter
import com.camarasc.studio.ui.StudioScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Dibuja la ventana sin abrirla y guarda cada pantalla en build/pantallas, para revisarlas a ojo. */
class ScreensTest {
    private val sent = mutableListOf<ControlMessage>()

    @Test
    fun `sin teléfono enseña cómo conectar uno`() {
        draw("sin-telefono", LAPTOP, AppState(pairing = pairing))
    }

    @Test
    fun `el icono se dibuja en todos los tamaños de Windows`() {
        ICON_SIZES.forEach { side ->
            val scene = ImageComposeScene(side, side, Density(1f)) { Canvas(Modifier.fillMaxSize()) { with(BrandPainter) { draw(size) } } }
            save("icono/$side", scene.render(0))
            scene.close()
        }
    }

    @Test
    fun `con un teléfono al aire enseña su imagen y sus controles`() {
        draw("camara", LAPTOP, onAir)
        draw("ventana-chica", SMALL, onAir)
        draw("camara-manual", FULL_HD, onAir.withCamera { it.copy(autoExposure = false, autoFocus = false, focusDistance = 2f) })
    }

    @Test
    fun `las otras dos secciones se abren con un toque`() {
        val camera = draw("camara", LAPTOP, onAir)
        val framing = draw("encuadre", LAPTOP, onAir, tap = Offset(1250f, 88f))
        val connections = draw("conexiones", LAPTOP, onAir, tap = Offset(1353f, 88f))
        assertEquals(3, listOf(camera, framing, connections).map { it.toList() }.distinct().size)
    }

    private fun draw(
        name: String,
        size: Pair<Int, Int>,
        state: AppState,
        tap: Offset? = null,
    ): ByteArray {
        val model = StudioModel(CoroutineScope(Dispatchers.Unconfined), NothingInstalled) { FakeControl() }
        model.onState(state)
        val scene =
            ImageComposeScene(size.first, size.second, Density(1f)) {
                StudioScreen(model, visible = true, openPreview = ::StripedPreview, onQuit = {})
            }
        try {
            scene.render(0)
            tap?.let { place ->
                scene.sendPointerEvent(PointerEventType.Press, place)
                scene.sendPointerEvent(PointerEventType.Release, place)
            }
            Thread.sleep(PREVIEW_TIME_MS)
            // Unos cuadros después, cuando ya terminaron las animaciones.
            val image = (1..FRAMES).map { frame -> scene.render(frame * FRAME_NS) }.last()
            return save(name, image)
        } finally {
            scene.close()
        }
    }

    private fun save(
        name: String,
        image: Image,
    ): ByteArray {
        val file = File("build/pantallas/$name.png").apply { parentFile.mkdirs() }
        return image.encodeToData(EncodedImageFormat.PNG)!!.bytes.also(file::writeBytes)
    }

    private inner class FakeControl : Control {
        override fun send(message: ControlMessage) {
            sent += message
        }

        override fun close() = Unit
    }

    private object NothingInstalled : OutputSetup {
        override fun obsPluginInstalled() = true

        override fun installObsPlugin() = SetupResult(true, "")

        override fun virtualCameraInstalled() = false

        override fun installVirtualCamera() = SetupResult(true, "")
    }

    /** Franjas de colores en lugar de la imagen del motor. */
    private class StripedPreview : PreviewSource {
        override fun next(timeoutMs: Int): PreviewFrame {
            Thread.sleep(timeoutMs.toLong())
            val pixels = ByteArray(960 * 540 * 4) { i -> if (i % 4 == 3) -1 else ((i / 4 % 960) / 120 * 30 + i % 4 * 20).toByte() }
            return PreviewFrame(960, 540, pixels)
        }

        override fun close() = Unit
    }

    private companion object {
        val LAPTOP = 1536 to 912
        val FULL_HD = 1920 to 1000
        val SMALL = 800 to 540
        val ICON_SIZES = listOf(16, 20, 24, 32, 40, 48, 64, 128, 256)
        const val PREVIEW_TIME_MS = 300L
        const val FRAMES = 40
        const val FRAME_NS = 16_666_667L
        val link = "camarasc://pair?v=1&host=192.168.1.20&port=9960&pin=${"ab".repeat(32)}&code=q8Zx0f3kT1mV5bN7cR2dYw"
        val pairing = Pairing(0, listOf(Invitation("Wi-Fi", link), Invitation("Ethernet", link)))
        val back =
            CameraDescription(
                "0",
                "Trasera",
                sizes = listOf(CaptureSize(3840, 2160, 30), CaptureSize(1920, 1080, 60), CaptureSize(1280, 720, 60)),
                maxZoom = 8f,
                maxFocusDistance = 10f,
                minIso = 50,
                maxIso = 3200,
                minShutterUs = 100,
                maxShutterUs = 100_000,
                minCompensation = -20,
                maxCompensation = 20,
                compensationStep = 0.1f,
                whiteBalances = WhiteBalance.entries,
                torch = true,
                stabilization = true,
            )
        val phone =
            Phone(
                "a",
                "Galaxy A34",
                1,
                connected = true,
                Transport.USB,
                Capabilities(listOf(back, back.copy(id = "1", name = "Frontal")), VideoCodec.entries, microphone = true),
                PhoneStatus(82, charging = true, fps = 30f),
            )
        val onAir =
            AppState(
                activePhone = "a",
                phones = listOf(phone, Phone("b", "Moto G de repuesto", 2)),
                cameras = mapOf("a" to CameraSettings(cameraId = "0")),
                pairing = pairing,
                engine = EngineStatus(30.0, 0.7, 42.0, width = 1920, height = 1080, obsInUse = true),
            )

        fun AppState.withCamera(change: (CameraSettings) -> CameraSettings) = copy(cameras = mapOf("a" to change(cameras.getValue("a"))))
    }
}
