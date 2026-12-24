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
    private val useMediaFocus: () -> Boolean = { false },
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
    private val voiceRequest: AudioFocusRequest? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        AudioFocusRequestCompat.buildVoice(listener)
    } else null
    private val mediaRequest: AudioFocusRequest? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        AudioFocusRequestCompat.buildMedia(listener)
    } else null
    @Volatile
    private var activeRequest: AudioFocusRequest? = null

    fun request(): Boolean {
        val asMedia = useMediaFocus()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = if (asMedia) mediaRequest else voiceRequest
            if (req == null) return false
            val previous = activeRequest
            if (previous != null && previous !== req) {
                runCatching { manager.abandonAudioFocusRequest(previous) }
            }
            activeRequest = req
            manager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            val stream = if (asMedia) AudioManager.STREAM_MUSIC else AudioManager.STREAM_VOICE_CALL
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(listener, stream, AudioManager.AUDIOFOCUS_GAIN) ==
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    fun abandon() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            (activeRequest ?: voiceRequest)?.let { runCatching { manager.abandonAudioFocusRequest(it) } }
            activeRequest = null
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(listener)
        }
    }
}

@TargetApi(Build.VERSION_CODES.O)
private object AudioFocusRequestCompat {
    fun buildVoice(listener: AudioManager.OnAudioFocusChangeListener): AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setOnAudioFocusChangeListener(listener)
            .build()

    fun buildMedia(listener: AudioManager.OnAudioFocusChangeListener): AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
            )
            .setOnAudioFocusChangeListener(listener)
            .build()
}
