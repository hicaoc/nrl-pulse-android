package com.nrlptt.pttapp.protocol

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(ExperimentalEncodingApi::class)
object FmoBase64Url {
    private val encoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
    private val decoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT)

    fun encode(data: ByteArray): String = encoder.encode(data)
    fun decode(string: String): ByteArray {
        val content = string.trimEnd('=')
        val padding = string.length - content.length
        require(padding <= 2 && content.length % 4 != 1) { "Invalid Base64URL" }
        val required = (4 - content.length % 4) % 4
        require(padding == 0 || padding == required) { "Invalid Base64URL padding" }
        require(content.all { it.code <= 127 && (it.isLetterOrDigit() || it == '-' || it == '_') }) { "Invalid Base64URL character" }
        val decoded = try { decoder.decode(content + "=".repeat(required)) } catch (error: Throwable) {
            throw IllegalArgumentException("Invalid Base64URL", error)
        }
        require(encode(decoded) == content) { "Noncanonical Base64URL" }
        return decoded
    }
}

sealed class FmoCborValue {
    data class Unsigned(val value: ULong) : FmoCborValue()
    data class Negative(val value: Long) : FmoCborValue()
    class Bytes(val value: ByteArray) : FmoCborValue() {
        override fun equals(other: Any?) = other is Bytes && value.contentEquals(other.value)
        override fun hashCode() = value.contentHashCode()
    }
    data class Text(val value: String) : FmoCborValue()
    class TextBytes(val value: ByteArray) : FmoCborValue() {
        override fun equals(other: Any?) = other is TextBytes && value.contentEquals(other.value)
        override fun hashCode() = value.contentHashCode()
    }
    data class FmoArray(val values: List<FmoCborValue>) : FmoCborValue()

    fun encode(): ByteArray = ByteArrayOutputStream().also { write(this, it) }.toByteArray()

    private fun writeHead(major: Int, value: ULong, output: ByteArrayOutputStream) {
        val (info, width) = when {
            value <= 23u -> value.toInt() to 0
            value <= 0xffu -> 24 to 1
            value <= 0xffffu -> 25 to 2
            value <= 0xffffffffu -> 26 to 4
            else -> 27 to 8
        }
        output.write((major shl 5) or info)
        for (shift in (width - 1) * 8 downTo 0 step 8) if (width > 0) output.write(((value shr shift) and 0xffu).toInt())
    }

    private fun write(value: FmoCborValue, output: ByteArrayOutputStream) {
        when (value) {
            is Unsigned -> writeHead(0, value.value, output)
            is Negative -> writeHead(1, value.value.inv().toULong(), output)
            is Bytes -> { writeHead(2, value.value.size.toULong(), output); output.write(value.value) }
            is Text -> {
                val data = value.value.toByteArray(Charsets.UTF_8)
                writeHead(3, data.size.toULong(), output)
                output.write(data)
            }
            is TextBytes -> { writeHead(3, value.value.size.toULong(), output); output.write(value.value) }
            is FmoArray -> {
                writeHead(4, value.values.size.toULong(), output)
                value.values.forEach { write(it, output) }
            }
        }
    }

    companion object {
        fun decode(data: ByteArray): FmoCborValue {
            val parser = Parser(data)
            val value = parser.value(0)
            require(parser.offset == data.size) { "CBOR trailing bytes" }
            return value
        }
    }

    private class Parser(val bytes: ByteArray) {
        var offset = 0
        fun byte(): Int {
            require(offset < bytes.size) { "Truncated CBOR" }
            return bytes[offset++].toInt() and 0xff
        }
        fun argument(info: Int): ULong = when (info) {
            in 0..23 -> info.toULong()
            24 -> byte().toULong()
            25, 26, 27 -> {
                val width = if (info == 25) 2 else if (info == 26) 4 else 8
                require(width <= bytes.size - offset) { "Truncated CBOR argument" }
                var result = 0uL
                repeat(width) { result = (result shl 8) or byte().toULong() }
                result
            }
            else -> throw IllegalArgumentException("Unsupported CBOR length")
        }
        fun payload(length: ULong): ByteArray {
            require(length <= Int.MAX_VALUE.toULong()) { "CBOR payload too large" }
            val count = length.toInt()
            require(count <= bytes.size - offset) { "Truncated CBOR payload" }
            return bytes.copyOfRange(offset, offset + count).also { offset += count }
        }
        fun value(depth: Int): FmoCborValue {
            require(depth < 64) { "CBOR nesting limit exceeded" }
            val head = byte()
            val length = argument(head and 0x1f)
            return when (head shr 5) {
                0 -> Unsigned(length)
                1 -> {
                    require(length <= Long.MAX_VALUE.toULong()) { "Negative CBOR integer out of range" }
                    Negative(-1 - length.toLong())
                }
                2 -> Bytes(payload(length))
                3 -> {
                    val data = payload(length)
                    val text = try {
                        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(data)).toString()
                    } catch (_: CharacterCodingException) { throw IllegalArgumentException("Invalid CBOR UTF-8") }
                    Text(text)
                }
                4 -> {
                    require(length <= (bytes.size - offset).toULong()) { "CBOR array length exceeds input" }
                    FmoArray(List(length.toInt()) { value(depth + 1) })
                }
                else -> throw IllegalArgumentException("Unsupported CBOR major type")
            }
        }
    }
}
