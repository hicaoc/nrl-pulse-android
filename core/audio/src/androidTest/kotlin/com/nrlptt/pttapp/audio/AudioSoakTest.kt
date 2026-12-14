package com.nrlptt.pttapp.audio

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioSoakTest {
    @get:Rule val permission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)

    @Test fun mixedTransmissionReceptionAndRecordPlaybackSoak() {
        val minutes = InstrumentationRegistry.getArguments().getString("audioSoakMinutes")?.toLongOrNull() ?: 0
        assumeTrue("Set audioSoakMinutes to run the soak", minutes > 0)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        AndroidAudioEngine(context).use { engine ->
            engine.setCaptureSampleRate(8000)
            var frames = 0L
            engine.startTransmission { if (it.size == 320) frames++ }
            val records = RecordPlayer(engine)
            val deadline = System.currentTimeMillis() + minutes * 60_000
            var iteration = 0L
            while (System.currentTimeMillis() < deadline) {
                engine.play(ShortArray(160) { ((it + iteration.toInt()) % 1000).toShort() }, 8000, AudioSource.NRL)
                if (iteration % 50 == 0L) records.play(ShortArray(1600) { 500 }, 16000)
                Thread.sleep(20)
                if (iteration % 50 == 0L) {
                    assertTrue("Playback stopped during soak", engine.isRunning)
                    assertTrue("Capture stopped during soak", engine.isTransmitting)
                }
                iteration++
            }
            records.stop()
            engine.stopTransmission()
            assertTrue(frames > minutes * 60 * 40)
        }
    }
}
