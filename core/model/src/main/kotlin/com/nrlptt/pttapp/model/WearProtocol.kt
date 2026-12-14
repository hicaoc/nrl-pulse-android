package com.nrlptt.pttapp.model

object WearProtocol {
    const val START = "/nrl/ptt/start"
    const val STOP = "/nrl/ptt/stop"
    const val SNAPSHOT = "/nrl/snapshot"
    const val PCM_CHANNEL = "/nrl/pcm"
    const val ROOMS = "/nrl/rooms"
}

data class WearAudioPacket(val sequence: Int, val pcm: ByteArray) {
    fun encode(): ByteArray {
        require(pcm.size <= 3200 && pcm.size % 2 == 0) { "Invalid Wear PCM" }
        return java.nio.ByteBuffer.allocate(6 + pcm.size).putInt(sequence).putShort(pcm.size.toShort()).put(pcm).array()
    }
    companion object {
        fun decode(data: ByteArray): WearAudioPacket {
            require(data.size >= 6)
            val buffer = java.nio.ByteBuffer.wrap(data)
            val sequence = buffer.int
            val size = buffer.short.toInt() and 0xffff
            require(size <= 3200 && size % 2 == 0 && data.size == size + 6)
            return WearAudioPacket(sequence, ByteArray(size).also(buffer::get))
        }
    }
}

class BoundedWearAudioBuffer(private val capacity: Int = 8) {
    private val packets = ArrayDeque<WearAudioPacket>()
    @Synchronized fun offer(packet: WearAudioPacket) {
        if (packets.lastOrNull()?.sequence == packet.sequence) return
        packets += packet
        while (packets.size > capacity) packets.removeFirst()
    }
    @Synchronized fun poll(): WearAudioPacket? = packets.removeFirstOrNull()
    @Synchronized fun clear() = packets.clear()
    @Synchronized fun size() = packets.size
}
