package com.camarasc.contracts

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
enum class VideoCodec {
    @SerialName("h264")
    H264,

    @SerialName("hevc")
    HEVC,
}

@Serializable
enum class WhiteBalance {
    @SerialName("auto")
    AUTO,

    @SerialName("daylight")
    DAYLIGHT,

    @SerialName("cloudy")
    CLOUDY,

    @SerialName("shade")
    SHADE,

    @SerialName("fluorescent")
    FLUORESCENT,

    @SerialName("incandescent")
    INCANDESCENT,
}

@Serializable
enum class Facing {
    @SerialName("back")
    BACK,

    @SerialName("front")
    FRONT,

    @SerialName("external")
    EXTERNAL,
}

@Serializable
data class CaptureSize(
    val width: Int,
    val height: Int,
    val maxFps: Int,
    /** Los cuadros por segundo que la cámara sostiene de verdad. Vacío: una app anterior, que no los dice. */
    val speeds: List<Int> = emptyList(),
) {
    /** Lo que se le ofrece al usuario. */
    val offeredSpeeds: List<Int> get() = speeds.ifEmpty { usualSpeeds.filter { it <= maxFps } }

    /** La velocidad posible más cercana a [fps]; entre dos iguales de cerca, la más fluida. */
    fun nearestSpeed(fps: Int): Int = speeds.minWithOrNull(compareBy({ abs(it - fps) }, { -it })) ?: fps.coerceIn(1, maxFps)

    companion object {
        val usualSpeeds = listOf(24, 25, 30, 50, 60)
    }
}

/** Una cámara del teléfono y hasta dónde llegan sus controles. */
@Serializable
data class CameraDescription(
    val id: String,
    val name: String,
    val facing: Facing = Facing.BACK,
    val sizes: List<CaptureSize> = emptyList(),
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    /** En dioptrías; 0 significa que no enfoca a mano. */
    val maxFocusDistance: Float = 0f,
    val minIso: Int = 0,
    /** 0 significa que no permite exposición manual. */
    val maxIso: Int = 0,
    val minShutterUs: Long = 0,
    val maxShutterUs: Long = 0,
    val minCompensation: Int = 0,
    val maxCompensation: Int = 0,
    val compensationStep: Float = 0f,
    val whiteBalances: List<WhiteBalance> = listOf(WhiteBalance.AUTO),
    val torch: Boolean = false,
    val stabilization: Boolean = false,
) {
    val hasManualFocus get() = maxFocusDistance > 0
    val hasManualExposure get() = maxIso > 0

    /** A [fps] cuadros por segundo, el obturador no puede quedar abierto más de lo que dura uno. */
    fun longestShutterUs(fps: Int): Long = minOf(maxShutterUs, US_PER_S / fps).coerceAtLeast(minShutterUs)

    private companion object {
        const val US_PER_S = 1_000_000L
    }
}

@Serializable
data class Capabilities(
    val cameras: List<CameraDescription> = emptyList(),
    val codecs: List<VideoCodec> = listOf(VideoCodec.H264),
    val microphone: Boolean = false,
)

/** Lo que el usuario pide a la cámara de un teléfono. */
@Serializable
data class CameraSettings(
    /** Vacío: la primera cámara del teléfono. */
    val cameraId: String = "",
    val width: Int = 1920,
    val height: Int = 1080,
    val fps: Int = 30,
    val codec: VideoCodec = VideoCodec.H264,
    /** 0: según el tamaño y los cuadros por segundo. */
    val bitrateKbps: Int = 0,
    val zoom: Float = 1f,
    val autoFocus: Boolean = true,
    val focusDistance: Float = 0f,
    val autoExposure: Boolean = true,
    val exposureCompensation: Int = 0,
    val iso: Int = 100,
    val shutterUs: Long = 16_666,
    val whiteBalance: WhiteBalance = WhiteBalance.AUTO,
    val torch: Boolean = false,
    val stabilization: Boolean = false,
    val microphone: Boolean = true,
) {
    fun effectiveBitrateKbps(): Int {
        if (bitrateKbps > 0) return bitrateKbps.coerceIn(MIN_BITRATE_KBPS, MAX_BITRATE_KBPS)
        val bitsPerPixel = if (codec == VideoCodec.HEVC) HEVC_BITS_PER_PIXEL else H264_BITS_PER_PIXEL
        val kbps = width.toDouble() * height * fps * bitsPerPixel / BITS_PER_KILOBIT
        return kbps.toInt().coerceIn(MIN_BITRATE_KBPS, MAX_BITRATE_KBPS)
    }

    /** Los mismos ajustes, movidos a lo más cercano que este teléfono puede hacer. */
    fun fittedTo(capabilities: Capabilities): CameraSettings {
        val camera = capabilities.cameras.find { it.id == cameraId } ?: capabilities.cameras.firstOrNull() ?: return this
        val size = camera.sizes.minByOrNull { abs(it.width * it.height - width * height) }
        val speed = size?.nearestSpeed(fps) ?: fps.coerceIn(1, DEFAULT_MAX_FPS)
        return copy(
            cameraId = camera.id,
            width = size?.width ?: width,
            height = size?.height ?: height,
            fps = speed,
            codec = codec.takeIf { it in capabilities.codecs } ?: VideoCodec.H264,
            zoom = zoom.coerceIn(camera.minZoom, camera.maxZoom),
            whiteBalance = whiteBalance.takeIf { it in camera.whiteBalances } ?: WhiteBalance.AUTO,
            torch = torch && camera.torch,
            stabilization = stabilization && camera.stabilization,
            microphone = microphone && capabilities.microphone,
        ).withFocusOf(camera).withExposureOf(camera)
    }

    private fun withFocusOf(camera: CameraDescription) =
        copy(
            autoFocus = autoFocus || !camera.hasManualFocus,
            focusDistance = focusDistance.coerceIn(0f, camera.maxFocusDistance),
        )

    private fun withExposureOf(camera: CameraDescription) =
        copy(
            autoExposure = autoExposure || !camera.hasManualExposure,
            exposureCompensation = exposureCompensation.coerceIn(camera.minCompensation, camera.maxCompensation),
            iso = if (camera.hasManualExposure) iso.coerceIn(camera.minIso, camera.maxIso) else iso,
            shutterUs = if (camera.hasManualExposure) shutterUs.coerceIn(camera.minShutterUs, camera.longestShutterUs(fps)) else shutterUs,
        )

    companion object {
        const val MIN_BITRATE_KBPS = 1_000
        const val MAX_BITRATE_KBPS = 80_000
        private const val DEFAULT_MAX_FPS = 30
        private const val H264_BITS_PER_PIXEL = 0.19
        private const val HEVC_BITS_PER_PIXEL = 0.13
        private const val BITS_PER_KILOBIT = 1000
    }
}
