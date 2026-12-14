package com.nrlptt.pttapp.audio

enum class AudioFocusChange { GAIN, LOSS, LOSS_TRANSIENT, LOSS_TRANSIENT_CAN_DUCK }

class AudioFocusController {
    var suspended = false
        private set
    var ducked = false
        private set
    var shouldRestoreTransmission = false
        private set
    private var transmitting = false

    fun markTransmitting(active: Boolean) {
        transmitting = active
        if (!active) shouldRestoreTransmission = false
    }

    fun onFocusChange(change: AudioFocusChange): Boolean {
        when (change) {
            AudioFocusChange.GAIN -> {
                val wasSuspended = suspended
                suspended = false
                ducked = false
                shouldRestoreTransmission = wasSuspended && shouldRestoreTransmission
                return true
            }
            AudioFocusChange.LOSS -> {
                suspended = true
                ducked = false
                shouldRestoreTransmission = false
                return true
            }
            AudioFocusChange.LOSS_TRANSIENT -> {
                suspended = true
                ducked = false
                shouldRestoreTransmission = transmitting
                return true
            }
            AudioFocusChange.LOSS_TRANSIENT_CAN_DUCK -> {
                ducked = true
                return false
            }
        }
    }
}
