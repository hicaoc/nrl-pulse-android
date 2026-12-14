package com.nrlptt.pttapp

import android.Manifest
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.nrlptt.pttapp.audio.AudioSource
import com.nrlptt.pttapp.data.HistoryStore
import com.nrlptt.pttapp.data.SettingsStore
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.CallRecord
import com.nrlptt.pttapp.model.ConnectionStatus
import com.nrlptt.pttapp.model.ServerProfile
import java.util.Base64
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NrlLifecyclePlaybackTest {
    @get:Rule val permission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val application = context.applicationContext as NrlApplication
    private val settings = SettingsStore(context)
    private val history = HistoryStore(context, application.database)
    private lateinit var savedState: AppUiState
    private var savedRestore = false
    private var savedToken: String? = null

    @Before fun saveState() {
        savedState = settings.load()
        savedRestore = settings.shouldRestoreConnection()
        savedToken = settings.token(savedState.selectedServer.udpHost)
        settings.setRestoreConnection(false)
    }

    @After fun restoreState() {
        settings.save(savedState)
        settings.saveToken(savedState.selectedServer.udpHost, savedToken)
        settings.setRestoreConnection(savedRestore)
    }

    @Test fun realRecordPlaybackMutesLiveSourcesAndSurvivesBackgroundCycle() {
        val record = CallRecord(id = "lifecycle-record", callsign = "N0CALL", startedAt = 1, codec = "G.711", durationSeconds = 2.0)
        val path = history.saveAudio(record.id, ByteArray(16_000) { 0x55 })
        val savedRecords = history.loadRecords()
        val savedMessages = history.loadMessages()
        history.save(savedRecords + record.copy(audioFile = path), savedMessages)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val viewModel = ViewModelProvider(activity)[MainViewModel::class.java]
                    val stored = viewModel.state.value.records.single { it.id == record.id }
                    viewModel.dispatch(AppAction.PlayRecord(stored))
                    assertEquals(record.id, viewModel.state.value.playingRecordId)
                    AudioSource.entries.filter { it != AudioSource.RECORD }.forEach { source ->
                        assertTrue(application.audioEngine.isMuted(source))
                    }
                }
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                scenario.onActivity { activity ->
                    val viewModel = ViewModelProvider(activity)[MainViewModel::class.java]
                    viewModel.dispatch(AppAction.StopRecordPlayback)
                    assertNull(viewModel.state.value.playingRecordId)
                    AudioSource.entries.filter { it != AudioSource.RECORD }.forEach { source ->
                        assertFalse(application.audioEngine.isMuted(source))
                    }
                }
            }
        } finally {
            history.save(savedRecords, savedMessages)
            history.deleteAudio(path)
        }
    }

    @Test fun localGuestRestoresOnceAndManualDisconnectSurvivesColdLaunch() {
        val local = savedState.copy(
            selectedNetwork = com.nrlptt.pttapp.model.NetworkMode.NRL,
            selectedServer = ServerProfile(id = "local", name = "Local", apiUrl = "http://127.0.0.1:9", udpHost = "127.0.0.1", udpPort = 60050),
            isGuestMode = true,
            isLoggedIn = false,
            callsign = "TEST",
        )
        settings.save(local)
        settings.setRestoreConnection(true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val viewModel = ViewModelProvider(activity)[MainViewModel::class.java]
                assertEquals(viewModel.state.value.errorMessage, ConnectionStatus.CONNECTING, viewModel.state.value.connectionStatus)
                assertTrue(settings.shouldRestoreConnection())
                viewModel.dispatch(AppAction.Disconnect)
                assertFalse(settings.shouldRestoreConnection())
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(ConnectionStatus.DISCONNECTED, ViewModelProvider(activity)[MainViewModel::class.java].state.value.connectionStatus)
            }
        }
    }

    @Test fun hundredRapidLocalServerAndGroupSwitchesKeepOnlyLatestState() {
        val local = savedState.copy(
            selectedNetwork = com.nrlptt.pttapp.model.NetworkMode.NRL,
            selectedServer = ServerProfile(id = "local", name = "Local", apiUrl = "http://127.0.0.1:9", udpHost = "127.0.0.1", udpPort = 60050),
            isGuestMode = true,
            isLoggedIn = false,
            callsign = "TEST",
        )
        settings.save(local)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val viewModel = ViewModelProvider(activity)[MainViewModel::class.java]
                repeat(100) { index ->
                    if (index % 2 == 0) {
                        viewModel.dispatch(AppAction.SelectServer(local.selectedServer.copy(id = "local-$index")))
                    } else {
                        viewModel.dispatch(AppAction.JoinGroup(com.nrlptt.pttapp.model.PttGroup(index, "Room $index")))
                    }
                }
                val finalGroup = com.nrlptt.pttapp.model.PttGroup(100, "Final")
                viewModel.dispatch(AppAction.JoinGroup(finalGroup))
                assertEquals(finalGroup, viewModel.state.value.currentGroup)
                assertFalse(viewModel.state.value.isTransmitting)
                assertNull(viewModel.state.value.activeSpeaker)
            }
            val deadline = System.currentTimeMillis() + 5_000
            while (!settings.shouldRestoreConnection() && System.currentTimeMillis() < deadline) Thread.sleep(10)
            assertTrue(settings.shouldRestoreConnection())
        }
    }

    @Test fun expiredTokenNeverRestoresConnection() {
        val expired = listOf("{}", JSONObject().put("exp", 1).toString(), "signature").joinToString(".") {
            Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray())
        }
        settings.save(savedState.copy(isGuestMode = false, isLoggedIn = true))
        settings.saveToken(savedState.selectedServer.udpHost, expired)
        settings.setRestoreConnection(true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val state = ViewModelProvider(activity)[MainViewModel::class.java].state.value
                assertFalse(state.isLoggedIn)
                assertEquals(ConnectionStatus.DISCONNECTED, state.connectionStatus)
                assertNull(settings.token(savedState.selectedServer.udpHost))
            }
        }
        settings.saveToken(savedState.selectedServer.udpHost, null)
    }
}
