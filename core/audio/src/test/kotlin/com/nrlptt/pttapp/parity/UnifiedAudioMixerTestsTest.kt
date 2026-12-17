package com.nrlptt.pttapp.parity

import com.nrlptt.pttapp.audio.AudioSource
import com.nrlptt.pttapp.audio.AudioTaskScheduler
import com.nrlptt.pttapp.audio.AudioTaskHandle
import com.nrlptt.pttapp.audio.UnifiedAudioMixer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

private class ManualAudioScheduler : AudioTaskScheduler {
    private data class Pending(val delayMs: Long, val task: () -> Unit)
    private val tasks = mutableListOf<Pending>()
    var clock = 0L
    override fun schedule(delayMs: Long, task: () -> Unit): AudioTaskHandle {
        val pending = Pending(clock + delayMs, task)
        tasks += pending
        return AudioTaskHandle { tasks.remove(pending) }
    }
    fun advanceBy(milliseconds: Long) {
        clock += milliseconds
        while (true) {
            val due = tasks.filter { it.delayMs <= clock }.sortedBy { it.delayMs }
            if (due.isEmpty()) break
            due.forEach { tasks.remove(it); it.task() }
        }
    }
    override fun close() { tasks.clear() }
}

private class MemorySettings : com.nrlptt.pttapp.audio.AudioMixerSettings {
    val gains = mutableMapOf<AudioSource, Float>()
    override fun gain(source: AudioSource) = gains[source]
    override fun setGain(source: AudioSource, gain: Float) { gains[source] = gain }
}

class UnifiedAudioMixerTestsTest {
    private val scheduler = ManualAudioScheduler()
    private val settings = MemorySettings()
    private val mixer = UnifiedAudioMixer(settings, scheduler)

    @Test
    fun multipleSourcesUseIndependentLevels() {
        val samples = ShortArray(800) { 1000 }
        listOf(AudioSource.NRL, AudioSource.DMR, AudioSource.FMO).forEach { mixer.play(samples, 8000, it) }
        listOf(AudioSource.NRL, AudioSource.DMR, AudioSource.FMO).forEach { assertTrue(mixer.level(it) > 0) }
    }

    @Test
    fun recordPlaybackFinishesWithoutStoppingOtherSources() {
        var finished = false
        mixer.play(ShortArray(800) { 1000 }, 8000, AudioSource.NRL)
        mixer.play(ShortArray(800) { 1000 }, 8000, AudioSource.RECORD) { finished = true }
        scheduler.advanceBy(100)
        assertTrue(finished)
        assertTrue(mixer.level(AudioSource.NRL) > 0)
    }

    @Test
    fun g711PacketKeepsDurationWhenResampledTo48kHz() {
        val output = UnifiedAudioMixer.resampleTo48kHz(ShortArray(160) { 1000 }, 8000)
        assertEquals(960, output.size)
        assertEquals(1000 / 32768f, output.first())
        assertEquals(1000 / 32768f, output.last())
    }

    @Test
    fun opusPacketKeepsDurationWhenResampledTo48kHz() {
        val output = UnifiedAudioMixer.resampleTo48kHz(ShortArray(320) { -1000 }, 16000)
        assertEquals(960, output.size)
        assertEquals(-1000 / 32768f, output.first())
        assertEquals(-1000 / 32768f, output.last())
    }

    @Test
    fun arbitraryG711PacketSizeKeepsDuration() {
        assertEquals(3000, UnifiedAudioMixer.resampleTo48kHz(ShortArray(500) { 1000 }, 8000).size)
    }

    @Test
    fun softwareMixerCombinesIndependentSources() {
        mixer.play(ShortArray(160) { 1000 }, 8000, AudioSource.NRL)
        mixer.play(ShortArray(160) { 1000 }, 8000, AudioSource.DMR)
        val output = mixer.mix(960)
        assertEquals(2000 / 32768f, output.first(), 0.00001f)
        assertEquals(2000 / 32768f, output.last(), 0.00001f)
    }

    @Test
    fun stoppedSourceDoesNotContributeToMixAndCancelsOldCompletion() {
        var finished = false
        mixer.play(ShortArray(160) { 1000 }, 8000, AudioSource.NRL) { finished = true }
        mixer.stop(AudioSource.NRL)
        scheduler.advanceBy(100)
        assertTrue(mixer.mix(960).all { it == 0f })
        assertEquals(false, finished)
    }

    @Test
    fun stopInvalidatesOnlyTheTargetSource() {
        var nrlFinished = false
        var dmrFinished = false
        mixer.play(ShortArray(160) { 1000 }, 8000, AudioSource.NRL) { nrlFinished = true }
        mixer.play(ShortArray(160) { 1000 }, 8000, AudioSource.DMR) { dmrFinished = true }
        mixer.stop(AudioSource.NRL)
        scheduler.advanceBy(30)
        assertEquals(false, nrlFinished)
        assertEquals(true, dmrFinished)
    }

    @Test
    fun gainDefaultsToUnityAndPersists() {
        assertEquals(1f, mixer.gain(AudioSource.NRL))
        mixer.setGain(0.25f, AudioSource.NRL)
        val restored = UnifiedAudioMixer(settings, scheduler)
        assertEquals(0.25f, restored.gain(AudioSource.NRL))
    }

    @Test
    fun muteDoesNotOverwriteConfiguredGain() {
        mixer.setGain(0.25f, AudioSource.DMR)
        mixer.setMuted(true, AudioSource.DMR)
        assertEquals(0.25f, mixer.gain(AudioSource.DMR))
        mixer.setMuted(false, AudioSource.DMR)
        assertEquals(0.25f, mixer.gain(AudioSource.DMR))
    }

    @Test
    fun mixUsesConfiguredGain() {
        mixer.play(ShortArray(160) { 1000 }, 8000, AudioSource.NRL)
        mixer.setGain(0.5f, AudioSource.NRL)
        assertEquals(500 / 32768f, mixer.mix(960).first(), 0.00001f)
    }

    @Test
    fun gainSupportsUpToTwoTimesAndClampsOutliers() {
        assertEquals(1f, mixer.gain(AudioSource.FMO))
        mixer.setGain(2.5f, AudioSource.FMO)
        assertEquals(2f, mixer.gain(AudioSource.FMO))
        mixer.setGain(-0.5f, AudioSource.FMO)
        assertEquals(0.1f, mixer.gain(AudioSource.FMO))
    }

    @Test
    fun outputClipsSafelyWhenSourcesExceedFullScale() {
        mixer.play(ShortArray(160) { 20000 }, 8000, AudioSource.NRL)
        mixer.play(ShortArray(160) { 20000 }, 8000, AudioSource.DMR)
        mixer.setGain(2f, AudioSource.NRL)
        assertTrue(mixer.mix(960).all { it <= 1f })
    }

    @Test
    fun recordSupportsSixtySecondBufferAndInvalidPacketsAreIgnored() {
        mixer.play(ShortArray(0), 8000, AudioSource.RECORD)
        mixer.play(ShortArray(160), 0, AudioSource.RECORD)
        assertEquals(0, mixer.stats(AudioSource.RECORD).samplesWritten)
        val stored = UnifiedAudioMixer(settings, scheduler)
        assertEquals(2_880_000, stored.capacity(AudioSource.RECORD))
        assertEquals(96_000, stored.capacity(AudioSource.NRL))
    }

    @Test
    fun dmrDualSlotSubChannelsMixSimultaneouslyAndShareDmrGainAndMute() {
        mixer.playChannel(ShortArray(160) { 1000 }, 8000, AudioSource.DMR, UnifiedAudioMixer.CHANNEL_DMR_TS1)
        mixer.playChannel(ShortArray(160) { 1000 }, 8000, AudioSource.DMR, UnifiedAudioMixer.CHANNEL_DMR_TS2)
        mixer.setGain(0.5f, AudioSource.DMR)
        val mixed = mixer.mix(960)
        assertEquals(1000 / 32768f, mixed.first(), 0.00001f)

        mixer.playChannel(ShortArray(160) { 1000 }, 8000, AudioSource.DMR, UnifiedAudioMixer.CHANNEL_DMR_TS1)
        mixer.playChannel(ShortArray(160) { 1000 }, 8000, AudioSource.DMR, UnifiedAudioMixer.CHANNEL_DMR_TS2)
        mixer.setMuted(true, AudioSource.DMR)
        assertTrue(mixer.mix(960).all { it == 0f })
        mixer.setMuted(false, AudioSource.DMR)

        mixer.play(ShortArray(160) { 1000 }, 8000, AudioSource.NRL)
        mixer.playChannel(ShortArray(160) { 1000 }, 8000, AudioSource.DMR, UnifiedAudioMixer.CHANNEL_DMR_TS1)
        mixer.stop(AudioSource.DMR)
        assertEquals(1000 / 32768f, mixer.mix(960).first(), 0.00001f)
    }

    @Test
    fun previewChannelPlaysWhenLiveChannelsMutedAndSupportsShortClips() {
        mixer.setMuted(true, AudioSource.NRL)
        mixer.setMuted(true, AudioSource.DMR)
        mixer.setMuted(true, AudioSource.FMO)
        // Short 10ms clip (< 20ms initial buffer) must still play immediately on preview channel
        mixer.playChannel(ShortArray(160) { 2000 }, 16000, AudioSource.RECORD, UnifiedAudioMixer.CHANNEL_PREVIEW)
        val out = mixer.mix(960)
        assertEquals(2000 / 32768f, out.first(), 0.00001f)
        // Draining resets level back to zero cleanly
        mixer.mix(960)
        assertEquals(0f, mixer.level(AudioSource.NRL), 0.00001f)
    }

    @Test
    fun allFiveChannelsMixSmoothlyWithinFullScale() {
        mixer.play(ShortArray(160) { 12000 }, 8000, AudioSource.NRL)
        mixer.playChannel(ShortArray(160) { 12000 }, 8000, AudioSource.DMR, UnifiedAudioMixer.CHANNEL_DMR_TS1)
        mixer.playChannel(ShortArray(160) { 12000 }, 8000, AudioSource.DMR, UnifiedAudioMixer.CHANNEL_DMR_TS2)
        mixer.play(ShortArray(160) { 12000 }, 8000, AudioSource.FMO)
        mixer.playChannel(ShortArray(320) { 12000 }, 16000, AudioSource.RECORD, UnifiedAudioMixer.CHANNEL_PREVIEW)
        val out = mixer.mix(960)
        assertTrue(out.all { it in -1f..1f && it > 0.9f })
    }

    @Test
    fun liveAdaptivePrebufferHoldsCushionWithoutShortFrameFlushBypass() {
        val bufferedMixer = UnifiedAudioMixer(
            settings = settings,
            scheduler = scheduler,
            liveInitialPacketCount = 3,
            enableLiveAdaptive = true,
        )
        bufferedMixer.play(ShortArray(160) { 1000 }, 8000, AudioSource.NRL)
        assertEquals(20, bufferedMixer.bufferedMs(AudioSource.NRL))
        assertTrue(bufferedMixer.mix(960).all { it == 0f })

        bufferedMixer.play(ShortArray(160) { 1000 }, 8000, AudioSource.NRL)
        assertEquals(40, bufferedMixer.bufferedMs(AudioSource.NRL))
        assertTrue(bufferedMixer.mix(960).all { it == 0f })

        bufferedMixer.play(ShortArray(160) { 1000 }, 8000, AudioSource.NRL)
        assertEquals(60, bufferedMixer.bufferedMs(AudioSource.NRL))
        val out = bufferedMixer.mix(960)
        assertEquals(1000 / 32768f, out.first(), 0.0001f)
        assertEquals(40, bufferedMixer.bufferedMs(AudioSource.NRL))
    }

    @Test
    fun continuousResamplingInterpolatesSmoothlyAcrossFrameBoundaries() {
        val frame1 = ShortArray(160) { (it * 100).toShort() }
        val frame2 = ShortArray(160) { ((160 + it) * 100).toShort() }
        mixer.play(frame1, 8000, AudioSource.NRL)
        val out1 = mixer.mix(960)
        mixer.play(frame2, 8000, AudioSource.NRL)
        val out2 = mixer.mix(960)
        // Last sample of frame1 is 15900/32768; first sample of frame2 interpolates 1/6 toward 16000/32768
        assertTrue(out2.first() > out1.last())
        assertTrue(out2.first() < 16000f / 32768f)
    }
}
