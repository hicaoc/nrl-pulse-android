package com.nrlptt.pttapp.testing

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

object GoldenFixtures {
    fun bytes(path: String): ByteArray {
        val stream = GoldenFixtures::class.java.getResourceAsStream("/$path")
            ?: throw IllegalArgumentException("Missing fixture: $path")
        return stream.use { it.readBytes() }
    }

    fun text(path: String): String = String(bytes(path), Charsets.UTF_8)

    fun hex(path: String): ByteArray {
        val compact = text(path).lineSequence()
            .map { it.substringBefore('#') }
            .joinToString("")
            .filterNot(Char::isWhitespace)
        require(compact.isNotEmpty() && compact.length % 2 == 0 && compact.all { it in "0123456789abcdefABCDEF" }) {
            "Invalid hex fixture: $path"
        }
        return ByteArray(compact.length / 2) {
            compact.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun base64(path: String): ByteArray =
        Base64.Default.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(text(path).trim())

    @OptIn(ExperimentalEncodingApi::class)
    fun base64Url(path: String): ByteArray =
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(text(path).trim())
}
