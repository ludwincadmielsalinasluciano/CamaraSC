package com.camarasc.contracts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CameraSettingsTest {
    private val simple =
        Capabilities(
            cameras =
                listOf(
                    CameraDescription(
                        id = "front",
                        name = "Frontal",
                        sizes = listOf(CaptureSize(1280, 720, 30), CaptureSize(1920, 1080, 30)),
                        maxZoom = 4f,
                    ),
                ),
        )

    @Test
    fun `lo que el teléfono no puede hacer se ajusta a lo más cercano`() {
        val asked =
            CameraSettings(
                cameraId = "no existe",
                width = 3840,
                height = 2160,
                fps = 60,
                codec = VideoCodec.HEVC,
                zoom = 9f,
                autoFocus = false,
                autoExposure = false,
                whiteBalance = WhiteBalance.SHADE,
                torch = true,
                stabilization = true,
            )
        val fitted = asked.fittedTo(simple)
        assertEquals("front", fitted.cameraId)
        assertEquals(listOf(1920, 1080, 30), listOf(fitted.width, fitted.height, fitted.fps))
        assertEquals(VideoCodec.H264, fitted.codec)
        assertEquals(4f, fitted.zoom)
        assertEquals(WhiteBalance.AUTO, fitted.whiteBalance)
        assertTrue(fitted.autoFocus && fitted.autoExposure)
        assertFalse(fitted.torch || fitted.stabilization || fitted.microphone)
    }

    @Test
    fun `lo que sí puede hacer no cambia`() {
        val asked = CameraSettings(cameraId = "front", zoom = 2f, microphone = false, width = 1280, height = 720)
        assertEquals(asked, asked.fittedTo(simple))
    }

    @Test
    fun `solo se usan los cuadros por segundo que la cámara sostiene`() {
        val a34 = simple.withSizes(CaptureSize(1920, 1080, 30, speeds = listOf(30)))
        assertEquals(listOf(30), a34.cameras[0].sizes[0].offeredSpeeds)
        assertEquals(listOf(30, 30, 30), listOf(24, 25, 60).map { CameraSettings(fps = it).fittedTo(a34).fps })
        val cinema = simple.withSizes(CaptureSize(1920, 1080, 60, speeds = listOf(24, 30, 60)))
        assertEquals(listOf(24, 24, 30, 60), listOf(24, 25, 27, 50).map { CameraSettings(fps = it).fittedTo(cinema).fps })
    }

    @Test
    fun `de una app anterior, que no dice sus velocidades, se confía en el máximo`() {
        assertEquals(listOf(24, 25, 30), simple.cameras[0].sizes[0].offeredSpeeds)
        assertEquals(25, CameraSettings(fps = 25).fittedTo(simple).fps)
    }

    @Test
    fun `el obturador nunca dura más que un cuadro`() {
        val camera = simple.cameras[0].copy(maxIso = 3200, minShutterUs = 100, maxShutterUs = 100_000)
        assertEquals(listOf(33_333L, 16_666L), listOf(30, 60).map(camera::longestShutterUs))
        val asked = CameraSettings(autoExposure = false, shutterUs = 100_000)
        assertEquals(33_333, asked.fittedTo(simple.copy(cameras = listOf(camera))).shutterUs)
    }

    private fun Capabilities.withSizes(vararg sizes: CaptureSize) = copy(cameras = cameras.map { it.copy(sizes = sizes.toList()) })

    @Test
    fun `la calidad automática crece con el tamaño y HEVC pide menos`() {
        val fullHd = CameraSettings()
        assertTrue(fullHd.effectiveBitrateKbps() in 10_000..13_000)
        assertTrue(fullHd.copy(fps = 60).effectiveBitrateKbps() > fullHd.effectiveBitrateKbps())
        assertTrue(fullHd.copy(codec = VideoCodec.HEVC).effectiveBitrateKbps() < fullHd.effectiveBitrateKbps())
        assertEquals(CameraSettings.MAX_BITRATE_KBPS, fullHd.copy(bitrateKbps = 999_999).effectiveBitrateKbps())
    }
}
