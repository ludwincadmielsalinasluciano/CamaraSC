package com.camarasc.phone.adapters

import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.util.Range
import com.camarasc.contracts.CameraSettings

private const val NS_PER_US = 1_000L

/** Pasa los ajustes del contrato a los controles de la cámara de Android. */
fun CaptureRequest.Builder.apply(
    settings: CameraSettings,
    traits: CameraCharacteristics,
) {
    set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
    set(CaptureRequest.CONTROL_AWB_MODE, settings.whiteBalance.toCameraMode())
    set(CaptureRequest.FLASH_MODE, if (settings.torch) CameraMetadata.FLASH_MODE_TORCH else CameraMetadata.FLASH_MODE_OFF)
    set(
        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
        if (settings.stabilization) {
            CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON
        } else {
            CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
        },
    )
    setFocus(settings, traits)
    setExposure(settings, traits)
    setZoom(settings.zoom, traits)
}

private fun CaptureRequest.Builder.setFocus(
    settings: CameraSettings,
    traits: CameraCharacteristics,
) {
    val modes = traits.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: return
    if (!settings.autoFocus) {
        set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
        set(CaptureRequest.LENS_FOCUS_DISTANCE, settings.focusDistance)
    } else if (CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO in modes) {
        set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
    }
}

private fun CaptureRequest.Builder.setExposure(
    settings: CameraSettings,
    traits: CameraCharacteristics,
) {
    if (settings.autoExposure) {
        set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
        set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, settings.exposureCompensation)
        bestFpsRange(settings.fps, traits)?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
    } else {
        val frameNs = 1_000_000_000L / settings.fps
        set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
        set(CaptureRequest.SENSOR_SENSITIVITY, settings.iso)
        // Una exposición más larga que el cuadro bajaría los cuadros por segundo.
        set(CaptureRequest.SENSOR_EXPOSURE_TIME, minOf(settings.shutterUs * NS_PER_US, frameNs))
        set(CaptureRequest.SENSOR_FRAME_DURATION, frameNs)
    }
}

/** El rango más parejo que llega a [fps]: con uno amplio la cámara baja a 15 cuadros cuando hay poca luz. */
private fun bestFpsRange(
    fps: Int,
    traits: CameraCharacteristics,
): Range<Int>? {
    val ranges = traits.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES).orEmpty()
    val reaching = ranges.filter { it.upper == fps }.ifEmpty { ranges.filter { it.upper <= fps } }
    return reaching.maxWithOrNull(compareBy({ it.upper }, { it.lower }))
}

private fun CaptureRequest.Builder.setZoom(
    zoom: Float,
    traits: CameraCharacteristics,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && traits.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE) != null) {
        set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
        return
    }
    val sensor = traits.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
    val halfWidth = (sensor.width() / zoom / 2).toInt()
    val halfHeight = (sensor.height() / zoom / 2).toInt()
    val centerX = sensor.width() / 2
    val centerY = sensor.height() / 2
    set(
        CaptureRequest.SCALER_CROP_REGION,
        Rect(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight),
    )
}
