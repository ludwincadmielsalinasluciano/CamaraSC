package com.camarasc.studio.adapters

import com.camarasc.framebus.FrameFormat
import com.camarasc.framebus.SharedFrames
import com.camarasc.studio.ports.PreviewFrame
import com.camarasc.studio.ports.PreviewSource

/** La vista previa que publica el motor. */
class SharedPreview : PreviewSource {
    private val frames = SharedFrames(SharedFrames.PREVIEW)

    override fun next(timeoutMs: Int): PreviewFrame? {
        val frame = frames.next(timeoutMs) ?: return null
        val whole = frame.format == FrameFormat.BGRA && frame.data.size == frame.width * frame.height * BYTES_PER_PIXEL
        return if (whole) PreviewFrame(frame.width, frame.height, frame.data) else null
    }

    override fun close() = frames.close()

    private companion object {
        const val BYTES_PER_PIXEL = 4
    }
}
