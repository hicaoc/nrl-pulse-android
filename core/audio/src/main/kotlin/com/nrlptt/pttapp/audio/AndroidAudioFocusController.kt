package com.nrlptt.pttapp.audio

import android.annotation.TargetApi
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

class AndroidAudioFocusController(
    context: Context,
    private val controller: AudioFocusController,
    private val onInterrupted: () -> Unit,
    private val onRestored: () -> Unit,
    private val onDuckChanged: (Boolean) -> Unit = {},
) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        val mapped = when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> AudioFocusChange.GAIN
            AudioManager.AUDIOFOCUS_LOSS -> AudioFocusChange.LOSS
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> AudioFocusChange.LOSS_TRANSIENT
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> AudioFocusChange.LOSS_TRANSIENT_CAN_DUCK
            else -> return@OnAudioFocusChangeListener
        }
        val wasDucked = controller.ducked
        val shouldStop = controller.onFocusChange(mapped)
        if (controller.ducked != wasDucked) onDuckChanged(controller.ducked)
        if (shouldStop && mapped != AudioFocusChange.GAIN) onInterrupted()
        if (mapped == AudioFocusChange.GAIN && controller.shouldRestoreTransmission) onRestored()
    }
    private val request: AudioFocusRequest? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        AudioFocusRequestCompat.build(listener)
    } else null

    fun request(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && request != null) {
        manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    } else {
        @Suppress("DEPRECATION")
        manager.requestAudioFocus(listener, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN) ==
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    fun abandon() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && request != null) {
            manager.abandonAudioFocusRequest(request)
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(listener)
        }
    }
}

@TargetApi(Build.VERSION_CODES.O)
private object AudioFocusRequestCompat {
    fun build(listener: AudioManager.OnAudioFocusChangeListener): AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setOnAudioFocusChangeListener(listener)
            .build()
}
