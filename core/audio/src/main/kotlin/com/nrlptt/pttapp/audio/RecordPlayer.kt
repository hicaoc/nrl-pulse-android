package com.nrlptt.pttapp.audio

fun interface PlaybackStopHandle { fun stop() }

class RecordPlayer(
    private val engine: AudioEngine,
    private val onPreparePlayback: (() -> Unit)? = null,
) {
    private val liveSources = listOf(AudioSource.NRL, AudioSource.DMR, AudioSource.FMO)
    private var generation = 0L
    private var resumeEngine = false
    private var mutedBeforePlayback = mapOf<AudioSource, Boolean>()
    var isPlaying = false
        private set

    @Synchronized
    fun play(samples: ShortArray, sampleRate: Int, onComplete: (() -> Unit)? = null): PlaybackStopHandle {
        require(samples.isNotEmpty() && sampleRate > 0)
        finishCurrent(stopEngine = false)
        val current = ++generation
        resumeEngine = engine.isRunning()
        mutedBeforePlayback = liveSources.associateWith(engine::isMuted)
        liveSources.forEach { source ->
            engine.setMuted(source, true)
            engine.stop(source)
        }
        isPlaying = true
        try {
            onPreparePlayback?.invoke()
            engine.start()
            engine.play(samples, sampleRate, AudioSource.RECORD) {
                if (finish(current)) onComplete?.invoke()
            }
        } catch (error: Throwable) {
            finishCurrent(stopEngine = true)
            throw error
        }
        return PlaybackStopHandle { stop(current) }
    }

    fun currentStopHandle(): PlaybackStopHandle? = synchronized(this) {
        if (!isPlaying) null else {
            val current = generation
            PlaybackStopHandle { stop(current) }
        }
    }

    fun stop() = stop(generation)

    private fun stop(expected: Long) {
        synchronized(this) { if (generation != expected) return }
        finishCurrent(stopEngine = true)
    }

    private fun finishCurrent(stopEngine: Boolean) {
        if (!isPlaying) return
        generation++
        engine.stop(AudioSource.RECORD)
        mutedBeforePlayback.forEach { (source, muted) -> engine.setMuted(source, muted) }
        isPlaying = false
        if (stopEngine && !resumeEngine && !engine.isTransmitting && !engine.hasActiveLiveAudio()) {
            engine.stop()
        }
    }

    private fun finish(expected: Long): Boolean = synchronized(this) {
        if (!isPlaying || generation != expected) return@synchronized false
        finishCurrent(stopEngine = true)
        true
    }

    private fun AudioEngine.isRunning(): Boolean = isRunning
}
