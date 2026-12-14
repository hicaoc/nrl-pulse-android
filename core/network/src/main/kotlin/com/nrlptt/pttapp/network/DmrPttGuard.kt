package com.nrlptt.pttapp.network

object DmrPttGuard {
    fun canStart(
        engineRunning: Boolean,
        playbackOnly: Boolean,
        connectionState: HomebrewConnectionState,
        isTransmitting: Boolean,
    ): Boolean = engineRunning && !playbackOnly && connectionState == HomebrewConnectionState.CONNECTED && !isTransmitting
}
