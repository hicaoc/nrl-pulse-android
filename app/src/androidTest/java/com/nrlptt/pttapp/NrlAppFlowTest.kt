package com.nrlptt.pttapp

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import com.nrlptt.pttapp.model.AppStateReducer
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.ui.NrlApp
import org.junit.Rule
import org.junit.Test

class NrlAppFlowTest {
    @get:Rule
    val composeRule = createComposeRule()
    private lateinit var originalLanguage: String
    @Before fun saveLanguage() { originalLanguage = LocaleController.language(InstrumentationRegistry.getInstrumentation().targetContext) }
    @After fun restoreLanguage() { LocaleController.setLanguage(InstrumentationRegistry.getInstrumentation().targetContext, originalLanguage) }

    @Test
    fun networkSwitchAndTextMessageFlow() {
        val state = mutableStateOf(AppUiState())
        setLocalizedContent(state)

        composeRule.onNodeWithText("DMR").performClick()
        composeRule.onNodeWithText("TS1").assertIsDisplayed()
        composeRule.onNodeWithText("TS2").assertIsDisplayed()
        composeRule.onNodeWithText("NRL").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("CQ")
        composeRule.onNodeWithContentDescription("发送消息").performClick()
        composeRule.onNodeWithText("CQ").assertIsDisplayed()
    }

    @Test
    fun settingsOpensSharedTailToneLibrary() {
        val state = mutableStateOf(AppUiState())
        setLocalizedContent(state)

        composeRule.onNodeWithText("设置").performClick()
        composeRule.onNodeWithText("尾音设置").performClick()
        composeRule.onNodeWithText("公共尾音库").assertIsDisplayed()
        composeRule.onNodeWithText("MDC1200").assertIsDisplayed()
    }

    @Test fun englishSettingsFollowRuntimeResources() {
        val state = mutableStateOf(AppUiState())
        setLocalizedContent(state, "english")
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Tail Tone Settings").assertIsDisplayed()
        composeRule.onNodeWithText("Language").performScrollTo().assertIsDisplayed()
    }

    @Test fun classicRecordingSupportsPlayAndStopState() {
        val record = com.nrlptt.pttapp.model.CallRecord(id = "ui-record", callsign = "N0CALL", startedAt = 1, audioFile = "ui-record.pcm")
        val state = mutableStateOf(AppUiState(voiceStyle = com.nrlptt.pttapp.model.VoiceStyle.CLASSIC, records = listOf(record)))
        setLocalizedContent(state)
        composeRule.onNodeWithContentDescription("播放录音").performClick()
        composeRule.onNodeWithContentDescription("停止播放录音").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("播放录音").assertIsDisplayed()
    }

    @Test fun classicTextOnlyRecordHidesPlaybackControls() {
        val record = com.nrlptt.pttapp.model.CallRecord(id = "text-only-record", callsign = "BH4RPN", ssid = 115, startedAt = 1, durationSeconds = 3.2, audioFile = null)
        val state = mutableStateOf(AppUiState(voiceStyle = com.nrlptt.pttapp.model.VoiceStyle.CLASSIC, records = listOf(record)))
        setLocalizedContent(state)
        composeRule.onNodeWithTag("record-bubble-text-only-record").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("播放录音").assertDoesNotExist()
    }

    @Test fun loginConsentOidcAndSavedCredentialsAreInteractive() {
        val state = mutableStateOf(AppUiState(
            selectedServer = com.nrlptt.pttapp.model.ServerProfile(
                id = "nrl.example:60050", name = "NRL Demo", apiUrl = "https://nrl.example", udpHost = "nrl.example",
            ),
            username = "saved-user", savedPassword = "saved-secret",
            oidcEnabled = true, oidcButtonName = "NRL SSO",
        ))
        setLocalizedContent(state)
        composeRule.onNodeWithContentDescription("登录").performClick()
        composeRule.onAllNodesWithText("NRL SSO")[0].assertIsDisplayed()
        composeRule.onNodeWithTag("local-auth-tab").performClick()
        composeRule.onNodeWithTag("local-login").assertIsNotEnabled()
        composeRule.onNodeWithTag("legal-consent").performClick()
        composeRule.onNodeWithTag("local-login").assertIsEnabled()
        composeRule.onNodeWithTag("show-password").performClick()
        composeRule.onNodeWithTag("login-password").performScrollTo()
        composeRule.onNodeWithTag("login-password").assertTextContains("saved-secret")
        composeRule.onNodeWithTag("login-eula").performScrollTo()
        composeRule.onNodeWithTag("login-eula").performClick()
        composeRule.onNodeWithText("Terms of Service", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun customServerCanBeAddedEditedAndDeleted() {
        val state = mutableStateOf(AppUiState())
        setLocalizedContent(state)
        composeRule.onNodeWithTag("server-toolbar").performClick()
        composeRule.onNodeWithTag("custom-server-tab").performClick()
        composeRule.onNodeWithTag("add-server").performClick()
        composeRule.onNodeWithTag("server-name-input").performTextInput("Local")
        composeRule.onNodeWithTag("server-host-input").performTextInput("127.0.0.1")
        composeRule.onNodeWithTag("server-api-input").performTextClearance()
        composeRule.onNodeWithTag("server-api-input").performTextInput("http://127.0.0.1:8080")
        composeRule.onNodeWithTag("save-server").performClick()
        assertEquals("Local", state.value.servers.single().name)
        composeRule.onNodeWithTag("server-toolbar").performClick()
        composeRule.onNodeWithTag("custom-server-tab").performClick()
        composeRule.onNodeWithTag("edit-server").performClick()
        composeRule.onNodeWithTag("server-name-input").performTextClearance()
        composeRule.onNodeWithTag("server-name-input").performTextInput("Local2")
        composeRule.onNodeWithTag("save-server").performClick()
        assertEquals("Local2", state.value.servers.single().name)
        composeRule.onNodeWithTag("server-toolbar").performClick()
        composeRule.onNodeWithTag("custom-server-tab").performClick()
        composeRule.onNodeWithTag("delete-server").performClick()
        composeRule.onNodeWithTag("confirm-delete-server").performClick()
        assertTrue(state.value.servers.isEmpty())
    }

    @Test fun launchRestoringIsVisible() {
        val restoring = mutableStateOf(AppUiState(isRestoring = true))
        setLocalizedContent(restoring)
        composeRule.onNodeWithTag("launch-restoring").assertIsDisplayed()
    }

    @Test fun englishLoginUsesLocalizedActions() {
        val english = mutableStateOf(AppUiState(
            selectedServer = com.nrlptt.pttapp.model.ServerProfile(
                id = "nrl.example:60050", name = "NRL Demo", apiUrl = "https://nrl.example", udpHost = "nrl.example",
            ),
            oidcEnabled = true, oidcButtonName = "NRL SSO", username = "user", savedPassword = "password",
        ))
        setLocalizedContent(english, "english")
        composeRule.onNodeWithContentDescription("Sign In").performClick()
        composeRule.onNodeWithTag("local-auth-tab").performClick()
        composeRule.onNodeWithTag("local-login").performScrollTo()
        composeRule.onNodeWithTag("local-login").assertTextContains("Connect to Server")
    }

    @Test fun roomListAndDetailSupportFilteringSortingAndNavigation() {
        val rooms = listOf(
            com.nrlptt.pttapp.model.PttGroup(1, "Alpha"),
            com.nrlptt.pttapp.model.PttGroup(2, "Bravo", isActive = true),
            com.nrlptt.pttapp.model.PttGroup(3, "Charlie", type = 10, isActive = true),
        )
        val state = mutableStateOf(AppUiState(
            selectedTab = com.nrlptt.pttapp.model.AppTab.CONNECTIONS,
            isLoggedIn = true, groups = rooms, activeRoomIds = listOf(3, 2),
            devices = listOf(
                com.nrlptt.pttapp.model.PttDevice("N0CALL", name = "Base", isOnline = true),
                com.nrlptt.pttapp.model.PttDevice("N1CALL", name = "Mobile", isOnline = false),
            ),
            myDevices = listOf(com.nrlptt.pttapp.model.PttDevice("N2CALL")),
        ))
        setLocalizedContent(state)
        composeRule.onNodeWithText("Alpha").assertDoesNotExist()
        composeRule.onNodeWithText("Bravo").assertIsDisplayed()
        composeRule.onNodeWithText("Charlie").assertIsDisplayed()
        composeRule.onNodeWithTag("all-rooms-tab").performClick()
        composeRule.onNodeWithText("Alpha").assertIsDisplayed()
        composeRule.onNodeWithTag("room-sort").performClick()
        assertEquals(com.nrlptt.pttapp.model.GroupSortMode.RECENT_ACTIVE, state.value.groupSortMode)
        composeRule.onNodeWithTag("room-search").performTextInput("Alpha")
        composeRule.onNodeWithText("Bravo").assertDoesNotExist()
        composeRule.onNodeWithTag("room-detail-1").performClick()
        composeRule.onNodeWithText("N0CALL-1").assertIsDisplayed()
        composeRule.onNodeWithText("N1CALL-1").assertIsDisplayed()
        composeRule.onNodeWithTag("online-devices-filter").performClick()
        composeRule.onNodeWithText("N1CALL-1").assertDoesNotExist()
        composeRule.onNodeWithTag("room-detail-back").performClick()
        composeRule.onNodeWithTag("room-search").assertIsDisplayed()
    }

    @Test fun recordSelectionBlockingAndReportFlowAreFunctional() {
        val record = com.nrlptt.pttapp.model.CallRecord(id = "actions-record", callsign = "N0CALL", startedAt = 1)
        val state = mutableStateOf(AppUiState(voiceStyle = com.nrlptt.pttapp.model.VoiceStyle.CLASSIC, records = listOf(record)))
        setLocalizedContent(state)
        composeRule.onNodeWithTag("record-bubble-${record.id}").performTouchInput { longClick() }
        composeRule.onNodeWithTag("selection-bar").assertIsDisplayed()
        composeRule.onNodeWithTag("selection-delete").performClick()
        assertTrue(state.value.records.isEmpty())

        val second = record.copy(id = "second-record")
        state.value = state.value.copy(records = listOf(second))
        composeRule.onNodeWithText("屏蔽").performClick()
        assertTrue(state.value.blockedCallsigns.contains("N0CALL"))
        composeRule.onNodeWithText("举报").performClick()
        composeRule.onNodeWithTag("report-submit").assertIsNotEnabled()
        composeRule.onNodeWithTag("report-reason-3").performClick()
        composeRule.onNodeWithTag("report-details").performTextInput("details")
        composeRule.onNodeWithTag("report-submit").assertIsEnabled().performClick()
        composeRule.onNodeWithTag("report-submit").assertDoesNotExist()
    }

    @Test fun pttTapExpansionAndQuickToneMenuAreInteractive() {
        val state = mutableStateOf(AppUiState())
        setLocalizedContent(state)
        composeRule.onNodeWithTag("ptt-button").performClick()
        assertTrue(state.value.isTransmitting)
        composeRule.onNodeWithTag("ptt-button").performClick()
        assertEquals(false, state.value.isTransmitting)
        composeRule.onNodeWithContentDescription("展开 PTT").performClick()
        assertTrue(state.value.pttExpanded)
        composeRule.onNodeWithTag("ptt-left-controls").assertDoesNotExist()
        composeRule.onNodeWithTag("ptt-right-controls").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("收起 PTT").performClick()
        assertEquals(false, state.value.pttExpanded)
        composeRule.onNodeWithContentDescription("选择尾音").performClick()
        composeRule.onNodeWithTag("send-tone-builtin-cw").performClick()
        composeRule.onNodeWithTag("send-tone-builtin-cw").assertDoesNotExist()
    }

    @Test fun conferenceUsesImmersiveScreenAndLeavesCleanly() {
        val room = com.nrlptt.pttapp.model.PttGroup(7, "Conference", type = 7)
        val state = mutableStateOf(AppUiState(
            currentGroup = room, roomJoinedAt = 1,
            groups = listOf(room), devices = listOf(com.nrlptt.pttapp.model.PttDevice("N0CALL", isOnline = true)),
        ))
        setLocalizedContent(state)
        composeRule.onNodeWithTag("conference-screen").assertIsDisplayed()
        composeRule.onNodeWithText("N0CALL-1").assertIsDisplayed()
        composeRule.onNodeWithTag("conference-leave").performClick()
        assertEquals(null, state.value.currentGroup)
        composeRule.onNodeWithTag("conference-screen").assertDoesNotExist()
    }

    @Test fun conferenceThemeDanmakuCaptionsAndRecordsWork() {
        val room = com.nrlptt.pttapp.model.PttGroup(7, "Conference", type = 7)
        val record = com.nrlptt.pttapp.model.CallRecord(id = "conference-record", callsign = "N0CALL", startedAt = 1, groupId = 7, audioFile = "conference-record.pcm")
        val state = mutableStateOf(AppUiState(
            currentGroup = room, roomJoinedAt = 1, groups = listOf(room), records = listOf(record),
            messages = listOf(com.nrlptt.pttapp.model.ChatMessage(id = "m", sender = "N0CALL-1", text = "Hello", timestamp = System.currentTimeMillis(), groupId = 7)),
            liveTranscript = "Live caption",
        ))
        setLocalizedContent(state)
        composeRule.onNodeWithTag("conference-theme").performClick()
        composeRule.onNodeWithTag("conference-theme-MILITARY").performClick()
        assertEquals(com.nrlptt.pttapp.model.ConferenceTheme.MILITARY, state.value.conferenceTheme)
        composeRule.onNodeWithTag("conference-chat").performClick()
        composeRule.onNodeWithText("Hello").assertIsDisplayed()
        composeRule.onNodeWithTag("conference-captions").performClick()
        composeRule.onNodeWithText("Live caption").assertIsDisplayed()
        composeRule.onNodeWithTag("conference-records").performClick()
        composeRule.onNodeWithText("N0CALL-1").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("播放录音").performClick()
        assertEquals(record.id, state.value.playingRecordId)
    }

    @Test fun dmrSettingsExposePresetsAndRadioIdControls() {
        val state = mutableStateOf(AppUiState(dmr = com.nrlptt.pttapp.model.DmrConfiguration(dmrId = 4600123)))
        setLocalizedContent(state)
        composeRule.onNodeWithText("设置").performClick()
        composeRule.onNodeWithText("DMR 设置").performClick()
        composeRule.onNodeWithText("BrandMeister").performScrollTo().performClick()
        composeRule.onNodeWithText("保存并重新连接").performScrollTo()
        composeRule.onNodeWithText("RadioID 数据库").assertIsDisplayed()
        composeRule.onNodeWithText("立即更新").assertIsDisplayed()
        composeRule.onNodeWithText("导入 CSV").assertIsDisplayed()
        composeRule.onNodeWithText("保存并重新连接").performClick()
        assertEquals(com.nrlptt.pttapp.model.DmrNetworkType.BRANDMEISTER, state.value.dmr.networkType)
        assertEquals("4602.master.brandmeister.network", state.value.dmr.server)
    }

    private fun setLocalizedContent(state: androidx.compose.runtime.MutableState<AppUiState>, language: String = "chinese") {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        LocaleController.setLanguage(target, language)
        val localized = LocaleController.wrap(target)
        composeRule.setContent {
            val registryOwner = object : ActivityResultRegistryOwner {
                override val activityResultRegistry = object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I, options: androidx.core.app.ActivityOptionsCompat?) {}
                }
            }
            CompositionLocalProvider(LocalContext provides localized, LocalActivityResultRegistryOwner provides registryOwner) {
                NrlApp(state = state.value, onAction = { state.value = AppStateReducer.reduce(state.value, it) })
            }
        }
    }
}
