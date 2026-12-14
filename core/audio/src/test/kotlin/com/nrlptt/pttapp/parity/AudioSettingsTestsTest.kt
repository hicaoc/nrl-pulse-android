package com.nrlptt.pttapp.parity

import com.nrlptt.pttapp.audio.AudioIdleReleaseController
import com.nrlptt.pttapp.audio.AudioPlaybackSettings
import com.nrlptt.pttapp.audio.AudioSessionState
import com.nrlptt.pttapp.audio.AudioSettingsStorage
import com.nrlptt.pttapp.audio.AudioTaskHandle
import com.nrlptt.pttapp.audio.AudioTaskScheduler
import com.nrlptt.pttapp.audio.BluetoothAudioMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class SettingsStorage : AudioSettingsStorage {
    val strings = mutableMapOf<String, String>()
    val booleans = mutableMapOf<String, Boolean>()
    override fun getString(key: String) = strings[key]
    override fun putString(key: String, value: String) { strings[key] = value }
    override fun getBoolean(key: String, defaultValue: Boolean) = booleans[key] ?: defaultValue
    override fun putBoolean(key: String, value: Boolean) { booleans[key] = value }
}

private class IdleScheduler : AudioTaskScheduler {
    var pending: (() -> Unit)? = null
    override fun schedule(delayMs: Long, task: () -> Unit): AudioTaskHandle {
        pending = task
        return AudioTaskHandle { if (pending === task) pending = null }
    }
}

class AudioSettingsTestsTest {
    @Test fun bluetoothModeDefaultsToA2dpAndPersists() {
        val storage = SettingsStorage()
        val settings = AudioPlaybackSettings(storage)
        assertEquals(BluetoothAudioMode.A2DP, settings.bluetoothMode())
        storage.putString("bluetooth_audio_mode", "automatic")
        assertEquals(BluetoothAudioMode.A2DP, settings.bluetoothMode())
        settings.setBluetoothMode(BluetoothAudioMode.HFP)
        assertEquals(BluetoothAudioMode.HFP, AudioPlaybackSettings(storage).bluetoothMode())
    }

    @Test fun conferenceRequiresHfpEvenInA2dpMode() {
        assertTrue(AudioPlaybackSettings.allowsHfp(BluetoothAudioMode.A2DP, true))
        assertFalse(AudioPlaybackSettings.allowsHfp(BluetoothAudioMode.A2DP, false))
        assertTrue(AudioPlaybackSettings.allowsA2dp(BluetoothAudioMode.A2DP, true))
    }

    @Test fun backgroundKeepAliveDefaultsEnabledAndPersists() {
        val storage = SettingsStorage()
        val settings = AudioPlaybackSettings(storage)
        assertTrue(settings.isKeepAliveEnabled())
        settings.setKeepAliveEnabled(false)
        assertFalse(AudioPlaybackSettings(storage).isKeepAliveEnabled())
    }

    @Test fun liveActivitySpeakerDefaultsEnabledAndPersists() {
        val storage = SettingsStorage()
        val settings = AudioPlaybackSettings(storage)
        assertTrue(settings.isLiveActivitySpeakerEnabled())
        settings.setLiveActivitySpeakerEnabled(false)
        assertFalse(AudioPlaybackSettings(storage).isLiveActivitySpeakerEnabled())
    }

    @Test fun idleReleaseIsCancellableAndHonorsKeepAlive() {
        val scheduler = IdleScheduler()
        val state = AudioSessionState().apply { start() }
        val settings = AudioPlaybackSettings(SettingsStorage().also {
            it.putBoolean(AudioPlaybackSettings.KEEP_ALIVE_KEY, false)
        })
        val controller = AudioIdleReleaseController(state, scheduler, settings::isKeepAliveEnabled)
        controller.schedule(200)
        assertTrue(state.isRunning)
        controller.cancel()
        assertTrue(state.isRunning)
        controller.schedule(200)
        scheduler.pending?.invoke()
        assertFalse(state.isRunning)
        settings.setKeepAliveEnabled(true)
        state.start()
        controller.schedule(50)
        assertTrue(state.isRunning)
        assertEquals(AudioSessionState.DEFAULT_IDLE_RELEASE_DELAY_MS, 10_000L)
    }
}
