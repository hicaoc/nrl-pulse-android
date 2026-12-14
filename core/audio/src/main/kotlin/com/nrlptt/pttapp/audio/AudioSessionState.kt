package com.nrlptt.pttapp.audio

enum class AudioSessionMode { PLAYBACK_ONLY, FULL_DUPLEX }
enum class AudioOutputRoute {
    AUTOMATIC,
    RECEIVER,
    SPEAKER,
    WIRED_HEADSET,
    BLUETOOTH_HFP,
    BLUETOOTH_A2DP,
    BLUETOOTH_BLE_AUDIO,
    BLUETOOTH_HEARING_AID,
}

class AudioSessionState {
    var isRunning = false
        private set
    var isActive = false
        private set
    var externalSessionManaged = false
        private set
    var shouldDeferAutomaticRestart = false
        private set
    var isConferenceMode = false
        private set
    var mode = AudioSessionMode.FULL_DUPLEX
        private set
    val isPlaybackOnly: Boolean get() = mode == AudioSessionMode.PLAYBACK_ONLY

    @Synchronized
    fun start(playbackOnly: Boolean = false) {
        mode = if (playbackOnly) AudioSessionMode.PLAYBACK_ONLY else AudioSessionMode.FULL_DUPLEX
        isRunning = true
        isActive = true
    }

    @Synchronized
    fun restart(playbackOnly: Boolean = isPlaybackOnly) {
        stop()
        start(playbackOnly)
    }

    @Synchronized
    fun stop() {
        isRunning = false
        isActive = false
    }

    @Synchronized
    fun expectExternalActivation() { shouldDeferAutomaticRestart = !externalSessionManaged }

    @Synchronized
    fun useExternalSession() {
        externalSessionManaged = true
        shouldDeferAutomaticRestart = false
    }

    @Synchronized
    fun useSelfManagedSession() {
        externalSessionManaged = false
        shouldDeferAutomaticRestart = false
    }

    fun expectExternalDeactivation() { shouldDeferAutomaticRestart = true }
    fun recoverSelfManagedSession() { useSelfManagedSession() }

    @Synchronized
    fun setConferenceMode(enabled: Boolean) { isConferenceMode = enabled }
    fun upgradeToFullDuplex() { mode = AudioSessionMode.FULL_DUPLEX }

    companion object {
        const val DEFAULT_IDLE_RELEASE_DELAY_MS = 10_000L
        fun shouldReconfigureOnForeground(isRunning: Boolean, current: AudioSessionMode, expected: AudioSessionMode): Boolean =
            isRunning && current != expected
        fun shouldRestartForRouteChange(portChanged: Boolean, isRunning: Boolean, playbackActive: Boolean): Boolean =
            portChanged || !isRunning || !playbackActive
    }
}

enum class DmrForegroundAudioAction { NONE, RESTART_PLAYBACK }

class DmrAudioLifecycleState {
    var isActive = false
        private set
    var isTransmitting = false
        private set
    fun activate() { isActive = true }
    fun deactivate() { stopPtt(); isActive = false }
    fun startPtt() { if (isActive) isTransmitting = true }
    fun stopPtt() { isTransmitting = false }
    fun enterInactive() = stopPtt()
    fun enterBackground() = stopPtt()
    fun foregroundAction(engineRunning: Boolean): DmrForegroundAudioAction =
        if (isActive && !engineRunning) DmrForegroundAudioAction.RESTART_PLAYBACK else DmrForegroundAudioAction.NONE
}
