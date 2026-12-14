/*
 * DMR frame, BPTC, Golay, Reed-Solomon and CRC encoding.
 * Copyright (C) 2012 Ian Wraith; 2015,2016 Jonathan Naylor G4KLX;
 * 2018 Andy Uribe CA6JAU; 2019-2021 Doug McLain; 2026 PTTApp-iOS contributors.
 * Ported from DroidStar revision 978cf0bd3e007806d9ab340f11201294ce805053.
 * GPL-3.0-or-later; see the accompanying license notices.
 */
package com.nrlptt.pttapp.protocol

data class DmrFrameParameters(
    val sourceId: Long,
    val destinationId: Long,
    val repeaterId: Long,
    val streamId: Long,
    val slot: Int,
    val colorCode: Int,
    val isGroupCall: Boolean = true,
)

object DmrFrameCodec {
    private val syncMask = intArrayOf(0x0f, 0xff, 0xff, 0xff, 0xff, 0xff, 0xf0)
    private val audioSync = intArrayOf(0x07, 0xf7, 0xd5, 0xdd, 0x57, 0xdf, 0xd0)
    private val dataSync = intArrayOf(0x0d, 0x5d, 0x7f, 0x77, 0xfd, 0x75, 0x70)

    fun voiceLcHeader(parameters: DmrFrameParameters): ByteArray {
        validate(parameters)
        val payload = ByteArray(33)
        applySync(dataSync, payload)
        encodeFullLc(payload, 1, 0x96, parameters)
        return dmrd(payload, 0, 0x21, parameters)
    }

    fun voiceBurst(ambe: ByteArray, burst: Int, sequence: Int, parameters: DmrFrameParameters): ByteArray {
        require(ambe.size == 27) { "Invalid AMBE length ${ambe.size}" }
        require(burst in 0..5) { "Invalid burst $burst" }
        validate(parameters)
        val payload = ByteArray(33)
        ambe.copyInto(payload, 0, 0, 13)
        payload[13] = (ambe[13].toInt() and 0xf0).toByte()
        payload[19] = (ambe[13].toInt() and 0x0f).toByte()
        ambe.copyInto(payload, 20, 14, 27)
        if (burst == 0) applySync(audioSync, payload) else embedLc(payload, burst, parameters)
        return dmrd(payload, sequence, if (burst == 0) 0x10 else burst, parameters)
    }

    fun terminator(sequence: Int, parameters: DmrFrameParameters): ByteArray {
        validate(parameters)
        val payload = ByteArray(33)
        applySync(dataSync, payload)
        encodeFullLc(payload, 2, 0x99, parameters)
        return dmrd(payload, sequence, 0x22, parameters)
    }

    fun crc5(input: ByteArray): Int = input.fold(0) { sum, byte -> sum + (byte.toInt() and 0xff) } % 31

    fun rs129Parity(input: ByteArray): ByteArray {
        val polynomial = intArrayOf(64, 56, 14)
        val parity = IntArray(3)
        input.forEach { byte ->
            val feedback = (byte.toInt() and 0xff) xor parity[2]
            parity[2] = parity[1] xor gfMultiply(polynomial[2], feedback)
            parity[1] = parity[0] xor gfMultiply(polynomial[1], feedback)
            parity[0] = gfMultiply(polynomial[0], feedback)
        }
        return ByteArray(3) { parity[it].toByte() }
    }

    fun golay2087(input: ByteArray): ByteArray {
        if (input.size != 3) return ByteArray(0)
        val encoded = golayTable[input[0].toInt() and 0xff]
        return byteArrayOf(input[0], encoded.toByte(), (encoded shr 8).toByte())
    }

    fun bptcEncode(input: ByteArray): ByteArray {
        if (input.size != 12) return ByteArray(0)
        val payload = bits(input)
        val matrix = BooleanArray(196)
        var position = 0
        listOf(4..11, 16..26, 31..41, 46..56, 61..71, 76..86, 91..101, 106..116, 121..131).forEach { range ->
            range.forEach { index -> matrix[index] = payload[position++] }
        }
        for (row in 0 until 9) {
            val start = row * 15 + 1
            val rowBits = matrix.copyOfRange(start, start + 15)
            encodeHamming15113(rowBits)
            rowBits.copyInto(matrix, start)
        }
        for (column in 0 until 15) {
            val columnBits = BooleanArray(13) { matrix[column + 1 + it * 15] }
            encodeHamming1393(columnBits)
            for (row in 0 until 13) matrix[column + 1 + row * 15] = columnBits[row]
        }
        val raw = BooleanArray(196)
        for (index in 0 until 196) raw[(index * 181) % 196] = matrix[index]
        val output = ByteArray(33)
        for (index in 0 until 12) output[index] = byte(raw, index * 8).toByte()
        val center = byte(raw, 96)
        output[12] = (center and 0xc0).toByte()
        output[20] = ((center shr 4) and 0x03).toByte()
        for (index in 0 until 12) output[index + 21] = byte(raw, 100 + index * 8).toByte()
        return output
    }

    private fun validate(parameters: DmrFrameParameters) {
        require(parameters.sourceId in 0..0xffffff) { "Invalid source ID" }
        require(parameters.destinationId in 0..0xffffff) { "Invalid destination ID" }
        require(parameters.repeaterId in 0..0xffffffffL && parameters.streamId in 0..0xffffffffL)
        require(parameters.slot in 1..2) { "Invalid slot" }
        require(parameters.colorCode in 0..15) { "Invalid color code" }
    }

    private fun lc(parameters: DmrFrameParameters) = byteArrayOf(
        if (parameters.isGroupCall) 0 else 3, 0, 0,
        (parameters.destinationId shr 16).toByte(), (parameters.destinationId shr 8).toByte(), parameters.destinationId.toByte(),
        (parameters.sourceId shr 16).toByte(), (parameters.sourceId shr 8).toByte(), parameters.sourceId.toByte(),
    )

    private fun encodeFullLc(payload: ByteArray, dataType: Int, crcMask: Int, parameters: DmrFrameParameters) {
        var fullLc = lc(parameters)
        val parity = rs129Parity(fullLc)
        fullLc += byteArrayOf((parity[2].toInt() xor crcMask).toByte(), (parity[1].toInt() xor crcMask).toByte(), (parity[0].toInt() xor crcMask).toByte())
        applySlotType(payload, dataType, parameters.colorCode)
        val encoded = bptcEncode(fullLc)
        encoded.copyInto(payload, 0, 0, 12)
        payload[12] = ((payload[12].toInt() and 0x3f) or (encoded[12].toInt() and 0xc0)).toByte()
        payload[20] = ((payload[20].toInt() and 0xfc) or (encoded[20].toInt() and 0x03)).toByte()
        encoded.copyInto(payload, 21, 21, 33)
    }

    private fun dmrd(payload: ByteArray, sequence: Int, control: Int, parameters: DmrFrameParameters): ByteArray {
        val frame = ByteArray(55)
        "DMRD".toByteArray(Charsets.US_ASCII).copyInto(frame)
        frame[4] = sequence.toByte()
        writeUInt24(parameters.sourceId, frame, 5)
        writeUInt24(parameters.destinationId, frame, 8)
        writeUInt32(parameters.repeaterId, frame, 11)
        frame[15] = ((if (parameters.slot == 2) 0x80 else 0) or (if (parameters.isGroupCall) 0 else 0x40) or control).toByte()
        writeUInt32Le(parameters.streamId, frame, 16)
        payload.copyInto(frame, 20)
        return frame
    }

    private fun applySync(sync: IntArray, payload: ByteArray) {
        for (index in 0 until 7) {
            payload[index + 13] = ((payload[index + 13].toInt() and syncMask[index].inv()) or sync[index]).toByte()
        }
    }

    private fun applySlotType(payload: ByteArray, dataType: Int, colorCode: Int) {
        val encoded = golay2087(byteArrayOf(((colorCode shl 4) or dataType).toByte(), 0, 0))
        payload[12] = ((payload[12].toInt() and 0xc0) or ((encoded[0].toInt() shr 2) and 0x3f)).toByte()
        payload[13] = ((payload[13].toInt() and 0x0f) or ((encoded[0].toInt() shl 6) and 0xc0) or ((encoded[1].toInt() shr 2) and 0x30)).toByte()
        payload[19] = ((payload[19].toInt() and 0xf0) or ((encoded[1].toInt() shr 2) and 0x0f)).toByte()
        payload[20] = ((payload[20].toInt() and 0x03) or ((encoded[1].toInt() shl 6) and 0xc0) or ((encoded[2].toInt() shr 2) and 0x3c)).toByte()
    }

    private fun embedLc(payload: ByteArray, burst: Int, parameters: DmrFrameParameters) {
        val raw = embeddedLcBits(parameters)
        val lcss: Int
        if (burst in 1..4) {
            val chunk = burst - 1
            val signalling = BooleanArray(40)
            raw.copyInto(signalling, 4, chunk * 32, chunk * 32 + 32)
            val bytes = ByteArray(5) { byte(signalling, it * 8).toByte() }
            payload[14] = ((payload[14].toInt() and 0xf0) or (bytes[0].toInt() and 0x0f)).toByte()
            payload[15] = bytes[1]; payload[16] = bytes[2]; payload[17] = bytes[3]
            payload[18] = ((payload[18].toInt() and 0xf0) or (bytes[4].toInt() and 0xf0)).toByte()
            lcss = if (chunk == 0) 1 else if (chunk == 3) 2 else 3
        } else {
            payload[14] = (payload[14].toInt() and 0xf0).toByte()
            payload[15] = 0; payload[16] = 0; payload[17] = 0
            payload[18] = (payload[18].toInt() and 0x0f).toByte()
            lcss = 0
        }
        val emb = qr1676((parameters.colorCode shl 4) or ((lcss shl 1) and 0x06))
        payload[13] = ((payload[13].toInt() and 0xf0) or ((emb[0].toInt() shr 4) and 0x0f)).toByte()
        payload[14] = ((payload[14].toInt() and 0x0f) or ((emb[0].toInt() shl 4) and 0xf0)).toByte()
        payload[18] = ((payload[18].toInt() and 0xf0) or ((emb[1].toInt() shr 4) and 0x0f)).toByte()
        payload[19] = ((payload[19].toInt() and 0x0f) or ((emb[1].toInt() shl 4) and 0xf0)).toByte()
    }

    private fun embeddedLcBits(parameters: DmrFrameParameters): BooleanArray {
        val lcBytes = lc(parameters)
        val payload = bits(lcBytes)
        val crc = crc5(lcBytes)
        val matrix = BooleanArray(128)
        matrix[106] = crc and 0x01 != 0; matrix[90] = crc and 0x02 != 0
        matrix[74] = crc and 0x04 != 0; matrix[58] = crc and 0x08 != 0; matrix[42] = crc and 0x10 != 0
        var position = 0
        listOf(0 until 11, 16 until 27, 32 until 42, 48 until 58, 64 until 74, 80 until 90, 96 until 106).forEach { range ->
            range.forEach { index -> matrix[index] = payload[position++] }
        }
        for (row in 0 until 7) {
            val start = row * 16
            val rowBits = matrix.copyOfRange(start, start + 16)
            encodeHamming16114(rowBits)
            rowBits.copyInto(matrix, start)
        }
        for (column in 0 until 16) {
            var parity = false
            for (row in 0 until 7) parity = parity xor matrix[column + row * 16]
            matrix[column + 112] = parity
        }
        val raw = BooleanArray(128)
        var source = 0
        for (index in 0 until 128) {
            raw[index] = matrix[source]
            source += 16
            if (source > 127) source -= 127
        }
        return raw
    }

    private fun encodeHamming15113(bits: BooleanArray) {
        bits[11] = bits[0] xor bits[1] xor bits[2] xor bits[3] xor bits[5] xor bits[7] xor bits[8]
        bits[12] = bits[1] xor bits[2] xor bits[3] xor bits[4] xor bits[6] xor bits[8] xor bits[9]
        bits[13] = bits[2] xor bits[3] xor bits[4] xor bits[5] xor bits[7] xor bits[9] xor bits[10]
        bits[14] = bits[0] xor bits[1] xor bits[2] xor bits[4] xor bits[6] xor bits[7] xor bits[10]
    }
    private fun encodeHamming1393(bits: BooleanArray) {
        bits[9] = bits[0] xor bits[1] xor bits[3] xor bits[5] xor bits[6]
        bits[10] = bits[0] xor bits[1] xor bits[2] xor bits[4] xor bits[6] xor bits[7]
        bits[11] = bits[0] xor bits[1] xor bits[2] xor bits[3] xor bits[5] xor bits[7] xor bits[8]
        bits[12] = bits[0] xor bits[2] xor bits[4] xor bits[5] xor bits[8]
    }
    private fun encodeHamming16114(bits: BooleanArray) {
        bits[11] = bits[0] xor bits[1] xor bits[2] xor bits[3] xor bits[5] xor bits[7] xor bits[8]
        bits[12] = bits[1] xor bits[2] xor bits[3] xor bits[4] xor bits[6] xor bits[8] xor bits[9]
        bits[13] = bits[2] xor bits[3] xor bits[4] xor bits[5] xor bits[7] xor bits[9] xor bits[10]
        bits[14] = bits[0] xor bits[1] xor bits[2] xor bits[4] xor bits[6] xor bits[7] xor bits[10]
        bits[15] = bits[0] xor bits[2] xor bits[5] xor bits[6] xor bits[8] xor bits[9] xor bits[10]
    }

    private fun qr1676(value: Int): ByteArray {
        val encoded = qrTable[(value shr 1) and 0x7f]
        return byteArrayOf((encoded shr 8).toByte(), encoded.toByte())
    }

    private fun gfMultiply(left: Int, right: Int): Int {
        var a = left; var b = right; var result = 0
        while (b != 0) {
            if (b and 1 != 0) result = result xor a
            val carry = a and 0x80 != 0
            a = (a shl 1) and 0xff
            if (carry) a = a xor 0x1d
            b = b ushr 1
        }
        return result
    }

    private fun bits(data: ByteArray) = BooleanArray(data.size * 8) { index ->
        data[index / 8].toInt() and (0x80 ushr (index % 8)) != 0
    }
    private fun byte(bits: BooleanArray, offset: Int): Int = (0 until 8).fold(0) { value, index ->
        value or if (bits[offset + index]) 0x80 ushr index else 0
    }
    private fun writeUInt24(value: Long, bytes: ByteArray, offset: Int) {
        bytes[offset] = (value shr 16).toByte(); bytes[offset + 1] = (value shr 8).toByte(); bytes[offset + 2] = value.toByte()
    }
    private fun writeUInt32(value: Long, bytes: ByteArray, offset: Int) {
        bytes[offset] = (value shr 24).toByte(); bytes[offset + 1] = (value shr 16).toByte(); bytes[offset + 2] = (value shr 8).toByte(); bytes[offset + 3] = value.toByte()
    }
    private fun writeUInt32Le(value: Long, bytes: ByteArray, offset: Int) {
        bytes[offset] = value.toByte(); bytes[offset + 1] = (value shr 8).toByte(); bytes[offset + 2] = (value shr 16).toByte(); bytes[offset + 3] = (value shr 24).toByte()
    }

    private val golayTable = intArrayOf(
        0x0000,0xb08e,0xe093,0x501d,0x70a9,0xc027,0x903a,0x20b4,0x60dc,0xd052,0x804f,0x30c1,0x1075,0xa0fb,0xf0e6,0x4068,
        0x7036,0xc0b8,0x90a5,0x202b,0x009f,0xb011,0xe00c,0x5082,0x10ea,0xa064,0xf079,0x40f7,0x6043,0xd0cd,0x80d0,0x305e,
        0xd06c,0x60e2,0x30ff,0x8071,0xa0c5,0x104b,0x4056,0xf0d8,0xb0b0,0x003e,0x5023,0xe0ad,0xc019,0x7097,0x208a,0x9004,
        0xa05a,0x10d4,0x40c9,0xf047,0xd0f3,0x607d,0x3060,0x80ee,0xc086,0x7008,0x2015,0x909b,0xb02f,0x00a1,0x50bc,0xe032,
        0x90d9,0x2057,0x704a,0xc0c4,0xe070,0x50fe,0x00e3,0xb06d,0xf005,0x408b,0x1096,0xa018,0x80ac,0x3022,0x603f,0xd0b1,
        0xe0ef,0x5061,0x007c,0xb0f2,0x9046,0x20c8,0x70d5,0xc05b,0x8033,0x30bd,0x60a0,0xd02e,0xf09a,0x4014,0x1009,0xa087,
        0x40b5,0xf03b,0xa026,0x10a8,0x301c,0x8092,0xd08f,0x6001,0x2069,0x90e7,0xc0fa,0x7074,0x50c0,0xe04e,0xb053,0x00dd,
        0x3083,0x800d,0xd010,0x609e,0x402a,0xf0a4,0xa0b9,0x1037,0x505f,0xe0d1,0xb0cc,0x0042,0x20f6,0x9078,0xc065,0x70eb,
        0xa03d,0x10b3,0x40ae,0xf020,0xd094,0x601a,0x3007,0x8089,0xc0e1,0x706f,0x2072,0x90fc,0xb048,0x00c6,0x50db,0xe055,
        0xd00b,0x6085,0x3098,0x8016,0xa0a2,0x102c,0x4031,0xf0bf,0xb0d7,0x0059,0x5044,0xe0ca,0xc07e,0x70f0,0x20ed,0x9063,
        0x7051,0xc0df,0x90c2,0x204c,0x00f8,0xb076,0xe06b,0x50e5,0x108d,0xa003,0xf01e,0x4090,0x6024,0xd0aa,0x80b7,0x3039,
        0x0067,0xb0e9,0xe0f4,0x507a,0x70ce,0xc040,0x905d,0x20d3,0x60bb,0xd035,0x8028,0x30a6,0x1012,0xa09c,0xf081,0x400f,
        0x30e4,0x806a,0xd077,0x60f9,0x404d,0xf0c3,0xa0de,0x1050,0x5038,0xe0b6,0xb0ab,0x0025,0x2091,0x901f,0xc002,0x708c,
        0x40d2,0xf05c,0xa041,0x10cf,0x307b,0x80f5,0xd0e8,0x6066,0x200e,0x9080,0xc09d,0x7013,0x50a7,0xe029,0xb034,0x00ba,
        0xe088,0x5006,0x001b,0xb095,0x9021,0x20af,0x70b2,0xc03c,0x8054,0x30da,0x60c7,0xd049,0xf0fd,0x4073,0x106e,0xa0e0,
        0x90be,0x2030,0x702d,0xc0a3,0xe017,0x5099,0x0084,0xb00a,0xf062,0x40ec,0x10f1,0xa07f,0x80cb,0x3045,0x6058,0xd0d6,
    )

    private val qrTable = intArrayOf(
        0x0000,0x0273,0x04e5,0x0696,0x09c9,0x0bba,0x0d2c,0x0f5f,0x11e2,0x1391,0x1507,0x1774,0x182b,0x1a58,0x1cce,0x1ebd,
        0x21b7,0x23c4,0x2552,0x2721,0x287e,0x2a0d,0x2c9b,0x2ee8,0x3055,0x3226,0x34b0,0x36c3,0x399c,0x3bef,0x3d79,0x3f0a,
        0x411e,0x436d,0x45fb,0x4788,0x48d7,0x4aa4,0x4c32,0x4e41,0x50fc,0x528f,0x5419,0x566a,0x5935,0x5b46,0x5dd0,0x5fa3,
        0x60a9,0x62da,0x644c,0x663f,0x6960,0x6b13,0x6d85,0x6ff6,0x714b,0x7338,0x75ae,0x77dd,0x7882,0x7af1,0x7c67,0x7e14,
        0x804f,0x823c,0x84aa,0x86d9,0x8986,0x8bf5,0x8d63,0x8f10,0x91ad,0x93de,0x9548,0x973b,0x9864,0x9a17,0x9c81,0x9ef2,
        0xa1f8,0xa38b,0xa51d,0xa76e,0xa831,0xaa42,0xacd4,0xaea7,0xb01a,0xb269,0xb4ff,0xb68c,0xb9d3,0xbba0,0xbd36,0xbf45,
        0xc151,0xc322,0xc5b4,0xc7c7,0xc898,0xcaeb,0xcc7d,0xce0e,0xd0b3,0xd2c0,0xd456,0xd625,0xd97a,0xdb09,0xdd9f,0xdfec,
        0xe0e6,0xe295,0xe403,0xe670,0xe92f,0xeb5c,0xedca,0xefb9,0xf104,0xf377,0xf5e1,0xf792,0xf8cd,0xfabe,0xfc28,0xfe5b,
    )
}
