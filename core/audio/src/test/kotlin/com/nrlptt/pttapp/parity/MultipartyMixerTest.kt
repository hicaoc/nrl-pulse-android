package com.nrlptt.pttapp.parity

import com.nrlptt.pttapp.audio.AudioSource
import com.nrlptt.pttapp.audio.MultipartyMixer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultipartyMixerTest {
    @Test
    fun combinesOnlyCompleteFramesAndClipsTheResult() {
        val output = mutableListOf<ShortArray>()
        val mixer = MultipartyMixer { samples, rate, source ->
            assertEquals(16000, rate)
            assertEquals(AudioSource.NRL, source)
            output += samples
        }
        mixer.write("first", ShortArray(320) { 30000 })
        mixer.write("second", ShortArray(319) { 30000 })
        assertTrue(output.isEmpty())
        mixer.write("second", shortArrayOf(30000))
        val frame = mixer.mixOnce()
        assertEquals(1, output.size)
        assertEquals(320, frame!!.size)
        assertTrue(frame.all { it == Short.MAX_VALUE })
    }

    @Test
    fun limitsQueueToFiveHundredMillisecondsAndDetachesSpeaker() {
        val mixer = MultipartyMixer { _, _, _ -> }
        mixer.write("speaker", ShortArray(10000) { 10 })
        assertEquals(8000, mixer.queueDepthSnapshot().getValue("speaker"))
        mixer.detach("speaker")
        assertTrue(mixer.queueDepthSnapshot().isEmpty())
        assertEquals(null, mixer.mixOnce())
    }

    @Test
    fun startIsIdempotentAndTeardownStopsTicks() {
        var ticks = 0
        val mixer = MultipartyMixer { _, _, _ -> ticks++ }
        mixer.write("speaker", ShortArray(640) { 1 })
        mixer.start()
        mixer.start()
        mixer.mixOnce()
        mixer.teardown()
        mixer.mixOnce()
        assertEquals(1, ticks)
        assertEquals(0, mixer.activeInputCount)
    }
}
