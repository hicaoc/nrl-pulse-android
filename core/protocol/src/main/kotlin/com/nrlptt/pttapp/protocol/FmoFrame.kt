package com.nrlptt.pttapp.protocol

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

enum class FmoRawKind(val code: Int) { OPUS(1), ADPCM(2) }
data class FmoRawBlock(val index: Int, val kind: FmoRawKind, val payload: ByteArray)
data class FmoFrame(
    val uid: UInt,
    val callsign: String,
    val timestamp1: UInt,
    val timestamp2: UInt,
    val bufferDepth: Int,
    val blocks: List<FmoRawBlock>,
) {
    val opusPackets get() = blocks.filter { it.kind == FmoRawKind.OPUS }.map(FmoRawBlock::payload)
    val adpcmPayloads get() = blocks.filter { it.kind == FmoRawKind.ADPCM }.map(FmoRawBlock::payload)

    fun encode(): ByteArray {
        require(blocks.size <= 65535) { "FMO frame too large" }
        val body = ByteArrayOutputStream()
        blocks.forEach { block ->
            require(block.payload.isNotEmpty() || block.kind != FmoRawKind.OPUS) { "Empty Opus payload" }
            if (block.kind == FmoRawKind.ADPCM) require(block.payload.size == 328) { "Invalid ADPCM payload" }
            require(block.payload.size <= 65519) { "FMO block too large" }
            body.write(block.index)
            body.write(0)
            body.write(le16(block.payload.size + 16), 0, 2)
            body.write(byteArrayOf(0, 0, 0, 0, block.kind.code.toByte()), 0, 5)
            body.write(le16(block.payload.size + 8), 0, 2)
            body.write(byteArrayOf(0x3d, 0x14, 0, 0xe0.toByte(), 0x3d), 0, 5)
            body.write(block.payload)
        }
        val bodyBytes = body.toByteArray()
        val header = ByteArray(64)
        header[0] = 1
        le32(uid.toLong()).copyInto(header, 6)
        val baseCallsign = callsign.substringBefore('-').uppercase()
        val callsignBytes = baseCallsign.toByteArray(Charsets.US_ASCII)
        require(baseCallsign.all { it.code < 128 } && callsignBytes.isNotEmpty() && callsignBytes.size <= 8) { "Invalid FMO callsign" }
        callsignBytes.copyInto(header, 10)
        le32(timestamp1.toLong()).copyInto(header, 22)
        le32(timestamp2.toLong()).copyInto(header, 26)
        le32((bodyBytes.size + 64).toLong()).copyInto(header, 30)
        le16(blocks.size).copyInto(header, 34)
        le32(crc32(bodyBytes).toLong()).copyInto(header, 36)
        header[40] = bufferDepth.toByte()
        header[41] = 0xbf.toByte()
        header[42] = 1
        return header + bodyBytes
    }

    companion object {
        fun buildOpus(callsign: String, uid: UInt, timestamp1: UInt, timestamp2: UInt, packets: List<ByteArray>, bufferDepth: Int): FmoFrame {
            require(packets.all(ByteArray::isNotEmpty)) { "Opus payload must not be empty" }
            return FmoFrame(uid, callsign, timestamp1, timestamp2, bufferDepth, packets.mapIndexed { index, data -> FmoRawBlock(index + 1, FmoRawKind.OPUS, data) })
        }
        fun buildAdpcm(callsign: String, uid: UInt, timestamp1: UInt, timestamp2: UInt, payloads: List<ByteArray>, bufferDepth: Int): FmoFrame {
            require(payloads.all { it.size == 328 }) { "ADPCM payload must contain 328 bytes" }
            return FmoFrame(uid, callsign, timestamp1, timestamp2, bufferDepth, payloads.mapIndexed { index, data -> FmoRawBlock(index + 1, FmoRawKind.ADPCM, data) })
        }
        fun parse(data: ByteArray): FmoFrame {
            require(data.size >= 64 && data[0].toInt() == 1) { "Invalid FMO header" }
            require(read32(data, 30) == data.size.toLong()) { "Invalid FMO length" }
            require(read32(data, 36) == crc32(data.copyOfRange(64, data.size)).toLong()) { "Invalid FMO CRC" }
            val blocks = mutableListOf<FmoRawBlock>()
            var offset = 64
            while (offset < data.size) {
                require(data.size - offset >= 16) { "Truncated FMO block" }
                val length = read16(data, offset + 2)
                require(length >= 16 && length <= data.size - offset) { "Invalid FMO block length" }
                require(read16(data, offset + 9) + 8 == length) { "FMO inner length mismatch" }
                val marker = data.copyOfRange(offset + 11, offset + 16)
                val legacy = marker.contentEquals(byteArrayOf(0x3d, 0x14, 0, 0xe0.toByte(), 0x3d))
                val sequence = marker.drop(1).all { it == 0.toByte() }
                require(legacy || sequence) { "Invalid FMO block marker" }
                val kind = FmoRawKind.entries.firstOrNull { it.code == (data[offset + 8].toInt() and 0xff) }
                    ?: throw IllegalArgumentException("Unsupported FMO block type")
                val payload = data.copyOfRange(offset + 16, offset + length)
                if (kind == FmoRawKind.OPUS) require(payload.isNotEmpty()) else require(payload.size == 328)
                blocks += FmoRawBlock(data[offset].toInt() and 0xff, kind, payload)
                offset += length
            }
            require(blocks.size == read16(data, 34)) { "FMO block count mismatch" }
            val end = (10 until 18).firstOrNull { data[it].toInt() in listOf(0, 0x20, 0x0d) } ?: 18
            return FmoFrame(read32(data, 6).toUInt(), String(data, 10, end - 10, Charsets.UTF_8),
                read32(data, 22).toUInt(), read32(data, 26).toUInt(), data[40].toInt() and 0xff, blocks)
        }
        private fun read16(data: ByteArray, offset: Int): Int {
            require(offset in 0..data.size - 2) { "Invalid FMO length" }
            return (data[offset].toInt() and 0xff) or ((data[offset + 1].toInt() and 0xff) shl 8)
        }
        private fun read32(data: ByteArray, offset: Int): Long {
            require(offset in 0..data.size - 4) { "Invalid FMO length" }
            return (0 until 4).fold(0L) { value, index -> value or ((data[offset + index].toLong() and 0xff) shl (index * 8)) }
        }
    }
}

fun crc32(data: ByteArray): UInt = CRC32().apply { update(data) }.value.toUInt()
private fun le16(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte())
private fun le32(value: Long) = ByteArray(4) { (value shr (it * 8)).toByte() }
