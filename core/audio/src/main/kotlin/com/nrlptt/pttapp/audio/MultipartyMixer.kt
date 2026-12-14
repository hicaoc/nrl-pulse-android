package com.nrlptt.pttapp.audio

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class MultipartyMixer(
    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "multiparty-mixer").apply { isDaemon = true }
    },
    private val output: (ShortArray, Int, AudioSource) -> Unit,
) : AutoCloseable {
    private val lock = Any()
    private val inputs = linkedMapOf<String, ShortArray>()
    @Volatile private var running = false
    private var tick: java.util.concurrent.ScheduledFuture<*>? = null

    val activeInputCount: Int get() = synchronized(lock) { inputs.size }
    fun queueDepthSnapshot(): Map<String, Int> = synchronized(lock) { inputs.mapValues { it.value.size } }

    fun write(speakerKey: String, samples: ShortArray) {
        if (samples.isEmpty()) return
        synchronized(lock) {
            val combined = (inputs[speakerKey] ?: ShortArray(0)) + samples
            inputs[speakerKey] = if (combined.size > MAX_QUEUE_SAMPLES)
                combined.copyOfRange(combined.size - MAX_QUEUE_SAMPLES, combined.size) else combined
        }
    }

    fun detach(speakerKey: String) = synchronized(lock) { inputs.remove(speakerKey) }

    fun mixOnce(): ShortArray? {
        val mixed = IntArray(FRAME_SIZE)
        var contributors = 0
        synchronized(lock) {
            inputs.entries.forEach { (key, queue) ->
                if (queue.size < FRAME_SIZE) return@forEach
                repeat(FRAME_SIZE) { index -> mixed[index] += queue[index] }
                inputs[key] = queue.copyOfRange(FRAME_SIZE, queue.size)
                contributors++
            }
        }
        if (contributors == 0) return null
        return ShortArray(FRAME_SIZE) { index -> mixed[index].coerceIn(-32768, 32767).toShort() }
            .also { output(it, SAMPLE_RATE, AudioSource.NRL) }
    }

    @Synchronized
    fun start() {
        if (running) return
        running = true
        tick = executor.scheduleWithFixedDelay({ if (running) mixOnce() }, FRAME_MS, FRAME_MS, TimeUnit.MILLISECONDS)
    }

    @Synchronized
    fun teardown() {
        running = false
        tick?.cancel(false)
        tick = null
        synchronized(lock) { inputs.clear() }
    }

    override fun close() {
        teardown()
        executor.shutdownNow()
    }

    companion object {
        private const val FRAME_MS = 20L
        private const val FRAME_SIZE = 320
        private const val SAMPLE_RATE = 16000
        private const val MAX_QUEUE_SAMPLES = 8000
    }
}
