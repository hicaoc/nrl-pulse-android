package com.nrlptt.pttapp.rig

import com.nrlptt.pttapp.rig.model.RigCatalog
import com.nrlptt.pttapp.rig.model.RigConnectionState
import com.nrlptt.pttapp.rig.model.RigUiSkin
import com.nrlptt.pttapp.rig.model.RigUserConfig
import com.nrlptt.pttapp.yaesu.YaesuController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RigSkinTest {
    private fun waitUntil(timeoutMs: Long = 1500L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(10)
        }
        assertTrue("Condition not met within ${timeoutMs}ms", predicate())
    }

    @Test
    fun defaultSkinIsRealisticPanelAndSelectSkinDoesNotDisconnectOrRebuild() {
        val persisted = mutableListOf<RigUserConfig>()
        val yaesu = YaesuController(sendRadioText = {})
        val manager = RigManager(
            initialConfig = RigUserConfig(selectedProfileId = RigCatalog.ic718.id, pollIntervalMs = 0L),
            sendCom = { true },
            yaesu = yaesu,
            onPersistConfig = { persisted += it },
        )
        try {
            assertEquals(RigUiSkin.REALISTIC_PANEL, manager.config.value.uiSkin)
            manager.attach()
            waitUntil { manager.state.value.connection == RigConnectionState.CONNECTING }

            // Switching skin must persist without resetting connection state.
            manager.selectSkin(RigUiSkin.MODERN_CARD)
            assertEquals(RigUiSkin.MODERN_CARD, manager.config.value.uiSkin)
            assertEquals(RigConnectionState.CONNECTING, manager.state.value.connection)
            assertEquals(1, persisted.size)
            assertEquals(RigUiSkin.MODERN_CARD, persisted.last().uiSkin)

            // updateConfig with only skin change also skips driver rebuild.
            manager.updateConfig(manager.config.value.copy(uiSkin = RigUiSkin.REALISTIC_PANEL))
            assertEquals(RigUiSkin.REALISTIC_PANEL, manager.config.value.uiSkin)
            assertEquals(RigConnectionState.CONNECTING, manager.state.value.connection)
            assertEquals(2, persisted.size)
            assertSame(RigUiSkin.REALISTIC_PANEL, persisted.last().uiSkin)
        } finally {
            manager.close()
            yaesu.close()
        }
    }

    @Test
    fun demoModeSimulatesConnectedStateSMeterAndTxMeters() {
        val persisted = mutableListOf<RigUserConfig>()
        val yaesu = YaesuController(sendRadioText = {})
        val manager = RigManager(
            initialConfig = RigUserConfig(selectedProfileId = RigCatalog.ic718.id, pollIntervalMs = 0L),
            sendCom = { false },
            yaesu = yaesu,
            onPersistConfig = { persisted += it },
        )
        try {
            manager.attach()
            manager.setDemoMode(true)
            waitUntil { manager.state.value.connection == RigConnectionState.CONNECTED }
            manager.dispatchCommand("frequency", "14270000")
            waitUntil { manager.state.value.sMeterRaw > 100 && manager.state.value.sqlOpen }
            assertEquals("离线演示", manager.state.value.lastEvent)

            manager.dispatchCommand("softPtt", "true")
            waitUntil { manager.state.value.isTransmitting && manager.state.value.powerPct > 0 }
            assertEquals(true, persisted.last().demoMode)

            manager.dispatchCommand("softPtt", "false")
            waitUntil { !manager.state.value.isTransmitting }

            manager.setDemoMode(false)
            waitUntil { manager.state.value.connection == RigConnectionState.CONNECTING }
            assertEquals(false, persisted.last().demoMode)
        } finally {
            manager.close()
            yaesu.close()
        }
    }
}
