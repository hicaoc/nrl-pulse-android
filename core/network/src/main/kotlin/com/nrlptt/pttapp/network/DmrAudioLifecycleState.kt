package com.nrlptt.pttapp.network

enum class DmrForegroundAction { NONE, RESTART_PLAYBACK }

class DmrAudioLifecycleState {
    var isActive = false
        private set
    var isTransmitting = false
        private set

    fun activate() { isActive = true }
    fun deactivate() {
        isActive = false
        isTransmitting = false
    }
    fun startPtt() { if (isActive) isTransmitting = true }
    fun stopPtt() { isTransmitting = false }
    fun enterInactive() { isTransmitting = false }
    fun enterBackground() { isTransmitting = false }
    fun foregroundAction(engineRunning: Boolean): DmrForegroundAction {
        isTransmitting = false
        return if (isActive && !engineRunning) DmrForegroundAction.RESTART_PLAYBACK else DmrForegroundAction.NONE
    }
}
