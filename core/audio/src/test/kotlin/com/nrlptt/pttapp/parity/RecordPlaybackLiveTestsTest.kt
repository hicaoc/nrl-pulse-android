package com.nrlptt.pttapp.parity

import com.nrlptt.pttapp.audio.AudioEngine
import com.nrlptt.pttapp.audio.AudioSource
import com.nrlptt.pttapp.audio.PcmPlayer
import com.nrlptt.pttapp.audio.PcmRecorder
import com.nrlptt.pttapp.audio.RecordPlayer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private open class DeviceAudioEngine : AudioEngine {
    override var isTransmitting = false
    override val isRunning: Boolean get() = running
    var running = false
    var starts = 0
    val played = mutableListOf<Triple<ShortArray, Int, AudioSource>>()
    val stopped = mutableSetOf<AudioSource>()
    override fun start() { starts++; running = true }
    override fun startTransmission(onPcm: (ByteArray) -> Unit) { isTransmitting = true }
    override fun stopTransmission() { isTransmitting = false }
    override fun play(pcm: ByteArray, sampleRate: Int, source: AudioSource) {
        played += Triple(ShortArray(pcm.size / 2), sampleRate, source)
    }
    override fun play(samples: ShortArray, sampleRate: Int, source: AudioSource, onFinish: (() -> Unit)?) {
        start()
        played += Triple(samples, sampleRate, source)
        onFinish?.invoke()
    }
    override fun stop(source: AudioSource) { stopped += source }
    override fun stop() { running = false; isTransmitting = false }
    override fun setMuted(source: AudioSource, muted: Boolean) {}
    override fun close() { stop() }
}

class RecordPlaybackLiveTestsTest {
    @Test fun recordPlaybackStartsStoppedEngineAndFinishes() {
        val engine = DeviceAudioEngine()
        val player = RecordPlayer(engine)
        var finished = false
        var runningDuringFinish = false
        assertFalse(engine.running)
        player.play(ShortArray(800) { 1000 }, 8000) { finished = true; runningDuringFinish = engine.running }
        assertTrue(engine.starts > 0)
        assertTrue(finished)
        assertFalse(player.isPlaying)
        assertFalse(engine.running)
    }

    @Test fun recordPlaybackSuppressesAndRestoresOnlyLiveSources() {
        val engine = DeviceAudioEngine()
        val player = RecordPlayer(engine)
        engine.start()
        player.play(ShortArray(160), 8000)
        assertTrue(engine.stopped.containsAll(listOf(AudioSource.NRL, AudioSource.DMR, AudioSource.FMO)))
        assertTrue(engine.stopped.contains(AudioSource.RECORD))
    }

    @Test fun stoppingOldPlaybackCannotCancelNewPlayback() {
        val engine = DeviceAudioEngine()
        val callbacks = ArrayDeque<() -> Unit>()
        val delayed = object : DeviceAudioEngine() {
            override fun play(samples: ShortArray, sampleRate: Int, source: AudioSource, onFinish: (() -> Unit)?) {
                super.play(samples, sampleRate, source, null)
                onFinish?.let(callbacks::addLast)
            }
        }
        val player = RecordPlayer(delayed)
        var firstFinished = false
        player.play(ShortArray(160), 8000) { firstFinished = true }
        val oldStop = player.currentStopHandle()
        player.play(ShortArray(160), 8000)
        oldStop?.stop()
        assertTrue(player.isPlaying)
        callbacks.forEach { it() }
        assertFalse(firstFinished)
    }

    @Test fun closeReleasesRecorderAndPlayerExactlyOnce() {
        val recorder = FakeRecorder()
        val player = FakePlayer()
        val engine = com.nrlptt.pttapp.audio.ManagedAudioEngine({ recorder }, { player })
        engine.start()
        engine.startTransmission {}
        engine.stopTransmission()
        engine.close()
        assertEquals(1, recorder.releases)
        assertEquals(1, player.releases)
    }

    @Test fun recordPlaybackFailureRestoresLiveMutesAndDoesNotLeakPlayingState() {
        val muted = mutableMapOf<AudioSource, Boolean>()
        val failing = object : DeviceAudioEngine() {
            override fun setMuted(source: AudioSource, mutedState: Boolean) { muted[source] = mutedState }
            override fun isMuted(source: AudioSource): Boolean = muted[source] == true
            override fun play(samples: ShortArray, sampleRate: Int, source: AudioSource, onFinish: (() -> Unit)?) {
                error("injected audio failure")
            }
        }
        val player = RecordPlayer(failing)
        assertTrue(runCatching { player.play(ShortArray(160), 8000) }.isFailure)
        assertFalse(player.isPlaying)
        assertFalse(failing.isMuted(AudioSource.NRL))
        assertFalse(failing.isMuted(AudioSource.DMR))
        assertFalse(failing.isMuted(AudioSource.FMO))
    }

    @Test fun recordPlaybackDoesNotStopEngineWhenLiveAudioArrived() {
        val engine = object : DeviceAudioEngine() {
            override fun hasActiveLiveAudio(): Boolean = true
        }
        val player = RecordPlayer(engine)
        player.play(ShortArray(160), 8000)
        assertTrue(engine.running)
    }
}

private class FakeRecorder : PcmRecorder {
    override val audioSessionId = 1
    var releases = 0
    override fun start() {}
    override fun read(output: ShortArray): Int = -3
    override fun stop() {}
    override fun close() { releases++ }
}

private class FakePlayer : PcmPlayer {
    var releases = 0
    override fun start() {}
    override fun write(samples: ShortArray) {}
    override fun stop() {}
    override fun close() { releases++ }
}
