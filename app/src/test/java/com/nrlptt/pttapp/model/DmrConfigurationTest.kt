package com.nrlptt.pttapp.model

import com.nrlptt.pttapp.network.HomebrewConnectionState
import com.nrlptt.pttapp.network.toConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DmrConfigurationTest {
    @Test fun talkgroupAndSlotChangesDoNotRequireReconnect() {
        val original = DmrConfiguration()
        assertFalse(original.requiresReconnect(original.withTalkgroup(original.slot, original.currentTalkgroup + 1)))
        assertFalse(original.requiresReconnect(original.withSlot(1)))
        assertFalse(original.requiresReconnect(original.copy(dualSlotMonitor = !original.dualSlotMonitor)))
    }

    @Test fun dualSlotTalkgroupsSyncWithActiveSlotAndPersist() {
        var config = DmrConfiguration(slot1Talkgroup = 4601, slot2Talkgroup = 46001)
        config = config.withSlot(1)
        assertEquals(4601, config.currentTalkgroup)
        config = config.withSlot(2)
        assertEquals(46001, config.currentTalkgroup)
        config = config.withTalkgroup(1, 46025)
        assertEquals(46025, config.slot1Talkgroup)
        assertEquals(46001, config.currentTalkgroup)
        val decoded = DmrConfigurationJson.decode(DmrConfigurationJson.encode(config.withSlot(1)))
        assertEquals(1, decoded.slot)
        assertEquals(46025, decoded.slot1Talkgroup)
        assertEquals(46001, decoded.slot2Talkgroup)
        assertEquals(46025, decoded.currentTalkgroup)
        assertEquals(config.dualSlotMonitor, decoded.dualSlotMonitor)
    }

    @Test fun everyConnectionCriticalFieldRequiresReconnect() {
        val original = DmrConfiguration()
        val changes = listOf(
            original.copy(server = "new-dmr.example"), original.copy(port = original.port + 1),
            original.copy(password = "new-password"), original.copy(dmrId = 4600001),
            original.copy(callsign = "BG5ABC"), original.copy(essid = 2), original.copy(colorCode = 2),
            original.copy(networkType = DmrNetworkType.TGIF), original.copy(module = "B"), original.copy(bmOptions = "REF=4501"),
        )
        changes.forEach { assertTrue(original.requiresReconnect(it)) }
    }

    @Test fun directServerAddress() {
        assertEquals("direct.example:62032", DmrConfiguration(server = "direct.example", port = 62032).serverAddress)
    }

    @Test fun systemPttChannelChangesWithServerOrTgButNotCallsign() {
        val original = DmrConfiguration()
        assertNotEquals(original.systemPttChannelUuid, original.withTalkgroup(original.slot, original.currentTalkgroup + 1).systemPttChannelUuid)
        assertNotEquals(original.systemPttChannelUuid, original.copy(server = "other.example").systemPttChannelUuid)
        assertEquals(original.systemPttChannelUuid, original.copy(callsign = "BG5ABC").systemPttChannelUuid)
    }

    @Test fun legacyBridgeConfigurationMigratesEveryDirectSetting() {
        val config = DmrConfigurationJson.decode("""
            {"bridgeServer":"bridge.example","bridgePort":443,"deviceToken":"legacy-token","transportMode":"bridge",
            "callsign":"BD4RFG","dmrID":4600000,"password":"secret","talkgroup":46072,"networkType":"xlx",
            "dmrServer":"direct.example","dmrPort":62030,"colorCode":7,"slot":1,"essid":86,"module":"B","bmOptions":"REF=4501"}
        """)
        assertEquals("BD4RFG", config.callsign)
        assertEquals(4600000, config.dmrId)
        assertEquals("secret", config.password)
        assertEquals(46072, config.currentTalkgroup)
        assertEquals(DmrNetworkType.XLX, config.networkType)
        assertEquals("direct.example", config.server)
        assertEquals(62030, config.port)
        assertEquals(7, config.colorCode)
        assertEquals(1, config.slot)
        assertEquals(86, config.essid)
        assertEquals("B", config.module)
        assertEquals("REF=4501", config.bmOptions)
        assertEquals("direct.example:62030", config.serverAddress)
    }

    @Test fun legacyStorageFieldsLoadWithoutResettingSavedBrandmeister() {
        val config = DmrConfigurationJson.decode("""{"callsign":"BG5ABC","networkType":"brandmeister","dmrServer":"saved.brandmeister.example","password":"saved-secret","transportMode":"bridge"}""")
        assertEquals(DmrNetworkType.BRANDMEISTER, config.networkType)
        assertEquals("saved.brandmeister.example", config.server)
        assertEquals("saved-secret", config.password)
    }

    @Test fun configurationRequiresUsableDirectHomebrewFields() {
        var config = DmrConfiguration()
        assertFalse(config.isConfigured)
        config = config.copy(callsign = "BG5ABC", dmrId = 4600123, server = "direct.example")
        assertTrue(config.isConfigured)
        assertFalse(config.withTalkgroup(config.slot, 0).isConfigured)
    }

    @Test fun newAndEmptyConfigurationsUseNrlDmrDefaults() {
        listOf(DmrConfiguration(), DmrConfigurationJson.decode("{}")).forEach { config ->
            assertEquals(DmrNetworkType.NRL_DMR, config.networkType)
            assertEquals("dmr.nrlptt.com", config.server)
            assertEquals(62031, config.port)
            assertEquals("mmdvm", config.password)
        }
    }

    @Test fun allNetworkPresetsMatchReference() {
        assertEquals("nrl-dmr", DmrNetworkType.NRL_DMR.rawValue)
        assertEquals("NRL-DMR", DmrNetworkType.NRL_DMR.displayName)
        assertEquals("dmr.nrlptt.com", DmrNetworkType.NRL_DMR.defaultServer)
        assertEquals(62031, DmrNetworkType.NRL_DMR.defaultPort)
        assertEquals(listOf("dmr.nrlptt.com"), DmrNetworkType.NRL_DMR.presetServers)
        assertTrue(DmrNetworkType.entries.all { it.hint.isNotEmpty() })
        assertEquals("4602.master.brandmeister.network", DmrNetworkType.BRANDMEISTER.defaultServer)
        assertEquals(listOf("4602.master.brandmeister.network", "dmr.nrlptt.com"), DmrNetworkType.BRANDMEISTER.presetServers)
        assertEquals("freedmr.cn", DmrNetworkType.FREEDMR.defaultServer)
        assertEquals("tgif.network", DmrNetworkType.TGIF.defaultServer)
        assertEquals(62035, DmrNetworkType.DMR8601.defaultPort)
        assertEquals(62030, DmrNetworkType.XLX.defaultPort)
        assertEquals("nrl-dmr", DmrConfigurationJson.decode(DmrConfigurationJson.encode(DmrConfiguration())).networkType.rawValue)
    }

    @Test fun favoriteTalkgroupsPersistAndCurrentIsIncludedWithoutDuplicates() {
        val config = DmrConfiguration(
            favoriteTalkgroups = listOf(DmrTalkgroup(46002, "南京"), DmrTalkgroup(46003), DmrTalkgroup(46002), DmrTalkgroup(-1)),
            slot = 2, slot2Talkgroup = 46002,
        )
        assertEquals(listOf(46002, 46003), config.talkgroupChoices.map(DmrTalkgroup::id))
        assertEquals("南京（TG46002）", config.currentTalkgroupInfo.displayName)
        val decoded = DmrConfigurationJson.decode(DmrConfigurationJson.encode(config))
        assertEquals(config.favoriteTalkgroups, decoded.favoriteTalkgroups)
        assertEquals(config.talkgroupChoices, decoded.talkgroupChoices)
    }

    @Test fun newConfigurationIncludesBuiltInFavoriteTalkgroups() {
        val decoded = DmrConfigurationJson.decode("{}")
        assertEquals(listOf(46001, 4601, 46025), decoded.favoriteTalkgroups.map(DmrTalkgroup::id))
        assertEquals(listOf(46001, 4601, 46025), decoded.talkgroupChoices.map(DmrTalkgroup::id))
    }

    @Test fun explicitlyEmptyFavoriteTalkgroupsRemainEmpty() {
        val decoded = DmrConfigurationJson.decode("""{"favoriteTalkgroups":[]}""")
        assertTrue(decoded.favoriteTalkgroups.isEmpty())
        assertEquals(listOf(decoded.currentTalkgroup), decoded.talkgroupChoices.map(DmrTalkgroup::id))
    }

    @Test fun numericFavoriteTalkgroupsMigrateToNamedEntries() {
        val decoded = DmrConfigurationJson.decode("""{"favoriteTalkgroups":[46002,46003]}""")
        assertEquals(listOf(DmrTalkgroup(46002), DmrTalkgroup(46003)), decoded.favoriteTalkgroups)
        assertEquals("TG46002", decoded.favoriteTalkgroups[0].displayName)
    }

    @Test fun connectionStateMapsHomebrewHandshakeToFourUiStates() {
        assertEquals(ConnectionStatus.DISCONNECTED, HomebrewConnectionState.DISCONNECTED.toConnectionStatus())
        listOf(HomebrewConnectionState.CONNECTING, HomebrewConnectionState.AUTHENTICATING, HomebrewConnectionState.CONFIGURING, HomebrewConnectionState.RECONNECTING)
            .forEach { assertEquals(ConnectionStatus.CONNECTING, it.toConnectionStatus()) }
        assertEquals(ConnectionStatus.CONNECTED, HomebrewConnectionState.CONNECTED.toConnectionStatus())
        assertEquals(ConnectionStatus.ERROR, HomebrewConnectionState.ERROR.toConnectionStatus())
    }

    @Test fun talkgroupInfoAndRenamingFavoritesSyncWithBothSlots() {
        val initial = DmrConfiguration(
            slot = 2,
            slot1Talkgroup = 4601,
            slot2Talkgroup = 46001,
            favoriteTalkgroups = listOf(DmrTalkgroup(46001, "全国中文"), DmrTalkgroup(4601, "中国")),
        )
        assertEquals("中国（TG4601）", initial.talkgroupInfo(1).displayName)
        assertEquals("全国中文（TG46001）", initial.talkgroupInfo(2).displayName)

        // Switching to an unnamed manual TG should NOT carry over stale slot name
        val manual = initial.withTalkgroup(2, 9990)
        assertEquals("TG9990", manual.talkgroupInfo(2).displayName)
        assertTrue(manual.talkgroupChoicesForSlot(2).any { it.id == 9990 })

        // Editing a favorite TG's ID updates TS1/TS2 automatically and preserves order
        val renamed = initial.withUpdatedFavorites(
            favorites = listOf(DmrTalkgroup(46001, "全国中文"), DmrTalkgroup(46025, "上海")),
            renamedFrom = 4601,
            renamedTo = 46025,
        )
        assertEquals(46025, renamed.slot1Talkgroup)
        assertEquals("上海（TG46025）", renamed.talkgroupInfo(1).displayName)
        assertEquals(listOf(46001, 46025), renamed.favoriteTalkgroups.map { it.id })

        // SetDmrTalkgroup with saveToFavorites adds to favorites and assigns slot
        val state = AppStateReducer.reduce(
            AppUiState(dmr = initial),
            AppAction.SetDmrTalkgroup(slot = 1, id = 46088, name = "江苏", saveToFavorites = true),
        )
        assertEquals(46088, state.dmr.slot1Talkgroup)
        assertEquals("江苏（TG46088）", state.dmr.talkgroupInfo(1).displayName)
        assertTrue(state.dmr.favoriteTalkgroups.any { it.id == 46088 && it.name == "江苏" })
    }

    @Test fun liveDmrStatusAndCompanionDestinationFollowActualSpeakingTalkgroup() {
        val dmr = DmrConfiguration(
            slot = 2,
            slot1Talkgroup = 4601,
            slot2Talkgroup = 46001,
            dualSlotMonitor = true,
            networkName = "BrandMeister",
            favoriteTalkgroups = listOf(
                DmrTalkgroup(46001, "全国中文"),
                DmrTalkgroup(4601, "中国"),
                DmrTalkgroup(91, "全球"),
            ),
        )
        val idle = AppUiState(selectedNetwork = NetworkMode.DMR, dmr = dmr)
        assertEquals("TS2 · 全国中文（TG46001） · CC 1", idle.dmrLiveStatusPrimary)
        assertEquals("双时隙守听：TS1 中国（TG4601）", idle.dmrLiveStatusSecondary)
        assertEquals("TS2 全国中文（TG46001）", idle.dmrCompanionDestination)
        assertEquals("TS2 TG46001", idle.dmrCompanionChannelCode)
        assertEquals("全国中文", idle.dmrCompanionChannelName)
        assertEquals("BrandMeister · TS2", idle.dmrCompanionGroupLabel)

        // Incoming voice on a different TG (TG91) on TS2 while standby is TS2 TG46001
        val rxDifferentTg = idle.copy(
            activeSpeaker = "BG4XXX (4601234)",
            dmrActiveCalls = mapOf(2 to DmrActiveCall(slot = 2, talkgroupId = 91, speaker = "BG4XXX (4601234)")),
        )
        assertEquals("TS2 · 全球（TG91） · CC 1", rxDifferentTg.dmrLiveStatusPrimary)
        assertEquals("守候：TS2 全国中文（TG46001）", rxDifferentTg.dmrLiveStatusSecondary)
        assertEquals("TS2 · 全球（TG91）", rxDifferentTg.dmrLiveConsoleSummary)
        assertEquals("TS2 全球（TG91）", rxDifferentTg.dmrCompanionDestination)
        assertEquals("BrandMeister · TS2", rxDifferentTg.dmrCompanionGroupLabel)

        // Incoming voice on TS1 (other slot) with an unnamed TG 9990
        val rxOtherSlot = idle.copy(
            activeSpeaker = "BH4RPN (4600552)",
            dmrActiveCalls = mapOf(1 to DmrActiveCall(slot = 1, talkgroupId = 9990, speaker = "BH4RPN (4600552)")),
        )
        assertEquals("TS1 · TG9990 · CC 1", rxOtherSlot.dmrLiveStatusPrimary)
        assertEquals("守候：TS2 全国中文（TG46001）", rxOtherSlot.dmrLiveStatusSecondary)
        assertEquals("TS1 TG9990", rxOtherSlot.dmrCompanionDestination)
        assertEquals("BrandMeister · TS1", rxOtherSlot.dmrCompanionGroupLabel)

        // Simultaneous dual-slot RX
        val rxBothSlots = idle.copy(
            activeSpeaker = "TS1 A · TS2 B",
            dmrActiveCalls = mapOf(
                1 to DmrActiveCall(slot = 1, talkgroupId = 4601, speaker = "A"),
                2 to DmrActiveCall(slot = 2, talkgroupId = 91, speaker = "B"),
            ),
        )
        assertEquals("TS1 中国（TG4601） · TS2 全球（TG91）", rxBothSlots.dmrLiveStatusPrimary)
        assertEquals("TS1 TG4601/TS2 TG91", rxBothSlots.dmrCompanionDestination)

        // Transmitting always reflects configured TX slot and talkgroup
        val tx = rxOtherSlot.copy(isTransmitting = true)
        assertEquals("TS2 · 全国中文（TG46001） · CC 1", tx.dmrLiveStatusPrimary)
        assertEquals("TS2 全国中文（TG46001）", tx.dmrCompanionDestination)
    }
}
