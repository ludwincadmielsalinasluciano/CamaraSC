package com.camarasc.link.adapters

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Lo mínimo del formato DER para escribir un certificado. */
internal object Der {
    private const val INTEGER = 0x02
    private const val BIT_STRING = 0x03
    private const val OBJECT_ID = 0x06
    private const val UTF8 = 0x0C
    private const val UTC_TIME = 0x17
    private const val SEQUENCE = 0x30
    private const val SET = 0x31
    private const val VERSION_TAG = 0xA0
    private const val LONG_FORM = 0x80
    private const val BYTE_MASK = 0xFF
    private const val SEVEN_BITS = 0x7F
    private const val FIRST_ARC = 40
    private val utcTime = DateTimeFormatter.ofPattern("yyMMddHHmmss'Z'")

    fun sequence(vararg parts: ByteArray) = tagged(SEQUENCE, join(parts))

    fun set(vararg parts: ByteArray) = tagged(SET, join(parts))

    fun version(number: ByteArray) = tagged(VERSION_TAG, number)

    fun integer(value: BigInteger) = tagged(INTEGER, value.toByteArray())

    fun text(value: String) = tagged(UTF8, value.toByteArray())

    fun time(value: ZonedDateTime) = tagged(UTC_TIME, value.withZoneSameInstant(ZoneOffset.UTC).format(utcTime).toByteArray())

    fun bits(content: ByteArray) = tagged(BIT_STRING, byteArrayOf(0) + content)

    fun objectId(dotted: String): ByteArray {
        val arcs = dotted.split('.').map(String::toInt)
        val output = ByteArrayOutputStream()
        output.write(arcs[0] * FIRST_ARC + arcs[1])
        arcs.drop(2).forEach { arc ->
            val groups = generateSequence(arc) { (it ushr Byte.SIZE_BITS - 1).takeIf { rest -> rest > 0 } }.toList().reversed()
            groups.forEachIndexed { i, group -> output.write((group and SEVEN_BITS) or if (i < groups.lastIndex) LONG_FORM else 0) }
        }
        return tagged(OBJECT_ID, output.toByteArray())
    }

    private fun tagged(
        tag: Int,
        content: ByteArray,
    ): ByteArray = byteArrayOf(tag.toByte()) + length(content.size) + content

    private fun length(size: Int): ByteArray {
        if (size < LONG_FORM) return byteArrayOf(size.toByte())
        val bytes = generateSequence(size) { (it ushr Byte.SIZE_BITS).takeIf { rest -> rest > 0 } }.toList().reversed()
        return byteArrayOf((LONG_FORM or bytes.size).toByte()) + bytes.map { (it and BYTE_MASK).toByte() }.toByteArray()
    }

    private fun join(parts: Array<out ByteArray>) = parts.fold(ByteArray(0), ByteArray::plus)
}
