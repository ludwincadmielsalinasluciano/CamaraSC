package com.camarasc.phone.adapters

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.util.Size
import com.camarasc.contracts.CameraDescription
import com.camarasc.contracts.Capabilities
import com.camarasc.contracts.CaptureSize
import com.camarasc.contracts.Facing
import com.camarasc.contracts.VideoCodec
import com.camarasc.contracts.WhiteBalance
import com.camarasc.phonelink.Lens
import com.camarasc.phonelink.withoutRepeatedGlass
import kotlin.math.roundToInt

/** Averigua qué cámaras tiene el teléfono y hasta dónde llega cada una. */
class CameraCatalog(
    private val manager: CameraManager,
) {
    val capabilities: Capabilities by lazy {
        Capabilities(cameras = describeCameras(), codecs = availableCodecs(), microphone = true)
    }

    private val encoders by lazy { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder } }
    private val h264Limits by lazy {
        encoderFor(VideoCodec.H264)?.getCapabilitiesForType(VideoCodec.H264.mimeType)?.videoCapabilities
    }

    fun characteristics(id: String): CameraCharacteristics = manager.getCameraCharacteristics(id)

    private fun describeCameras(): List<CameraDescription> {
        val ordinary = manager.cameraIdList.map { it to characteristics(it) }.filter { (_, traits) -> traits.isOrdinary() }
        val distinct = ordinary.mapNotNull { (id, traits) -> traits.lens(id) }.withoutRepeatedGlass().map { it.cameraId }
        // De una cámara que no describe su lente no se puede saber si se repite: se deja.
        val usable = ordinary.filter { (id, traits) -> id in distinct || traits.lens(id) == null }
        val timesSeen = mutableMapOf<Facing, Int>()
        return usable.sortedBy { (_, traits) -> traits.facing().ordinal }.map { (id, traits) ->
            val number = timesSeen.merge(traits.facing(), 1, Int::plus)!!
            traits.describe(id, traits.facing().label() + if (number > 1) " $number" else "")
        }
    }

    private fun CameraCharacteristics.describe(
        id: String,
        name: String,
    ): CameraDescription {
        val zoom = zoomRange()
        val manualExposure = hasManualExposure()
        val iso = get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE).takeIf { manualExposure }
        val shutter = get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE).takeIf { manualExposure }
        val compensation = get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        return CameraDescription(
            id = id,
            name = name,
            facing = facing(),
            sizes = videoSizes(),
            minZoom = zoom.start,
            maxZoom = zoom.endInclusive,
            maxFocusDistance = get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE).takeIf { hasManualFocus() } ?: 0f,
            minIso = iso?.lower ?: 0,
            maxIso = iso?.upper ?: 0,
            minShutterUs = (shutter?.lower ?: 0) / NS_PER_US,
            maxShutterUs = ((shutter?.upper ?: 0) / NS_PER_US).coerceAtMost(LONGEST_SHUTTER_US),
            minCompensation = compensation?.lower ?: 0,
            maxCompensation = compensation?.upper ?: 0,
            compensationStep = get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0f,
            whiteBalances = whiteBalances(),
            torch = get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true,
            stabilization = CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON in stabilizationModes(),
        )
    }

    private fun CameraCharacteristics.lens(id: String): Lens? {
        val focal = get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return null
        val aperture = get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull() ?: return null
        val sensor = get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
        val pixels = get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE) ?: return null
        return Lens(id, facing(), focal, aperture, sensor.width, pixels.width)
    }

    private fun CameraCharacteristics.isOrdinary() =
        CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE in abilities() && videoSizes().isNotEmpty()

    /**
     * Se pregunta por cada control y no por la capacidad MANUAL_SENSOR, que los exige todos juntos: el Galaxy A34
     * obedece estos y no la anuncia.
     */
    private fun CameraCharacteristics.hasManualExposure() =
        CameraMetadata.CONTROL_AE_MODE_OFF in modes(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES) &&
            CaptureRequest.SENSOR_EXPOSURE_TIME in availableCaptureRequestKeys &&
            CaptureRequest.SENSOR_SENSITIVITY in availableCaptureRequestKeys

    private fun CameraCharacteristics.hasManualFocus() =
        CameraMetadata.CONTROL_AF_MODE_OFF in modes(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) &&
            CaptureRequest.LENS_FOCUS_DISTANCE in availableCaptureRequestKeys

    private fun CameraCharacteristics.modes(key: CameraCharacteristics.Key<IntArray>) = get(key) ?: IntArray(0)

    private fun CameraCharacteristics.abilities() = get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)

    private fun CameraCharacteristics.stabilizationModes() =
        get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES) ?: IntArray(0)

    /** Los tamaños 16:9 de siempre que esta cámara puede dar, con los cuadros por segundo que aguanta. */
    private fun CameraCharacteristics.videoSizes(): List<CaptureSize> {
        val map = get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return emptyList()
        val offered = map.getOutputSizes(MediaCodec::class.java).orEmpty().toSet()
        val reachable = reachableSpeeds()
        val fastest = reachable.maxOrNull() ?: DEFAULT_FPS
        return usualSizes
            .filter { it in offered }
            .map { size ->
                val frameNs = map.getOutputMinFrameDuration(MediaCodec::class.java, size)
                val fps = if (frameNs > 0) (NS_PER_S / frameNs).roundToInt() else DEFAULT_FPS
                val maxFps = encodableFps(size, minOf(fps, fastest))
                val possible = reachable.filter { it <= maxFps }
                CaptureSize(size.width, size.height, maxFps, possible.filter(CaptureSize.usualSpeeds::contains).ifEmpty { possible })
            }.filter { it.maxFps > 0 }
    }

    /** Los cuadros por segundo a los que esta cámara sabe quedarse. No todas dan 24 o 25, aunque lleguen a 30. */
    private fun CameraCharacteristics.reachableSpeeds(): List<Int> =
        get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            .orEmpty()
            .map { it.upper }
            .distinct()
            .sorted()

    /** De nada sirve que la cámara dé 60 cuadros si el compresor solo alcanza 30. Cero si no puede con el tamaño. */
    private fun encodableFps(
        size: Size,
        cameraFps: Int,
    ): Int {
        val limits = h264Limits ?: return cameraFps
        return if (limits.isSizeSupported(size.width, size.height)) {
            minOf(cameraFps, limits.getSupportedFrameRatesFor(size.width, size.height).upper.roundToInt())
        } else {
            0
        }
    }

    private fun CameraCharacteristics.whiteBalances(): List<WhiteBalance> {
        val modes = get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES) ?: return listOf(WhiteBalance.AUTO)
        return WhiteBalance.entries.filter { it.toCameraMode() in modes }
    }

    private fun CameraCharacteristics.facing() =
        when (get(CameraCharacteristics.LENS_FACING)) {
            CameraMetadata.LENS_FACING_FRONT -> Facing.FRONT
            CameraMetadata.LENS_FACING_BACK -> Facing.BACK
            else -> Facing.EXTERNAL
        }

    private fun Facing.label() =
        when (this) {
            Facing.BACK -> "Trasera"
            Facing.FRONT -> "Frontal"
            Facing.EXTERNAL -> "Externa"
        }

    private fun availableCodecs() = VideoCodec.entries.filter { encoderFor(it) != null }

    /** El compresor que Android usará: el primero de la lista. */
    private fun encoderFor(codec: VideoCodec) = encoders.find { codec.mimeType in it.supportedTypes }

    companion object {
        private val usualSizes = listOf(Size(3840, 2160), Size(2560, 1440), Size(1920, 1080), Size(1280, 720))
        private const val NS_PER_US = 1_000L
        private const val NS_PER_S = 1e9
        private const val DEFAULT_FPS = 30
        private const val LONGEST_SHUTTER_US = 100_000L
    }
}

val VideoCodec.mimeType: String
    get() = if (this == VideoCodec.HEVC) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC

fun WhiteBalance.toCameraMode(): Int =
    when (this) {
        WhiteBalance.AUTO -> CameraMetadata.CONTROL_AWB_MODE_AUTO
        WhiteBalance.DAYLIGHT -> CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT
        WhiteBalance.CLOUDY -> CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
        WhiteBalance.SHADE -> CameraMetadata.CONTROL_AWB_MODE_SHADE
        WhiteBalance.FLUORESCENT -> CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT
        WhiteBalance.INCANDESCENT -> CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT
    }

/** Android 11 trae el acercamiento como una proporción; antes solo se podía recortar el sensor. */
fun CameraCharacteristics.zoomRange(): ClosedFloatingPointRange<Float> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { return it.lower..it.upper }
    }
    return 1f..(get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f)
}
