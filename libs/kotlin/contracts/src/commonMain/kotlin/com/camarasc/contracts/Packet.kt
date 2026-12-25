package com.camarasc.contracts

/** Tipos de paquete. El número viaja por la red: no se cambian ni se reutilizan. */
enum class PacketType(
    val code: Byte,
) {
    JSON(1),
    VIDEO_CONFIG(2),
    VIDEO_FRAME(3),
    AUDIO_CONFIG(4),
    AUDIO_CHUNK(5),
    SOURCE_GONE(6),
    CLOCK(7),
    PING(8),
    PONG(9),
    ;

    companion object {
        fun of(code: Byte): PacketType? = entries.find { it.code == code }
    }
}

/** Cabecera de 16 bytes que va antes de cada contenido. Contrato: contracts/phone-link.md */
data class PacketHeader(
    /** Nulo si el tipo es de una versión más nueva. */
    val type: PacketType?,
    val length: Int,
    val timeUs: Long = 0,
    val keyframe: Boolean = false,
    val source: Int = 0,
) {
    fun writeTo(target: ByteArray) {
        target[0] = requireNotNull(type).code
        target[FLAGS_AT] = if (keyframe) KEYFRAME_FLAG else 0
        target.putShort(SOURCE_AT, source)
        target.putInt(LENGTH_AT, length)
        target.putLong(TIME_AT, timeUs)
    }

    companion object {
        const val BYTES = 16
        const val MAX_PAYLOAD_BYTES = 16 * 1024 * 1024
        private const val FLAGS_AT = 1
        private const val SOURCE_AT = 2
        private const val LENGTH_AT = 4
        private const val TIME_AT = 8
        private const val KEYFRAME_FLAG: Byte = 1

        /** Nulo si la longitud no es posible: ya no se sabe dónde empieza el siguiente paquete. */
        fun read(bytes: ByteArray): PacketHeader? {
            val length = bytes.getInt(LENGTH_AT)
            if (length !in 0..MAX_PAYLOAD_BYTES) return null
            return PacketHeader(
                type = PacketType.of(bytes[0]),
                length = length,
                timeUs = bytes.getLong(TIME_AT),
                keyframe = bytes[FLAGS_AT].toInt() and KEYFRAME_FLAG.toInt() != 0,
                source = bytes.getShort(SOURCE_AT),
            )
        }
    }
}

class VideoConfig(
    val codec: VideoCodec,
    /** Grados que hay que girar la imagen, en el sentido del reloj, para verla derecha. */
    val rotation: Int,
    val width: Int,
    val height: Int,
    val parameters: ByteArray,
) {
    fun encode(): ByteArray {
        val bytes = ByteArray(FIXED_BYTES + parameters.size)
        bytes[0] = if (codec == VideoCodec.HEVC) HEVC else H264
        bytes.putShort(ROTATION_AT, rotation)
        bytes.putShort(WIDTH_AT, width)
        bytes.putShort(HEIGHT_AT, height)
        parameters.copyInto(bytes, FIXED_BYTES)
        return bytes
    }

    private companion object {
        const val FIXED_BYTES = 8
        const val ROTATION_AT = 2
        const val WIDTH_AT = 4
        const val HEIGHT_AT = 6
        const val H264: Byte = 1
        const val HEVC: Byte = 2
    }
}

data class AudioConfig(
    val sampleRate: Int,
    val channels: Int,
) {
    fun encode(): ByteArray =
        ByteArray(BYTES).also {
            it.putInt(0, sampleRate)
            it.putShort(CHANNELS_AT, channels)
            it.putShort(BITS_AT, BITS)
        }

    private companion object {
        const val BYTES = 8
        const val CHANNELS_AT = 4
        const val BITS_AT = 6
        const val BITS = 16
    }
}

private const val BYTE_MASK = 0xFF

fun ByteArray.putShort(
    at: Int,
    value: Int,
) = putNumber(at, value.toLong(), Short.SIZE_BYTES)

fun ByteArray.putInt(
    at: Int,
    value: Int,
) = putNumber(at, value.toLong(), Int.SIZE_BYTES)

fun ByteArray.putLong(
    at: Int,
    value: Long,
) = putNumber(at, value, Long.SIZE_BYTES)

fun ByteArray.getShort(at: Int): Int = getNumber(at, Short.SIZE_BYTES).toInt()

fun ByteArray.getInt(at: Int): Int = getNumber(at, Int.SIZE_BYTES).toInt()

fun ByteArray.getLong(at: Int): Long = getNumber(at, Long.SIZE_BYTES)

private fun ByteArray.putNumber(
    at: Int,
    value: Long,
    bytes: Int,
) {
    for (i in 0 until bytes) this[at + i] = (value ushr (i * Byte.SIZE_BITS)).toByte()
}

private fun ByteArray.getNumber(
    at: Int,
    bytes: Int,
): Long = (0 until bytes).fold(0L) { number, i -> number or ((this[at + i].toLong() and BYTE_MASK.toLong()) shl (i * Byte.SIZE_BITS)) }
