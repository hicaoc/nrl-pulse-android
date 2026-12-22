package com.nrlptt.pttapp

import com.nrlptt.pttapp.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyBehaviorTest {
    private val initial = AppUiState()

    @Test
    fun generalControlsRetainTheirCurrentBehavior() {
        var state = AppStateReducer.reduce(initial, AppAction.SelectTab(AppTab.SETTINGS))
        assertEquals(AppTab.SETTINGS, state.selectedTab)
        state = AppStateReducer.reduce(state, AppAction.DraftChanged("CQ"))
        assertEquals("CQ", state.draftMessage)
        state = AppStateReducer.reduce(state, AppAction.PttDown)
        assertTrue(state.isTransmitting)
        state = AppStateReducer.reduce(state, AppAction.PttUp)
        assertFalse(state.isTransmitting)
        state = AppStateReducer.reduce(state, AppAction.ToggleVoiceStyle)
        assertEquals(VoiceStyle.CLASSIC, state.voiceStyle)
        state = AppStateReducer.reduce(state, AppAction.SetSpeechRecognition(true))
        assertTrue(state.speechRecognition)
    }

    @Test
    fun volumesAreClampedAndCodecChanges() {
        var state = AppStateReducer.reduce(initial, AppAction.SetSpeakerVolume(4f))
        assertEquals(1f, state.speakerVolume)
        state = AppStateReducer.reduce(state, AppAction.SetMicrophoneVolume(-1f))
        assertEquals(0f, state.microphoneVolume)
        state = AppStateReducer.reduce(state, AppAction.SetMicrophoneVolume(1.5f))
        assertEquals(1.5f, state.microphoneVolume)
        state = AppStateReducer.reduce(state, AppAction.SetMicrophoneVolume(5f))
        assertEquals(2f, state.microphoneVolume)
        state = AppStateReducer.reduce(state, AppAction.SetCodec(AudioCodec.G711))
        assertEquals(AudioCodec.G711, state.txCodec)
    }

    @Test
    fun serversAreSortedAndSelectionClearsRoom() {
        val zeta = ServerProfile(id = "z", name = "Zeta")
        val alpha = ServerProfile(id = "a", name = "Alpha")
        var state = initial.copy(currentGroup = PttGroup(1, "Room"))
        state = AppStateReducer.reduce(state, AppAction.AddServer(zeta))
        state = AppStateReducer.reduce(state, AppAction.AddServer(alpha))
        assertEquals(listOf(alpha, zeta), state.servers)
        state = AppStateReducer.reduce(state, AppAction.SelectServer(zeta))
        assertEquals(zeta, state.selectedServer)
        assertNull(state.currentGroup)
    }

    @Test
    fun guestLoginLogoutAndConnectionStatesArePreserved() {
        var state = AppStateReducer.reduce(initial, AppAction.GuestLogin("bg4ham", 300))
        assertEquals("BG4HAM", state.callsign)
        assertEquals(255, state.ssid)
        assertTrue(state.isGuestMode)
        state = AppStateReducer.reduce(state, AppAction.Connect)
        assertEquals(ConnectionStatus.CONNECTING, state.connectionStatus)
        state = AppStateReducer.reduce(state, AppAction.Disconnect)
        assertEquals(ConnectionStatus.DISCONNECTED, state.connectionStatus)
        state = AppStateReducer.reduce(state.copy(isLoggedIn = true), AppAction.Logout)
        assertFalse(state.isLoggedIn)
        assertFalse(state.isGuestMode)
        assertTrue(state.groups.isEmpty())
    }

    @Test
    fun joiningGroupClearsSpeakerAndCreateOnlyDelegates() {
        val group = PttGroup(10, "CQ")
        var state = AppStateReducer.reduce(initial.copy(activeSpeaker = "A-1"), AppAction.JoinGroup(group))
        assertEquals(group, state.currentGroup)
        assertNull(state.activeSpeaker)
        assertEquals(state, AppStateReducer.reduce(state, AppAction.CreateGroup("New", 0, "note")))
    }

    @Test
    fun dmrControlsMatchLegacyReducer() {
        val config = DmrConfiguration(dmrId = 123, callsign = "N0CALL")
        var state = AppStateReducer.reduce(initial, AppAction.SetDmrConfiguration(config))
        assertEquals(config, state.dmr)
        state = AppStateReducer.reduce(state, AppAction.SetDmrSlot(1))
        assertEquals(1, state.dmr.slot)
        state = AppStateReducer.reduce(state, AppAction.SetDmrTalkgroup(1, 4602, "Test"))
        assertEquals(4602, state.dmr.slot1Talkgroup)
        state = AppStateReducer.reduce(state, AppAction.ToggleDmrDualSlot)
        assertFalse(state.dmr.dualSlotMonitor)
    }

    @Test
    fun fmoIdentityAndServerMatchLegacyReducer() {
        val server = FmoServer(id = "two", name = "Two")
        var state = AppStateReducer.reduce(initial, AppAction.SetFmoIdentity("bg4ham", 99))
        assertEquals("BG4HAM", state.fmoCallsign)
        assertEquals(15, state.fmoSsid)
        state = AppStateReducer.reduce(state, AppAction.SelectFmoServer(server))
        assertEquals(server, state.fmoServer)
    }

    @Test
    fun tailToneControlsAndDeletionFallbackArePreserved() {
        val clip = TailToneClip.cw("Test", "CQ")
        var state = AppStateReducer.reduce(initial, AppAction.AddTailTone(clip))
        assertTrue(state.tailTones.contains(clip))
        state = AppStateReducer.reduce(state, AppAction.SetTailToneEnabled(NetworkMode.NRL, true))
        state = AppStateReducer.reduce(state, AppAction.SelectTailTone(NetworkMode.NRL, clip.id))
        assertEquals(clip.id, state.tailToneSelections.getValue(NetworkMode.NRL).selectedClipId)
        state = AppStateReducer.reduce(state, AppAction.DeleteTailTone(clip.id))
        assertFalse(state.tailTones.contains(clip))
        assertEquals(state.tailTones.first().id, state.tailToneSelections.getValue(NetworkMode.NRL).selectedClipId)
    }

    @Test
    fun blockingHistoryLocationAndErrorsMatchLegacyReducer() {
        val record = CallRecord(callsign = "A", startedAt = 1, network = NetworkMode.NRL)
        val peer = LocationPeer("p", "A-1", 1.0, 2.0)
        var state = initial.copy(records = listOf(record), peers = listOf(peer), errorMessage = "error")
        state = AppStateReducer.reduce(state, AppAction.BlockUser("bg4ham"))
        assertTrue(state.blockedCallsigns.contains("BG4HAM"))
        state = AppStateReducer.reduce(state, AppAction.UnblockUser("BG4HAM"))
        assertFalse(state.blockedCallsigns.contains("BG4HAM"))
        state = AppStateReducer.reduce(state, AppAction.ToggleFavorite("p"))
        assertTrue(state.peers.single().favorite)
        state = AppStateReducer.reduce(state, AppAction.SetLocationSharing(true))
        assertTrue(state.locationSharing)
        state = AppStateReducer.reduce(state, AppAction.DismissError)
        assertNull(state.errorMessage)
        state = AppStateReducer.reduce(state, AppAction.DeleteRecord(record.id))
        assertTrue(state.records.isEmpty())
    }

    @Test
    fun clearHistoryFiltersBySelectedNetwork() {
        val nrl = CallRecord(id = "n", callsign = "A", startedAt = 1, network = NetworkMode.NRL)
        val dmr = CallRecord(id = "d", callsign = "B", startedAt = 2, network = NetworkMode.DMR)
        var state = initial.copy(records = listOf(nrl, dmr))
        state = AppStateReducer.reduce(state, AppAction.ClearHistory(NetworkMode.NRL))
        assertEquals(listOf(dmr), state.records)
        state = AppStateReducer.reduce(state, AppAction.ClearHistory())
        assertTrue(state.records.isEmpty())
    }

    @Test
    fun sideEffectOnlyActionsDoNotMutateState() {
        val clip = initial.tailTones.first()
        val record = CallRecord(callsign = "A", startedAt = 1)
        val actions = listOf(
            AppAction.ImportTailTone("content://audio"),
            AppAction.SaveRecordedTailTone(shortArrayOf(1), "tone"), AppAction.PlayTailTone(clip),
        )
        actions.forEach { assertEquals(initial, AppStateReducer.reduce(initial, it)) }
        assertTrue(AppStateReducer.reduce(initial, AppAction.RefreshGroups).isLoadingGroups)
        assertTrue(AppStateReducer.reduce(initial, AppAction.RefreshServers).isLoadingServers)
        val playing = AppStateReducer.reduce(initial, AppAction.PlayRecord(record))
        assertEquals(record.id, playing.playingRecordId)
        assertNull(AppStateReducer.reduce(playing, AppAction.StopRecordPlayback).playingRecordId)
    }
}
