package com.camarasc.fakephone

import com.camarasc.contracts.CameraSettings
import com.camarasc.contracts.VideoCodec
import java.io.IOException

class ClipFrame(
    val bytes: ByteArray,
    val keyframe: Boolean,
)

/** Dos segundos de video ya comprimido, separado en cuadros como los entrega el compresor de un teléfono. */
class Clip(
    private val settings: CameraSettings,
    /** Un teléfono los manda una sola vez, aparte de los cuadros. */
    val parameters: ByteArray,
    val frames: List<ClipFrame>,
) {
    fun fits(wanted: CameraSettings) =
        wanted.codec == settings.codec && wanted.fps == settings.fps && wanted.width == settings.width && wanted.height == settings.height

    companion object {
        private const val SECONDS = 2

        /** Un color en cada esquina: así se nota si la imagen llega volteada, girada o con otros colores. */
        private val corners =
            listOf("0" to "0" to "red", "iw*3/4" to "0" to "lime", "0" to "ih*3/4" to "blue", "iw*3/4" to "ih*3/4" to "white")
                .joinToString(",") { (place, color) -> "drawbox=x=${place.first}:y=${place.second}:w=iw/4:h=ih/4:color=$color:t=fill" }

        fun record(settings: CameraSettings): Clip {
            val units = nalUnits(encode(settings), settings.codec)
            val pictures = mutableListOf<MutableList<NalUnit>>()
            units.forEach {
                if (it.isDelimiter) pictures += mutableListOf<NalUnit>() else pictures.last() += it
            }
            val parameters = pictures.first().filter { it.isParameters }.joined()
            val frames =
                pictures.map { picture ->
                    ClipFrame(picture.filterNot { it.isParameters }.joined(), picture.any { it.isKeyframe })
                }
            return Clip(settings, parameters, frames)
        }

        private fun encode(settings: CameraSettings): ByteArray {
            val source = "testsrc2=size=${settings.width}x${settings.height}:rate=${settings.fps}:duration=$SECONDS"
            val picture = "$source,format=rgb24,$corners,scale=out_color_matrix=bt709:out_range=tv,format=yuv420p"
            val gop = settings.fps
            val codec =
                if (settings.codec == VideoCodec.HEVC) {
                    listOf(
                        "-c:v",
                        "libx265",
                        "-x265-params",
                        "log-level=error:bframes=0:scenecut=0:open-gop=0:aud=1:keyint=$gop",
                        "-f",
                        "hevc",
                    )
                } else {
                    listOf("-c:v", "libx264", "-x264-params", "bframes=0:scenecut=0:aud=1:keyint=$gop", "-f", "h264")
                }
            val command =
                listOf("ffmpeg", "-v", "error", "-f", "lavfi", "-i", picture, "-preset", "ultrafast") +
                    listOf("-b:v", "${settings.effectiveBitrateKbps()}k") + codec + "pipe:1"
            val process = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            val video = process.inputStream.readBytes()
            if (process.waitFor() != 0) throw IOException("ffmpeg no pudo crear el video de prueba")
            return video
        }
    }
}
