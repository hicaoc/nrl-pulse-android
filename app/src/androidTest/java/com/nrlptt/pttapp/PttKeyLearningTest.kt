package com.nrlptt.pttapp

import android.Manifest
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.nrlptt.pttapp.data.SettingsStore
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppTab
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.ConnectionStatus
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.ServerProfile
import com.nrlptt.pttapp.platform.push.PttKeyBindingStore
import com.nrlptt.pttapp.platform.push.PttMediaButtonReceiver
import com.nrlptt.pttapp.ui.NrlApp
import com.nrlptt.pttapp.ui.components.PttDock
import com.nrlptt.pttapp.ui.theme.NrlTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PttKeyLearningTest {
    @get:Rule val permission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun nrlHistoryUsesCircleFreeFullArea() {
        compose.setContent { NrlTheme { NrlApp(AppUiState()) { } } }
        compose.onNodeWithTag("nrl-history").assertExists()
        compose.onNodeWithTag("radio-status-ring").assertDoesNotExist()
    }

    @Test fun softwareSwitchAndLearningControlsAreInSettings() {
        val actions = mutableListOf<AppAction>()
        compose.setContent { NrlTheme { NrlApp(AppUiState(selectedTab = AppTab.SETTINGS)) { actions.add(it) } } }
        compose.onNodeWithTag("software-ptt-switch").performScrollTo().performClick()
        compose.onNodeWithTag("settings-ptt-key-learning").performScrollTo().performClick()
        compose.onNodeWithTag("learn-ptt-key").performClick()
        assertTrue(actions.any { it is AppAction.SetSoftwarePttEnabled })
        assertTrue(actions.contains(AppAction.StartPttKeyLearning))
    }

    @Test fun hiddenSoftwarePttRemovesButtonWithoutRemovingSideControls() {
        compose.setContent { NrlTheme { PttDock(AppUiState(softwarePttEnabled = false), dispatch = { }) } }
        compose.onNodeWithTag("ptt-button").assertDoesNotExist()
        compose.onNodeWithTag("software-ptt-switch").assertDoesNotExist()
        compose.onNodeWithTag("learn-ptt-key").assertDoesNotExist()
        compose.onNodeWithTag("ptt-left-controls").assertExists()
        compose.onNodeWithTag("ptt-right-controls").assertExists()
    }

    @Test fun sideControlsAreCompactAndConsistentAcrossNetworks() {
        val mode = mutableStateOf(NetworkMode.NRL)
        compose.setContent { NrlTheme { PttDock(AppUiState(selectedNetwork = mode.value), dispatch = { }) } }
        NetworkMode.entries.forEach { network ->
            compose.runOnIdle { mode.value = network }
            val left = compose.onNodeWithTag("ptt-left-controls").getUnclippedBoundsInRoot()
            val right = compose.onNodeWithTag("ptt-right-controls").getUnclippedBoundsInRoot()
            val ptt = compose.onNodeWithTag("ptt-button").getUnclippedBoundsInRoot()
            assertTrue(left.right <= ptt.left)
            assertTrue(ptt.right <= right.left)
            assertEquals(left.bottom - left.top, right.bottom - right.top)
            assertTrue(left.right - left.left <= 44.dp)
            assertTrue(right.right - right.left <= 44.dp)
        }
    }

    @Test fun dispatchKeyEventCapturesHytera634AndDrivesPttWhenSoftwareButtonHidden() {
        val store = PttKeyBindingStore(context)
        val settings = SettingsStore(context)
        val savedState = settings.load()
        val savedRestore = settings.shouldRestoreConnection()
        val savedBinding = store.load()
        val savedSoftwareEnabled = store.isSoftwarePttEnabled()
        val relay = UdpRelay(echoToSender = true)
        store.clearBinding()
        store.setSoftwarePttEnabled(false)
        settings.save(savedState.copy(
            selectedNetwork = NetworkMode.NRL,
            selectedServer = ServerProfile(id = "ptt-test", name = "PTT test", apiUrl = "http://127.0.0.1:9", udpHost = "127.0.0.1", udpPort = relay.port),
            isGuestMode = true,
            isLoggedIn = false,
            callsign = "TEST",
        ))
        settings.setRestoreConnection(true)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                var viewModel: MainViewModel? = null
                scenario.onActivity { viewModel = (it.application as NrlApplication).mainViewModel }
                val controller = requireNotNull(viewModel)
                awaitCondition { controller.state.value.connectionStatus == ConnectionStatus.CONNECTED }
                scenario.onActivity { activity ->
                    controller.dispatch(AppAction.StartPttKeyLearning)
                    activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, 634))
                    assertEquals(634, controller.state.value.pttKeyBinding.keyCode)
                    assertFalse(controller.state.value.isLearningPttKey)
                    activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, 634))
                    activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, 634))
                }
                awaitCondition { controller.state.value.isTransmitting }
                scenario.onActivity { it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, 634)) }
                awaitCondition { !controller.state.value.isTransmitting }
                scenario.onActivity { controller.dispatch(AppAction.Disconnect) }
            }
        } finally {
            settings.save(savedState)
            settings.setRestoreConnection(savedRestore)
            store.save(savedBinding)
            store.setSoftwarePttEnabled(savedSoftwareEnabled)
            relay.close()
        }
    }

    @Test fun broadcastLearningPersistsDownAndUpActions() {
        val store = PttKeyBindingStore(context)
        store.clearBinding()
        store.setLearning(true)
        val action = "android.intent.action.PTT_DOWN"
        context.sendBroadcast(Intent(context, PttMediaButtonReceiver::class.java).setAction(action))
        awaitCondition { store.load().downAction == action }
        val binding = store.load()
        assertEquals(action, binding.downAction)
        assertEquals("android.intent.action.PTT_UP", binding.upAction)
        assertFalse(store.isLearning())
        store.clearBinding()
    }

    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(condition())
    }
}
