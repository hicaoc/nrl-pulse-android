package com.nrlptt.pttapp.audio

object G711Codec {
    fun encodeALaw(sample: Short): Byte {
        val value = sample.toInt()
        val sign = if (value >= 0) 0x80 else 0
        var magnitude = if (value >= 0) value else if (value == Short.MIN_VALUE.toInt()) 32767 else -value
        magnitude = (magnitude + 132).coerceAtMost(32767 + 132)
        var segment = 7
        var mask = 0x4000
        while (segment > 0 && magnitude and mask == 0) {
            segment--
            mask = mask shr 1
        }
        val quant = (magnitude shr (segment + 3)) and 0x0f
        return (sign or (segment shl 4) or quant xor 0x55).toByte()
    }

    fun decodeALaw(value: Byte): Short {
        val code = value.toInt() and 0xff xor 0x55
        val sign = code and 0x80
        val segment = code and 0x70 shr 4
        var sample = (code and 0x0f shl 4) or 0x08
        if (segment > 0) sample = sample + 0x100 shl segment - 1
        return (if (sign != 0) sample else -sample).toShort()
    }

    fun encodeALaw(samples: ShortArray): ByteArray = ByteArray(samples.size) { encodeALaw(samples[it]) }
    fun decodeALaw(data: ByteArray): ShortArray = ShortArray(data.size) { decodeALaw(data[it]) }
}
