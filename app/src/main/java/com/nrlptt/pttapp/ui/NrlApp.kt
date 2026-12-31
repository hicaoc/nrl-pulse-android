package com.nrlptt.pttapp.ui

import com.nrlptt.pttapp.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nrlptt.pttapp.NrlApplication
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppTab
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.ServerProfile
import com.nrlptt.pttapp.model.customServer
import com.nrlptt.pttapp.model.displayName
import com.nrlptt.pttapp.model.hasSelectedServer
import com.nrlptt.pttapp.model.shouldShowTopLoginButton
import com.nrlptt.pttapp.ui.components.NetworkSwitcher
import com.nrlptt.pttapp.ui.components.NrlBottomNavigation
import com.nrlptt.pttapp.ui.components.NrlNavigationRail
import com.nrlptt.pttapp.ui.components.SpeakingStatusBar
import com.nrlptt.pttapp.ui.components.ToolbarLabel
import com.nrlptt.pttapp.ui.components.DmrTalkgroupPickerSheet
import com.nrlptt.pttapp.ui.screens.ConnectionScreen
import com.nrlptt.pttapp.ui.screens.groupColor
import com.nrlptt.pttapp.ui.screens.groupTypeIcon
import com.nrlptt.pttapp.ui.screens.groupTypeName
import com.nrlptt.pttapp.ui.screens.LocationScreen
import com.nrlptt.pttapp.ui.screens.SettingsDetailScreen
import com.nrlptt.pttapp.ui.screens.SettingsScreen
import com.nrlptt.pttapp.ui.screens.TailToneScreen
import com.nrlptt.pttapp.ui.screens.VoiceScreen
import com.nrlptt.pttapp.ui.screens.YaesuScreen
import com.nrlptt.pttapp.ui.screens.RigControlScreen
import com.nrlptt.pttapp.ui.theme.NrlBackground
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlBorder
import com.nrlptt.pttapp.ui.theme.NrlCard
import com.nrlptt.pttapp.ui.theme.NrlDivider
import com.nrlptt.pttapp.ui.theme.NrlElevated
import com.nrlptt.pttapp.ui.theme.NrlGreen
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NrlApp(
    state: AppUiState,
    foldingBounds: android.graphics.Rect? = null,
    foldPosture: FoldPosture = FoldPosture.fromBounds(foldingBounds),
    onExitApp: () -> Unit = {},
    onAction: (AppAction) -> Unit,
) {
    if (state.showYaesu) {
        BackHandler { onAction(AppAction.CloseYaesu) }
        YaesuScreen(state, onAction)
        return
    }
    var showServers by remember { mutableStateOf(false) }
    var showRooms by remember { mutableStateOf(false) }
    var showDmrTgPicker by remember { mutableStateOf(false) }
    var showLogin by remember { mutableStateOf(false) }
    var settingsStack by remember { mutableStateOf<List<String>>(emptyList()) }
    val settingsRoute = settingsStack.lastOrNull()
    val immersive = state.selectedTab == AppTab.VOICE && !state.rigModeActive && state.selectedNetwork == NetworkMode.NRL &&
        (state.currentGroup?.isConference == true || state.currentGroup?.isSfu == true)
    LaunchedEffect(state.selectedTab) { if (state.selectedTab != AppTab.SETTINGS) settingsStack = emptyList() }
    BackHandler(enabled = settingsStack.isNotEmpty()) { settingsStack = settingsStack.dropLast(1) }
    LaunchedEffect(state.isLoggedIn) { if (state.isLoggedIn) showLogin = false }

    val density = LocalDensity.current.density
    BoxWithConstraints(Modifier.fillMaxSize().background(NrlBackground)) {
        val windowPolicy = AdaptiveLayoutPolicy.forPosture(
            widthDp = maxWidth.value.toInt(),
            heightDp = maxHeight.value.toInt(),
            posture = foldPosture,
            density = density,
        )
        val useRail = windowPolicy.useNavigationRail && !immersive
        val railWidthDp = if (useRail) 76 else 0
        val contentPolicy = AdaptiveLayoutPolicy.forPosture(
            widthDp = (maxWidth.value.toInt() - railWidthDp).coerceAtLeast(1),
            heightDp = maxHeight.value.toInt(),
            posture = foldPosture,
            density = density,
            horizontalOffsetDp = railWidthDp,
        )

        Row(Modifier.fillMaxSize()) {
            if (useRail) {
                NrlNavigationRail(selected = state.selectedTab, hasUpdateBadge = state.appUpdate.hasUpdate) { onAction(AppAction.SelectTab(it)) }
            }
            Scaffold(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                containerColor = NrlBackground,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    when {
                        immersive -> Unit
                        state.selectedTab == AppTab.VOICE || state.selectedTab == AppTab.CONNECTIONS -> {
                            MainTopBar(
                                state = state,
                                dispatch = onAction,
                                onServers = { showServers = true },
                                onRooms = { showRooms = true },
                                onDmrTg = { showDmrTgPicker = true },
                                onLogin = { showLogin = true },
                            ) {
                                settingsStack = listOf("audio")
                                onAction(AppAction.SelectTab(AppTab.SETTINGS))
                            }
                        }
                        state.selectedTab == AppTab.SETTINGS && (settingsRoute == null || contentPolicy.twoPane) -> {
                            CenterAlignedTopAppBar(
                                title = { Text(stringResource(R.string.s_df3d58c7d84b85f2), fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
                                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = NrlBackground),
                            )
                        }
                    }
                },
                bottomBar = {
                    if (!useRail && settingsRoute == null && !immersive) {
                        Box(Modifier.navigationBarsPadding().background(NrlBackground)) {
                            NrlBottomNavigation(
                                selected = state.selectedTab,
                                compact = windowPolicy.isNarrowCover,
                                hasUpdateBadge = state.appUpdate.hasUpdate,
                            ) {
                                onAction(AppAction.SelectTab(it))
                            }
                        }
                    }
                },
            ) { padding ->
                val contentNavPadding = if (useRail) Modifier.navigationBarsPadding() else Modifier
                Box(Modifier.fillMaxSize().padding(padding).then(contentNavPadding)) {
                    when (state.selectedTab) {
                        AppTab.VOICE, AppTab.CONNECTIONS -> if (immersive) {
                            VoiceScreen(state, onAction, foldPosture.bounds, contentPolicy)
                        } else Column(Modifier.fillMaxSize()) {
                            ModeHeader(state, onAction, contentPolicy)
                            Box(Modifier.weight(1f)) {
                                if (state.selectedTab == AppTab.VOICE) {
                                    if (state.rigModeActive) {
                                        RigControlScreen(state = state, onAction = onAction, onOpenRooms = { showRooms = true })
                                    } else {
                                        VoiceScreen(state, onAction, foldPosture.bounds, contentPolicy)
                                    }
                                } else ConnectionScreen(state, onAction, onLogin = { showLogin = true }, layoutPolicy = contentPolicy)
                            }
                        }
                        AppTab.LOCATION -> LocationScreen(state, onAction)
                        AppTab.SETTINGS -> {
                            if (contentPolicy.twoPane) {
                                val detailRoute = settingsRoute ?: "audio"
                                Row(Modifier.fillMaxSize()) {
                                    val leftModifier = if (contentPolicy.hasVerticalSplitBounds) {
                                        Modifier.width(contentPolicy.firstPaneWidthDp.dp).fillMaxHeight()
                                    } else {
                                        Modifier.weight(0.44f).fillMaxHeight()
                                    }
                                    val rightModifier = if (contentPolicy.hasVerticalSplitBounds) {
                                        Modifier.width(contentPolicy.secondPaneWidthDp.dp).fillMaxHeight()
                                    } else {
                                        Modifier.weight(0.56f).fillMaxHeight()
                                    }
                                    Box(leftModifier) {
                                        SettingsScreen(
                                            state = state,
                                            dispatch = onAction,
                                            onExitApp = onExitApp,
                                            selectedRoute = detailRoute,
                                        ) { settingsStack = listOf(it) }
                                    }
                                    if (contentPolicy.hasVerticalSplitBounds) {
                                        Spacer(Modifier.width(contentPolicy.hingeGapDp.dp))
                                    } else {
                                        Box(Modifier.width(1.dp).fillMaxHeight().background(NrlDivider))
                                    }
                                    Box(rightModifier) {
                                        SettingsSubRouteContent(
                                            route = detailRoute,
                                            state = state,
                                            onAction = onAction,
                                            onOpen = { settingsStack = settingsStack + it },
                                            topBarWindowInsets = WindowInsets(0, 0, 0, 0),
                                            onBack = {
                                                if (settingsStack.size > 1) settingsStack = settingsStack.dropLast(1)
                                            },
                                        )
                                    }
                                }
                            } else if (settingsRoute == null) {
                                SettingsScreen(state, onAction, onExitApp = onExitApp) { settingsStack = settingsStack + it }
                            } else {
                                SettingsSubRouteContent(
                                    route = settingsRoute,
                                    state = state,
                                    onAction = onAction,
                                    onOpen = { settingsStack = settingsStack + it },
                                    onBack = { settingsStack = settingsStack.dropLast(1) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (state.isRestoring) {
        LinearProgressIndicator(Modifier.fillMaxWidth().testTag("launch-restoring"))
    }
    if (showServers) {
        ServerPicker(state, onAction, { showServers = false }, { showLogin = true; showServers = false })
    }
    if (showRooms) {
        RoomPicker(state, onAction) { showRooms = false }
    }
    if (showDmrTgPicker) {
        DmrTalkgroupPickerSheet(
            config = state.dmr,
            slot = state.dmr.slot,
            onDismiss = { showDmrTgPicker = false },
            onDispatch = onAction,
        )
    }
    if (showLogin) {
        LoginSheet(state, onAction) { showLogin = false }
    }
    if (!showLogin && state.appUpdate.showDialog && state.appUpdate.availableRelease != null) {
        AppUpdateDialog(
            updateState = state.appUpdate,
            onAction = onAction,
        )
    }
    if (!showLogin) {
        state.errorMessage?.let { message ->
            val context = androidx.compose.ui.platform.LocalContext.current
            val showPermissionSettings = com.nrlptt.pttapp.audio.MicrophoneErrorFormatter.isMicrophonePermissionRelated(message)
            AlertDialog(
                onDismissRequest = { onAction(AppAction.DismissError) },
                title = { Text(stringResource(R.string.s_f9465c118f1cb537)) },
                text = { Text(message) },
                dismissButton = if (showPermissionSettings) {
                    {
                        TextButton(onClick = {
                            onAction(AppAction.DismissError)
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        android.net.Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            }
                        }) {
                            Text("去设置开启权限")
                        }
                    }
                } else {
                    null
                },
                confirmButton = { TextButton(onClick = { onAction(AppAction.DismissError) }) { Text(stringResource(R.string.s_f867f34178594f89)) } },
            )
        }
    }
}

@Composable
private fun AppUpdateDialog(
    updateState: com.nrlptt.pttapp.model.AppUpdateState,
    onAction: (AppAction) -> Unit,
) {
    val release = updateState.availableRelease ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    val currentVersion = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0)?.versionName?.takeIf(String::isNotBlank) }.getOrNull() ?: "1.0.0"
    }
    val hasDownloadedApk = !updateState.downloadedApkPath.isNullOrBlank()
    val canDirectDownload = !release.apkDownloadUrl.isNullOrBlank()

    AlertDialog(
        onDismissRequest = {
            if (!updateState.isDownloading) onAction(AppAction.DismissUpdateDialog)
        },
        icon = {
            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = NrlBlue, modifier = Modifier.size(28.dp))
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("发现新版本", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    "v$currentVersion → v${release.versionName}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NrlBlue,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                val metaParts = buildList {
                    if (release.publishedAt.isNotBlank()) add("发布日期：${release.publishedAt}")
                    if (release.formattedSize.isNotBlank()) add("大小：${release.formattedSize}")
                }
                if (metaParts.isNotEmpty()) {
                    Text(metaParts.joinToString(" · "), fontSize = 12.sp, color = NrlSecondary)
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp, max = 180.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(NrlElevated)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                ) {
                    Text(
                        release.releaseNotes.ifBlank { "包含最新功能改进与问题修复，建议更新至最新版本。" },
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = NrlText,
                    )
                }

                if (updateState.isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (updateState.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { updateState.downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                            )
                            val pct = (updateState.downloadProgress * 100f).toInt().coerceIn(0, 100)
                            val dlMb = updateState.downloadedBytes / (1024.0 * 1024.0)
                            val totalMb = updateState.totalBytes / (1024.0 * 1024.0)
                            Text(
                                String.format(java.util.Locale.US, "正在下载安装包… %d%% (%.1f / %.1f MB)", pct, dlMb, totalMb),
                                fontSize = 12.sp,
                                color = NrlBlue,
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
                            val dlMb = updateState.downloadedBytes / (1024.0 * 1024.0)
                            Text(
                                String.format(java.util.Locale.US, "正在下载安装包… %.1f MB", dlMb),
                                fontSize = 12.sp,
                                color = NrlBlue,
                            )
                        }
                    }
                } else if (updateState.needsInstallPermission) {
                    Text(
                        "请在系统设置中开启「允许来自此来源的应用」，返回后点击「立即安装」。",
                        fontSize = 12.sp,
                        color = NrlOrange,
                    )
                } else if (hasDownloadedApk) {
                    Text(
                        "安装包已下载并校验完成，点击「立即安装」进入系统安装界面。",
                        fontSize = 12.sp,
                        color = NrlGreen,
                    )
                }

                updateState.errorMessage?.takeIf(String::isNotBlank)?.let { err ->
                    Text(err, fontSize = 12.sp, color = NrlRed)
                }

                if (!updateState.isDownloading) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { onAction(AppAction.SkipAvailableUpdate) }) {
                            Text("忽略此版本", fontSize = 12.sp, color = NrlSecondary)
                        }
                        TextButton(onClick = { onAction(AppAction.OpenReleasePageInBrowser) }) {
                            Icon(Icons.Rounded.OpenInBrowser, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("浏览器打开", fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                updateState.isDownloading -> {
                    TextButton(onClick = { onAction(AppAction.CancelUpdateDownload) }) {
                        Text("取消下载", color = NrlRed)
                    }
                }
                hasDownloadedApk -> {
                    Button(onClick = { onAction(AppAction.InstallDownloadedUpdate) }) {
                        Text("立即安装")
                    }
                }
                canDirectDownload -> {
                    Button(onClick = { onAction(AppAction.StartUpdateDownload) }) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (updateState.errorMessage != null) "重试下载" else "下载并更新")
                    }
                }
                else -> {
                    Button(onClick = { onAction(AppAction.OpenReleasePageInBrowser) }) {
                        Text("前往 GitHub 下载")
                    }
                }
            }
        },
        dismissButton = {
            if (!updateState.isDownloading) {
                TextButton(onClick = { onAction(AppAction.DismissUpdateDialog) }) {
                    Text("稍后提醒")
                }
            }
        },
    )
}

@Composable
private fun MainTopBar(
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    onServers: () -> Unit,
    onRooms: () -> Unit,
    onDmrTg: () -> Unit,
    onLogin: () -> Unit,
    onOpenAudio: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().background(NrlBackground).padding(horizontal = 12.dp, vertical = 5.dp)) {
        if (state.selectedNetwork == NetworkMode.NRL) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    ToolbarLabel(
                        icon = Icons.Rounded.Public,
                        title = state.selectedServer.displayName(stringResource(R.string.s_cbf02cab259fbc00)),
                        subtitle = "${state.selectedServer.udpHost}:${state.selectedServer.udpPort}",
                        onClick = onServers,
                        modifier = Modifier.testTag("server-toolbar"),
                        showArrow = false,
                    )
                }
                if (state.shouldShowTopLoginButton()) {
                    IconButton(onClick = onLogin) { Icon(Icons.Rounded.Person, stringResource(R.string.s_1e2df9c3075ae9e4), tint = NrlOrange) }
                } else {
                    Spacer(Modifier.width(8.dp))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    ToolbarLabel(
                        icon = Icons.Rounded.Groups,
                        title = state.currentGroup?.name ?: stringResource(R.string.s_3d52574ce1500561),
                        subtitle = state.currentGroup?.let { stringResource(R.string.s_4d9805e79e36bf17, it.id, it.onlineCount) } ?: stringResource(R.string.s_fbb1a627cd222c5b),
                        onClick = {
                            when {
                                !state.selectedServer.hasSelectedServer() -> onServers()
                                state.currentGroup != null && state.isLoggedIn -> onRooms()
                                else -> onLogin()
                            }
                        },
                        showArrow = false,
                        alignEnd = true,
                    )
                }
            }
        } else {
            Box(Modifier.fillMaxWidth().height(43.dp), contentAlignment = Alignment.Center) {
                Text(
                    when (state.selectedNetwork) {
                        NetworkMode.NRL -> ""
                        NetworkMode.DMR -> "DMR · ${state.dmr.currentTalkgroupInfo.displayName}"
                        NetworkMode.FMO -> "FMO · ${state.fmoCallsign.ifBlank { "N0CALL" }}-${state.fmoSsid}"
                    },
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (state.selectedNetwork == NetworkMode.DMR) {
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onDmrTg)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    } else Modifier,
                )
                IconButton(onClick = onOpenAudio, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Rounded.VolumeUp, stringResource(R.string.s_ceadbd87841071bd))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSubRouteContent(
    route: String,
    state: AppUiState,
    onAction: (AppAction) -> Unit,
    onOpen: (String) -> Unit,
    topBarWindowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    onBack: () -> Unit,
) {
    when (route) {
        "tailtones" -> TailToneScreen(state, onAction, onBack)
        "audio" -> {
            val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as? NrlApplication
            if (app != null) {
                com.nrlptt.pttapp.settings.AudioSettingsScreen(
                    app.audioEngine.mixer, app.audioRoutes, app.systemVolume, app.audioSettings,
                    microphoneVolume = state.microphoneVolume,
                    onMicrophoneVolumeChange = { onAction(AppAction.SetMicrophoneVolume(it)) },
                    onBack = onBack,
                )
            }
        }
        "speech" -> {
            val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as? NrlApplication
            if (app != null) {
                com.nrlptt.pttapp.settings.SpeechModelScreen(
                    app.speechModels, state.speechRecognition, state.speechLanguage,
                    onEnabledChange = { onAction(AppAction.SetSpeechRecognition(it)) },
                    onLanguageChange = { onAction(AppAction.SetSpeechLanguage(it)) },
                    onBack = onBack,
                )
            }
        }
        "language" -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            com.nrlptt.pttapp.settings.LanguageSettingsScreen(
                state.appLanguage,
                onSelect = {
                    onAction(AppAction.SetAppLanguage(it))
                    (context as? android.app.Activity)?.recreate()
                },
                onBack = onBack,
            )
        }
        else -> SettingsDetailScreen(
            route = route,
            state = state,
            dispatch = onAction,
            onOpen = onOpen,
            topBarWindowInsets = topBarWindowInsets,
            onBack = onBack,
        )
    }
}

@Composable
private fun ModeHeader(
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    layoutPolicy: AdaptiveLayoutPolicy? = null,
) {
    BoxWithConstraints(Modifier.background(NrlBackground).padding(horizontal = 12.dp, vertical = 5.dp)) {
        val layout = layoutPolicy ?: AdaptiveLayoutPolicy.forSize(maxWidth.value.toInt(), maxHeight.value.toInt())
        val hideStatusBar = state.selectedTab == AppTab.VOICE && state.rigModeActive
        if (layout.singleRowStatus) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val switcherWidth = if (layout.hasVerticalSplitBounds) {
                    (layout.firstPaneWidthDp - 12).coerceIn(220, 340).dp
                } else {
                    290.dp
                }
                NetworkSwitcher(
                    selected = state.selectedNetwork,
                    onSelected = { dispatch(AppAction.SelectNetwork(it)) },
                    modifier = if (hideStatusBar) Modifier.fillMaxWidth() else Modifier.width(switcherWidth),
                    rigModeActive = state.rigModeActive,
                    onSelectRig = { dispatch(AppAction.SetRigMode(true)) },
                )
                if (!hideStatusBar) {
                    Spacer(Modifier.width(if (layout.hasVerticalSplitBounds) layout.hingeGapDp.dp else 12.dp))
                    SpeakingStatusBar(state, Modifier.weight(1f))
                }
            }
        } else {
            Column {
                NetworkSwitcher(
                    selected = state.selectedNetwork,
                    onSelected = { dispatch(AppAction.SelectNetwork(it)) },
                    rigModeActive = state.rigModeActive,
                    onSelectRig = { dispatch(AppAction.SetRigMode(true)) },
                )
                if (!hideStatusBar) {
                    Spacer(Modifier.height(6.dp))
                    SpeakingStatusBar(state)
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServerPicker(state: AppUiState, dispatch: (AppAction) -> Unit, onDismiss: () -> Unit, onLogin: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var customTab by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ServerProfile?>(null) }
    var deleting by remember { mutableStateOf<ServerProfile?>(null) }
    val onlineServers = remember(state.servers) { state.servers.filter { !it.isCustom }.distinctBy { it.id }.sortedByDescending { it.online } }
    val customServers = remember(state.servers) { state.servers.filter { it.isCustom }.distinctBy { it.id }.sortedBy { it.name } }
    val displayed = if (customTab) customServers else onlineServers
    val serverTeal = Color(0xFF0A7A8C)
    val onlineGreen = Color(0xFF33A654)
    val customPurple = Color(0xFF8C45AD)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NrlBackground,
    ) {
        Column(Modifier.fillMaxWidth().testTag("server-picker").navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 16.dp)) {
            Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterStart)) {
                    Text(stringResource(R.string.s_2cd0f3be8738a86c))
                }
                Text(
                    stringResource(R.string.s_cbf02cab259fbc00),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center),
                )
                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                    if (state.isLoadingServers) CircularProgressIndicator(Modifier.size(18.dp))
                    IconButton(onClick = { dispatch(AppAction.RefreshServers) }) {
                        Icon(Icons.Rounded.Refresh, stringResource(R.string.s_3e73fa60b9ec5ecd), tint = NrlBlue)
                    }
                    IconButton(onClick = { editing = null; showEditor = true }, modifier = Modifier.testTag("add-server")) {
                        Icon(Icons.Rounded.Add, stringResource(R.string.s_669c62e4cdd40a9e), tint = NrlBlue)
                    }
                }
            }
            // Segmented tab bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(NrlElevated)
                    .padding(2.dp),
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (!customTab) NrlCard else Color.Transparent)
                        .clickable { customTab = false }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (onlineServers.isEmpty()) stringResource(R.string.s_987e7ffdf6c241e6) else "${stringResource(R.string.s_987e7ffdf6c241e6)} (${onlineServers.size})",
                        fontSize = 13.sp,
                        fontWeight = if (!customTab) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (!customTab) NrlText else NrlSecondary,
                    )
                }
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (customTab) NrlCard else Color.Transparent)
                        .clickable { customTab = true }
                        .testTag("custom-server-tab")
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (customServers.isEmpty()) stringResource(R.string.s_bfe3d5bf31f686a7) else "${stringResource(R.string.s_bfe3d5bf31f686a7)} (${customServers.size})",
                        fontSize = 13.sp,
                        fontWeight = if (customTab) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (customTab) NrlText else NrlSecondary,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                Modifier.fillMaxWidth().height(460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                if (displayed.isEmpty()) item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(if (customTab) R.string.s_f8171a5d99784870 else R.string.s_76453bda5af889be),
                                color = NrlSecondary,
                                fontSize = 14.sp,
                            )
                            if (customTab) {
                                TextButton(onClick = { editing = null; showEditor = true }) {
                                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("添加自定义服务器")
                                }
                            } else {
                                TextButton(onClick = { dispatch(AppAction.RefreshServers) }) { Text("重新加载") }
                            }
                        }
                    }
                }
                items(displayed, key = { it.id }) { server ->
                    val isSelected = server.id == state.selectedServer.id
                    val hasSavedLogin = if (isSelected) state.isLoggedIn else (server.udpHost.trim().lowercase() in state.savedLoginHosts)
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(NrlCard)
                            .border(if (isSelected) 1.5.dp else 0.5.dp, if (isSelected) NrlBlue else NrlBorder, shape)
                            .clickable { dispatch(AppAction.SelectServer(server)); onDismiss() }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    server.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when {
                                        hasSavedLogin -> onlineGreen
                                        customTab -> customPurple
                                        else -> serverTeal
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (hasSavedLogin) {
                                    Text(
                                        stringResource(R.string.s_1bd91a7d0c53c936),
                                        color = onlineGreen,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(onlineGreen.copy(alpha = 0.12f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            if (customTab) {
                                Text("UDP: ${server.udpHost}:${server.udpPort}", color = NrlSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (server.apiUrl.isNotBlank()) {
                                    Text("管理: ${server.apiUrl}", color = NrlSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (server.online > 0) onlineGreen else NrlSecondary.copy(alpha = 0.5f)))
                                        Text(
                                            stringResource(R.string.s_4c9ba40ec70bcb0a, server.online),
                                            color = if (server.online > 0) onlineGreen else NrlSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Text(
                                        "${server.udpHost}:${server.udpPort}",
                                        color = NrlSecondary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (isSelected) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Rounded.CheckCircle, null, tint = NrlBlue, modifier = Modifier.size(18.dp))
                        }
                        if (customTab) {
                            IconButton(onClick = { editing = server; showEditor = true }, modifier = Modifier.size(32.dp).testTag("edit-server")) {
                                Icon(Icons.Rounded.Edit, stringResource(R.string.s_051836569928a9f9), tint = NrlBlue, modifier = Modifier.size(17.dp))
                            }
                            IconButton(onClick = { deleting = server }, modifier = Modifier.size(32.dp).testTag("delete-server")) {
                                Icon(Icons.Rounded.Delete, stringResource(R.string.s_2f9daa828907b93f), tint = NrlRed, modifier = Modifier.size(17.dp))
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        val btnColor = if (hasSavedLogin) NrlRed else NrlBlue
                        Box(
                            Modifier
                                .width(48.dp)
                                .height(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(btnColor.copy(alpha = 0.12f))
                                .clickable {
                                    if (hasSavedLogin) {
                                        dispatch(AppAction.LogoutServer(server))
                                    } else {
                                        if (!isSelected) dispatch(AppAction.SelectServer(server))
                                        onDismiss()
                                        onLogin()
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (hasSavedLogin) "退出" else "登录",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = btnColor,
                            )
                        }
                    }
                }
            }
        }
    }
    if (showEditor) CustomServerDialog(editing, { showEditor = false }) { server ->
        val original = editing
        if (original == null) {
            dispatch(AppAction.AddServer(server))
            dispatch(AppAction.SelectServer(server))
        } else dispatch(AppAction.UpdateServer(original.id, server))
        showEditor = false
        onDismiss()
    }
    deleting?.let { server ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.s_a3ea3c17b401bd2f)) },
            text = { Text(server.name) },
            confirmButton = {
                TextButton(onClick = { dispatch(AppAction.DeleteServer(server.id)); deleting = null }, modifier = Modifier.testTag("confirm-delete-server")) {
                    Text(stringResource(R.string.s_2f9daa828907b93f))
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
        )
    }
}

@Composable
private fun CustomServerDialog(existing: ServerProfile?, onDismiss: () -> Unit, onSave: (ServerProfile) -> Unit) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var host by remember(existing?.id) { mutableStateOf(existing?.udpHost.orEmpty()) }
    var api by remember(existing?.id) { mutableStateOf(existing?.apiUrl ?: "https://") }
    var port by remember(existing?.id) { mutableStateOf(existing?.udpPort?.toString() ?: "60050") }
    val candidate = customServer(existing?.id, name, host, port, api)
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(stringResource(R.string.s_bfe3d5bf31f686a7)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.s_c2b85176ed3ac81e)) }, modifier = Modifier.testTag("server-name-input"))
                OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text(stringResource(R.string.s_b78682facce26821)) }, modifier = Modifier.testTag("server-host-input"), singleLine = true)
                OutlinedTextField(value = port, onValueChange = { port = it.filter(Char::isDigit).take(5) }, label = { Text(stringResource(R.string.s_7b320902c1d17ceb)) }, modifier = Modifier.testTag("server-port-input"), singleLine = true)
                OutlinedTextField(value = api, onValueChange = { api = it }, label = { Text(stringResource(R.string.s_b1ae190f85892116)) }, modifier = Modifier.testTag("server-api-input"), singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { candidate?.let(onSave) }, enabled = candidate != null, modifier = Modifier.testTag("save-server")) { Text(stringResource(R.string.s_a3030bf8f16dc63c)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoomPicker(state: AppUiState, dispatch: (AppAction) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val trimmed = query.trim()
    val filtered = remember(state.groups, trimmed) {
        val sorted = state.groups.distinctBy { it.id }.sortedBy { it.id }
        if (trimmed.isEmpty()) sorted
        else sorted.filter {
            it.name.contains(trimmed, ignoreCase = true) || it.id.toString().contains(trimmed)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NrlBackground,
    ) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Text(
                    stringResource(R.string.s_45df2f09e3805fe1),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center),
                )
                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                    if (state.isLoadingGroups) CircularProgressIndicator(Modifier.size(18.dp))
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.s_2cd0f3be8738a86c))
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).testTag("room-picker-search"),
                placeholder = { Text("搜索房间名称或号码") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, null)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
            )
            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (trimmed.isNotEmpty()) "未找到匹配的房间" else stringResource(R.string.s_4cfa8170894bfa8f),
                        color = NrlSecondary,
                        fontSize = 14.sp,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 155.dp),
                    modifier = Modifier.fillMaxWidth().height(480.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    gridItems(filtered, key = { it.id }) { group ->
                        val typeColor = groupColor(group)
                        val isSelected = state.currentGroup?.id == group.id
                        val isSpeaking = (group.id in state.liveSpeakingRoomIds || group.isActive) && group.lastSpeaker.isNotBlank()
                        val shape = RoundedCornerShape(14.dp)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 96.dp)
                                .clip(shape)
                                .background(NrlCard)
                                .background(typeColor.copy(alpha = if (group.onlineCount > 0) 0.22f else 0.12f))
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = if (isSelected) NrlBlue else Color.Transparent,
                                    shape = shape,
                                )
                                .clickable(enabled = !isSelected) {
                                    dispatch(AppAction.JoinGroup(group))
                                    onDismiss()
                                }
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(groupTypeIcon(group), contentDescription = null, tint = typeColor, modifier = Modifier.size(16.dp))
                                Text(
                                    "#${group.id}",
                                    fontSize = 11.sp,
                                    color = NrlSecondary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f),
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Box(
                                        Modifier.size(5.dp).clip(CircleShape)
                                            .background(if (group.onlineCount > 0) NrlGreen else NrlSecondary.copy(alpha = 0.5f)),
                                    )
                                    Text(
                                        "${group.onlineCount}/${group.deviceCount}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = NrlSecondary,
                                    )
                                }
                            }
                            Text(
                                group.name.ifBlank { "房间 ${group.id}" },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (isSpeaking) {
                                Text(
                                    group.lastSpeaker,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = NrlRed,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Text(
                                    if (isSelected) "当前房间" else groupTypeName(group.type),
                                    fontSize = 11.sp,
                                    color = if (isSelected) NrlBlue else NrlSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
