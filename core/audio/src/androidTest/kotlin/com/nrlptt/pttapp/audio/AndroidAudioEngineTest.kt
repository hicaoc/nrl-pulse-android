package com.nrlptt.pttapp.audio

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AndroidAudioEngineTest {
    @get:Rule val permission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var engine: AndroidAudioEngine? = null

    @After fun release() {
        engine?.close()
        engine = null
    }

    @Test fun realCaptureProducesTwentyMillisecondFramesAndReleases() {
        val audio = AndroidAudioEngine(context).also { engine = it }
        audio.setCaptureSampleRate(8000)
        val received = CountDownLatch(3)
        audio.startTransmission { pcm ->
            if (pcm.size == 320) received.countDown()
        }
        assertTrue(received.await(4, TimeUnit.SECONDS))
        audio.stopTransmission()
        assertFalse(audio.isTransmitting)
    }

    @Test fun realMixerPlaybackFinishesAndRestoresStoppedEngine() {
        val audio = AndroidAudioEngine(context).also { engine = it }
        val records = RecordPlayer(audio)
        val finished = CountDownLatch(1)
        records.play(ShortArray(1600) { 1000 }, 16000) { finished.countDown() }
        assertTrue(records.isPlaying)
        assertTrue(finished.await(2, TimeUnit.SECONDS))
        assertFalse(records.isPlaying)
        assertFalse(audio.isRunning)
    }

    @Test fun routeSelectionAndSystemVolumeRemainUsable() {
        val settings = AudioPlaybackSettings(SharedPreferencesAudioMixerSettings(context))
        val routes = AudioRouteController(context, settings)
        assertTrue(routes.availableRoutes().any { it.type == AudioOutputRoute.SPEAKER })
        assertTrue(routes.select(AudioOutputRoute.SPEAKER))
        val volume = SystemVolumeController(context)
        val previous = volume.volume
        volume.volume = previous
        assertTrue(volume.maxVolume > 0)
        routes.select(AudioOutputRoute.AUTOMATIC)
    }
}
