package com.nrlptt.pttapp.network

import com.nrlptt.pttapp.model.ConnectionStatus

fun HomebrewConnectionState.toConnectionStatus(): ConnectionStatus = when (this) {
    HomebrewConnectionState.CONNECTED -> ConnectionStatus.CONNECTED
    HomebrewConnectionState.DISCONNECTED -> ConnectionStatus.DISCONNECTED
    HomebrewConnectionState.ERROR -> ConnectionStatus.ERROR
    else -> ConnectionStatus.CONNECTING
}
