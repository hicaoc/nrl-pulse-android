package com.nrlptt.pttapp.audio

data class JitterFrame(val sequence: Int, val payload: ByteArray)

data class JitterStats(
    val receivedPackets: Int = 0,
    val playedPackets: Int = 0,
    val lostPackets: Int = 0,
    val duplicatePackets: Int = 0,
    val latePackets: Int = 0,
    val underruns: Int = 0,
    val droppedPackets: Int = 0,
    val targetPackets: Int = 0,
)

class JitterBuffer(
    private val initialTargetPackets: Int = 2,
    private val maxTargetPackets: Int = 6,
    private val maxBufferedPackets: Int = 12,
) {
    private data class Entry(val sequence: Int, val payload: ByteArray)

    private val pending = mutableListOf<Entry>()
    private var expected: Int? = null
    private var started = false
    private var hasStartedPlayback = false
    private var target = initialTargetPackets
    private var consecutiveUnderruns = 0
    private var startupStallTicks = 0
    var stats = JitterStats(targetPackets = initialTargetPackets)
        private set

    init {
        require(initialTargetPackets > 0 && maxTargetPackets >= initialTargetPackets && maxBufferedPackets >= initialTargetPackets)
    }

    @Synchronized
    fun push(sequence: Int, payload: ByteArray) {
        val normalized = sequence and 0xffff
        stats = stats.copy(receivedPackets = stats.receivedPackets + 1)
        val currentExpected = expected
        if (currentExpected == null) expected = normalized
        else if (distance(normalized, currentExpected) >= 0x8000) {
            stats = stats.copy(latePackets = stats.latePackets + 1)
            return
        }
        if (pending.any { it.sequence == normalized }) {
            stats = stats.copy(duplicatePackets = stats.duplicatePackets + 1)
            return
        }
        pending += Entry(normalized, payload.copyOf())
        if (pending.size > maxBufferedPackets) {
            val basis = expected ?: normalized
            val farthest = pending.maxByOrNull { distance(it.sequence, basis) }!!
            pending.remove(farthest)
            stats = stats.copy(droppedPackets = stats.droppedPackets + 1)
        }
    }

    @Synchronized
    fun next(): JitterFrame? {
        val currentExpected = expected ?: return null
        if (!started) {
            if (contiguousPackets(currentExpected) < target) {
                val canBreakStall = pending.size >= target &&
                    (startupStallTicks >= STARTUP_STALL_TICKS || pending.size >= maxTargetPackets)
                if (!canBreakStall) {
                    if (pending.isNotEmpty()) startupStallTicks++
                    if (hasStartedPlayback) recordUnderrun()
                    return null
                }
            }
            started = true
            startupStallTicks = 0
        }
        take(currentExpected)?.let { return it }
        val next = pending.minByOrNull { distance(it.sequence, currentExpected) }
        if (next != null) {
            val missing = distance(next.sequence, currentExpected)
            stats = stats.copy(lostPackets = stats.lostPackets + missing)
            expected = next.sequence
            return take(next.sequence)
        }
        started = false
        startupStallTicks = 0
        recordUnderrun()
        return null
    }

    private fun recordUnderrun() {
        consecutiveUnderruns++
        if (consecutiveUnderruns >= 3 && target < maxTargetPackets) {
            target++
            consecutiveUnderruns = 0
            stats = stats.copy(targetPackets = target)
        }
        stats = stats.copy(underruns = stats.underruns + 1)
    }

    private fun contiguousPackets(start: Int): Int {
        var sequence = start
        var count = 0
        while (count < target && pending.any { it.sequence == sequence }) {
            count++
            sequence = (sequence + 1) and 0xffff
        }
        return count
    }

    private fun take(sequence: Int): JitterFrame? {
        val index = pending.indexOfFirst { it.sequence == sequence }
        if (index < 0) return null
        val entry = pending.removeAt(index)
        expected = (sequence + 1) and 0xffff
        consecutiveUnderruns = 0
        hasStartedPlayback = true
        stats = stats.copy(playedPackets = stats.playedPackets + 1)
        return JitterFrame(entry.sequence, entry.payload)
    }

    @Synchronized
    fun reset() {
        pending.clear()
        expected = null
        started = false
        hasStartedPlayback = false
        target = initialTargetPackets
        consecutiveUnderruns = 0
        startupStallTicks = 0
        stats = JitterStats(targetPackets = initialTargetPackets)
    }

    private fun distance(sequence: Int, expected: Int): Int = (sequence - expected) and 0xffff

    private companion object {
        const val STARTUP_STALL_TICKS = 3
    }
}
