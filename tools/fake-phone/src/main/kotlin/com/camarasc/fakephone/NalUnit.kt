package com.camarasc.fakephone

import com.camarasc.contracts.VideoCodec
import java.io.ByteArrayOutputStream

private const val START_CODE_BYTES = 3
private const val ZERO: Byte = 0
private const val ONE: Byte = 1

/** Los números con los que cada formato marca sus piezas. */
private enum class UnitKinds(
    val delimiter: Int,
    val parameters: IntRange,
    val keyframe: IntRange,
) {
    H264(delimiter = 9, parameters = 7..8, keyframe = 5..5),
    HEVC(delimiter = 35, parameters = 32..34, keyframe = 16..21),
}

/** Una pieza del video comprimido, con su código de inicio. */
class NalUnit(
    val bytes: ByteArray,
    codec: VideoCodec,
) {
    private val kinds = if (codec == VideoCodec.HEVC) UnitKinds.HEVC else UnitKinds.H264
    private val kind =
        bytes[START_CODE_BYTES].toInt().let { header ->
            if (codec == VideoCodec.HEVC) header shr 1 and HEVC_KIND_MASK else header and H264_KIND_MASK
        }
    val isDelimiter get() = kind == kinds.delimiter
    val isParameters get() = kind in kinds.parameters
    val isKeyframe get() = kind in kinds.keyframe

    private companion object {
        const val H264_KIND_MASK = 0x1F
        const val HEVC_KIND_MASK = 0x3F
    }
}

fun nalUnits(
    video: ByteArray,
    codec: VideoCodec,
): List<NalUnit> {
    val starts = (0..video.size - START_CODE_BYTES).filter { video[it] == ZERO && video[it + 1] == ZERO && video[it + 2] == ONE }
    return starts.mapIndexed { i, start -> NalUnit(video.copyOfRange(start, starts.getOrElse(i + 1) { video.size }), codec) }
}

fun List<NalUnit>.joined(): ByteArray = ByteArrayOutputStream().also { all -> forEach { all.write(it.bytes) } }.toByteArray()
