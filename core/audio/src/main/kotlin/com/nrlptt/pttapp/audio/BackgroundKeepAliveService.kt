package com.nrlptt.pttapp.audio

import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class BackgroundKeepAlive(
    private val engine: AudioEngine,
    private val isPlaybackHealthy: () -> Boolean = { engine.isRunning },
    private val onEngineStalled: () -> Unit = {},
) : AutoCloseable {
    private val executor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "audio-keep-alive").apply { isDaemon = true }
    }
    private var tick: ScheduledFuture<*>? = null
    @Volatile private var voiceStartedAt: Long? = null
    private var confirmedWorking = true
    private var stalledTicks = 0
    private var lastRecovery = 0L

    @Synchronized
    fun start() {
        if (tick != null) return
        confirmedWorking = true
        stalledTicks = 0
        runCatching { if (!engine.isRunning) engine.start() }
        tick = try {
            executor.scheduleWithFixedDelay(::checkHealth, 1, 1, TimeUnit.SECONDS)
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            null
        }
    }

    @Synchronized
    fun stop() {
        tick?.cancel(false)
        tick = null
        voiceStartedAt = null
        stalledTicks = 0
    }

    fun setVoiceActive(active: Boolean, nowMs: Long = System.currentTimeMillis()) {
        voiceStartedAt = if (active) voiceStartedAt ?: nowMs else null
    }
    fun notifyAudioRestarted() { confirmedWorking = true; stalledTicks = 0 }
    fun notifyAudioInterrupted() { confirmedWorking = false }

    private fun checkHealth() {
        runCatching {
            if (!confirmedWorking && (voiceStartedAt?.let { System.currentTimeMillis() - it > 3000 } == true)) engine.start()
            if (!engine.isRunning) engine.start()
            if (isPlaybackHealthy()) {
                stalledTicks = 0
                return
            }
            stalledTicks++
            val now = System.currentTimeMillis()
            if (stalledTicks >= 2 && now - lastRecovery >= 10_000) {
                stalledTicks = 0
                lastRecovery = now
                onEngineStalled()
            }
        }
    }

    override fun close() {
        stop()
        executor.shutdownNow()
    }
}
