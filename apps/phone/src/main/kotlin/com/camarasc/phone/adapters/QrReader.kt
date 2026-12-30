package com.camarasc.phone.adapters

import android.graphics.ImageFormat
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.camarasc.contracts.PairingUri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.io.Closeable

/** Busca en la imagen de la cámara el código QR con el que la PC invita. */
class QrReader(
    private val onInvitation: (PairingUri) -> Unit,
) : Closeable {
    private val thread = HandlerThread("codigo-qr").apply { start() }
    private val handler = Handler(thread.looper)
    private val images = ImageReader.newInstance(WIDTH, HEIGHT, ImageFormat.YUV_420_888, 2)
    private val decoder = MultiFormatReader().apply { setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))) }
    val surface: Surface get() = images.surface

    init {
        images.setOnImageAvailableListener({ reader -> reader.acquireLatestImage()?.use(::examine) }, handler)
    }

    /** En su propio hilo: así nunca se le quita la memoria a la imagen que se está examinando. */
    override fun close() {
        handler.post(images::close)
        thread.quitSafely()
    }

    private fun examine(image: Image) {
        val plane = image.planes[0]
        val brightness = ByteArray(plane.buffer.remaining()).also(plane.buffer::get)
        val rows = brightness.size / plane.rowStride
        val source = PlanarYUVLuminanceSource(brightness, plane.rowStride, rows, 0, 0, minOf(image.width, plane.rowStride), rows, false)
        val text =
            try {
                decoder.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
            } catch (_: NotFoundException) {
                return // En este cuadro no hay código.
            } finally {
                decoder.reset()
            }
        PairingUri.parse(text)?.let(onInvitation)
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
    }
}
