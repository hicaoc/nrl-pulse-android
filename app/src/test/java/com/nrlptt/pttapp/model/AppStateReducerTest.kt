package com.nrlptt.pttapp.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AppStateReducerTest {
    @Test
    fun switchingNetworkStopsTransmissionAndRetainsSelectedTab() {
        val initial = AppUiState(selectedNetwork = NetworkMode.NRL, selectedTab = AppTab.CONNECTIONS, isTransmitting = true)
        val result = AppStateReducer.selectNetwork(initial, NetworkMode.DMR)
        assertEquals(NetworkMode.DMR, result.selectedNetwork)
        assertEquals(AppTab.CONNECTIONS, result.selectedTab)
        assertEquals(false, result.isTransmitting)
    }

    @Test
    fun sendingBlankMessageDoesNotChangeHistory() {
        val initial = AppUiState()
        val result = AppStateReducer.sendText(initial, "  \n")
        assertEquals(initial, result)
    }

    @Test
    fun sendingMessageAddsOwnMessageAndClearsDraft() {
        val result = AppStateReducer.sendText(AppUiState(draftMessage = "CQ"), "CQ")
        assertEquals("", result.draftMessage)
        assertEquals("CQ", result.messages.single().text)
        assertEquals(true, result.messages.single().isSelf)
    }

    @Test
    fun switchingNetworkOrDisconnectingClearsStaleStatusMessage() {
        val connecting = AppStateReducer.reduce(AppUiState(selectedNetwork = NetworkMode.NRL), AppAction.Connect)
        assertEquals("连接中", connecting.statusMessage)

        val switched = AppStateReducer.selectNetwork(connecting, NetworkMode.DMR)
        assertEquals("", switched.statusMessage)
        assertEquals(ConnectionStatus.DISCONNECTED, switched.connectionStatus)

        val disconnected = AppStateReducer.reduce(connecting, AppAction.Disconnect)
        assertEquals("", disconnected.statusMessage)
        assertEquals(ConnectionStatus.DISCONNECTED, disconnected.connectionStatus)
    }
}
