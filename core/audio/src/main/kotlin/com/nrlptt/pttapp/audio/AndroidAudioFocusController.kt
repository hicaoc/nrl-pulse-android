package com.nrlptt.pttapp.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

class AndroidAudioFocusController(
    context: Context,
    private val controller: AudioFocusController,
    private val onInterrupted: () -> Unit,
    private val onRestored: () -> Unit,
    private val onDuckChanged: (Boolean) -> Unit = {},
) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
        )
        .setOnAudioFocusChangeListener { change ->
            val mapped = when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> AudioFocusChange.GAIN
                AudioManager.AUDIOFOCUS_LOSS -> AudioFocusChange.LOSS
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> AudioFocusChange.LOSS_TRANSIENT
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> AudioFocusChange.LOSS_TRANSIENT_CAN_DUCK
                else -> return@setOnAudioFocusChangeListener
            }
            val wasDucked = controller.ducked
            val shouldStop = controller.onFocusChange(mapped)
            if (controller.ducked != wasDucked) onDuckChanged(controller.ducked)
            if (shouldStop && mapped != AudioFocusChange.GAIN) onInterrupted()
            if (mapped == AudioFocusChange.GAIN && controller.shouldRestoreTransmission) onRestored()
        }
        .build()

    fun request(): Boolean = manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    fun abandon() { manager.abandonAudioFocusRequest(request) }
}
