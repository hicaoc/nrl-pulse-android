package com.nrlptt.pttapp.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelSwitchPolicyTest {
    @Test fun nrlSwitchesRoomsInByIdOrderWithWrapAround() {
        val g1 = PttGroup(id = 10, name = "十号房间")
        val g2 = PttGroup(id = 2, name = "二号房间")
        val g3 = PttGroup(id = 5, name = "五号房间")
        val state = AppUiState(
            selectedNetwork = NetworkMode.NRL,
            connectionStatus = ConnectionStatus.CONNECTED,
            groups = listOf(g1, g2, g3),
            currentGroup = g3,
            groupSortMode = GroupSortMode.BY_ID,
        )

        // Sorted BY_ID: g2 (2), g3 (5), g1 (10)
        assertEquals(ChannelSwitchTarget.NrlGroupTarget(g1), ChannelSwitchPolicy.nextTarget(state, +1))
        assertEquals(ChannelSwitchTarget.NrlGroupTarget(g2), ChannelSwitchPolicy.nextTarget(state, -1))

        // Wrap forward from last (g1 -> g2) and backward from first (g2 -> g1)
        assertEquals(
            ChannelSwitchTarget.NrlGroupTarget(g2),
            ChannelSwitchPolicy.nextTarget(state.copy(currentGroup = g1), +1),
        )
        assertEquals(
            ChannelSwitchTarget.NrlGroupTarget(g1),
            ChannelSwitchPolicy.nextTarget(state.copy(currentGroup = g2), -1),
        )
    }

    @Test fun nrlRespectsRecentActiveSortOrder() {
        val g1 = PttGroup(id = 1, name = "房间1")
        val g2 = PttGroup(id = 2, name = "房间2")
        val g3 = PttGroup(id = 3, name = "房间3")
        val state = AppUiState(
            selectedNetwork = NetworkMode.NRL,
            connectionStatus = ConnectionStatus.CONNECTED,
            groups = listOf(g1, g2, g3),
            activeRoomIds = listOf(3, 1),
            currentGroup = g3,
            groupSortMode = GroupSortMode.RECENT_ACTIVE,
        )

        // Sorted RECENT_ACTIVE: g3, g1, g2
        assertEquals(ChannelSwitchTarget.NrlGroupTarget(g1), ChannelSwitchPolicy.nextTarget(state, +1))
        assertEquals(ChannelSwitchTarget.NrlGroupTarget(g2), ChannelSwitchPolicy.nextTarget(state, -1))
    }

    @Test fun nrlIgnoresWhenDisconnectedTransmittingOrSingleRoom() {
        val g1 = PttGroup(id = 1, name = "大厅")
        val g2 = PttGroup(id = 2, name = "房间2")
        val connected = AppUiState(
            selectedNetwork = NetworkMode.NRL,
            connectionStatus = ConnectionStatus.CONNECTED,
            groups = listOf(g1, g2),
            currentGroup = g1,
        )

        assertNull(ChannelSwitchPolicy.nextTarget(connected.copy(connectionStatus = ConnectionStatus.DISCONNECTED), +1))
        assertNull(ChannelSwitchPolicy.nextTarget(connected.copy(connectionStatus = ConnectionStatus.CONNECTING), +1))
        assertNull(ChannelSwitchPolicy.nextTarget(connected.copy(isTransmitting = true), +1))
        assertNull(ChannelSwitchPolicy.nextTarget(connected.copy(groups = listOf(g1)), +1))
        assertNull(ChannelSwitchPolicy.nextTarget(connected, 0))
    }

    @Test fun dmrCyclesTalkgroupsOnActiveSlotWithWrapAround() {
        val favorites = listOf(
            DmrTalkgroup(46001, "全国"),
            DmrTalkgroup(4601, "中文"),
            DmrTalkgroup(46025, "上海"),
        )
        val ts2State = AppUiState(
            selectedNetwork = NetworkMode.DMR,
            connectionStatus = ConnectionStatus.CONNECTED,
            dmr = DmrConfiguration(
                slot = 2,
                slot1Talkgroup = 4601,
                slot2Talkgroup = 46001,
                favoriteTalkgroups = favorites,
            ),
        )

        assertEquals(
            ChannelSwitchTarget.DmrTalkgroupTarget(2, DmrTalkgroup(4601, "中文")),
            ChannelSwitchPolicy.nextTarget(ts2State, +1),
        )
        assertEquals(
            ChannelSwitchTarget.DmrTalkgroupTarget(2, DmrTalkgroup(46025, "上海")),
            ChannelSwitchPolicy.nextTarget(ts2State, -1),
        )

        val ts1State = ts2State.copy(dmr = ts2State.dmr.withSlot(1))
        assertEquals(
            ChannelSwitchTarget.DmrTalkgroupTarget(1, DmrTalkgroup(46025, "上海")),
            ChannelSwitchPolicy.nextTarget(ts1State, +1),
        )
        assertEquals(
            ChannelSwitchTarget.DmrTalkgroupTarget(1, DmrTalkgroup(46001, "全国")),
            ChannelSwitchPolicy.nextTarget(ts1State, -1),
        )
    }

    @Test fun dmrIgnoresWhenDisconnectedTransmittingOrOnlyOneTalkgroup() {
        val state = AppUiState(
            selectedNetwork = NetworkMode.DMR,
            connectionStatus = ConnectionStatus.CONNECTED,
            dmr = DmrConfiguration(
                slot = 2,
                slot2Talkgroup = 46001,
                favoriteTalkgroups = listOf(DmrTalkgroup(46001)),
            ),
        )
        assertNull(ChannelSwitchPolicy.nextTarget(state, +1))
        assertNull(
            ChannelSwitchPolicy.nextTarget(
                state.copy(
                    connectionStatus = ConnectionStatus.DISCONNECTED,
                    dmr = state.dmr.copy(favoriteTalkgroups = listOf(DmrTalkgroup(46001), DmrTalkgroup(4601))),
                ),
                +1,
            ),
        )
        assertNull(
            ChannelSwitchPolicy.nextTarget(
                state.copy(
                    isTransmitting = true,
                    dmr = state.dmr.copy(favoriteTalkgroups = listOf(DmrTalkgroup(46001), DmrTalkgroup(4601))),
                ),
                +1,
            ),
        )
    }

    @Test fun fmoOnlySwitchesAmongVerifiedConnectableServers() {
        val favOnline = FmoServer(id = "s-fav", name = "A收藏", uid = 101, fingerprint = "fp1", online = 5, favorite = true)
        val highOnline = FmoServer(id = "s-high", name = "B高在线", uid = 102, fingerprint = "fp2", online = 30, favorite = false)
        val lowOnline = FmoServer(id = "s-low", name = "C低在线", uid = 103, fingerprint = "fp3", online = 10, favorite = false)
        val untrusted = FmoServer(id = "s-untrusted", name = "D未信任", uid = 104, fingerprint = "fp4", online = 99, favorite = true)
        val unavailable = FmoServer(id = "s-down", name = "E离线", uid = 105, fingerprint = "fp5", online = 50)
        val unknown = FmoServer(id = "s-unknown", name = "F未知", uid = 106, fingerprint = "fp6", online = 80)
        val missingCert = FmoServer(id = "s-nocert", name = "G无指纹", uid = 107, fingerprint = "", online = 80)

        val probes = mapOf(
            "s-fav" to FmoServerProbeStatus("connectable"),
            "s-high" to FmoServerProbeStatus("connectable"),
            "s-low" to FmoServerProbeStatus("connectable"),
            "s-untrusted" to FmoServerProbeStatus("untrusted"),
            "s-down" to FmoServerProbeStatus("unavailable"),
            "s-unknown" to FmoServerProbeStatus("unknown"),
            "s-nocert" to FmoServerProbeStatus("connectable"),
        )

        val state = AppUiState(
            selectedNetwork = NetworkMode.FMO,
            connectionStatus = ConnectionStatus.CONNECTED,
            fmoServer = favOnline,
            fmoServers = listOf(lowOnline, untrusted, missingCert, highOnline, unavailable, unknown, favOnline),
            fmoServerProbeStates = probes,
        )

        // Verified connectable order: favOnline -> highOnline -> lowOnline
        assertEquals(listOf(favOnline, highOnline, lowOnline), ChannelSwitchPolicy.fmoConnectableCandidates(state))
        assertEquals(ChannelSwitchTarget.FmoServerTarget(highOnline), ChannelSwitchPolicy.nextTarget(state, +1))
        assertEquals(ChannelSwitchTarget.FmoServerTarget(lowOnline), ChannelSwitchPolicy.nextTarget(state, -1))

        // Wrap around from last back to first
        assertEquals(
            ChannelSwitchTarget.FmoServerTarget(favOnline),
            ChannelSwitchPolicy.nextTarget(state.copy(fmoServer = lowOnline), +1),
        )

        // Rapid switching remains allowed while FMO MQTT handshake is CONNECTING
        assertEquals(
            ChannelSwitchTarget.FmoServerTarget(lowOnline),
            ChannelSwitchPolicy.nextTarget(
                state.copy(connectionStatus = ConnectionStatus.CONNECTING, fmoServer = highOnline),
                +1,
            ),
        )

        // Disconnected or transmitting or fewer than 2 connectable servers -> no-op
        assertNull(ChannelSwitchPolicy.nextTarget(state.copy(connectionStatus = ConnectionStatus.DISCONNECTED), +1))
        assertNull(ChannelSwitchPolicy.nextTarget(state.copy(isTransmitting = true), +1))
        assertNull(
            ChannelSwitchPolicy.nextTarget(
                state.copy(fmoServerProbeStates = mapOf("s-fav" to FmoServerProbeStatus("connectable"))),
                +1,
            ),
        )
    }
}
