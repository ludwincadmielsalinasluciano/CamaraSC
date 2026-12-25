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
    fun `la calidad automática crece con el tamaño y HEVC pide menos`() {
        val fullHd = CameraSettings()
        assertTrue(fullHd.effectiveBitrateKbps() in 10_000..13_000)
        assertTrue(fullHd.copy(fps = 60).effectiveBitrateKbps() > fullHd.effectiveBitrateKbps())
        assertTrue(fullHd.copy(codec = VideoCodec.HEVC).effectiveBitrateKbps() < fullHd.effectiveBitrateKbps())
        assertEquals(CameraSettings.MAX_BITRATE_KBPS, fullHd.copy(bitrateKbps = 999_999).effectiveBitrateKbps())
    }
}
