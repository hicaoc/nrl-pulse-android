package com.nrlptt.pttapp.testing

import java.util.Base64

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

    fun base64(path: String): ByteArray = Base64.getDecoder().decode(text(path).trim())
    fun base64Url(path: String): ByteArray = Base64.getUrlDecoder().decode(text(path).trim())
}
