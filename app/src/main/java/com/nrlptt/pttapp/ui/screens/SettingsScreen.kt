package com.nrlptt.pttapp.ui.screens

import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import com.nrlptt.pttapp.platform.push.BluetoothPttController
import com.nrlptt.pttapp.platform.push.HyteraPdcController
import com.nrlptt.pttapp.platform.push.HyteraPdcDisplayStyle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import com.nrlptt.pttapp.R
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppThemeMode
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.AudioCodec
import com.nrlptt.pttapp.model.DmrConfiguration
import com.nrlptt.pttapp.model.DmrNetworkType
import com.nrlptt.pttapp.model.DmrTalkgroup
import com.nrlptt.pttapp.model.HyteraPdcKey
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.PttKeyBinding
import com.nrlptt.pttapp.model.ShortcutAction
import com.nrlptt.pttapp.model.ShortcutPressType
import com.nrlptt.pttapp.model.ShortcutTrigger
import com.nrlptt.pttapp.model.VoiceStyle
import com.nrlptt.pttapp.ui.components.PttEffectPicker
import com.nrlptt.pttapp.ui.components.SpectrumStylePicker
import com.nrlptt.pttapp.ui.components.pttEffectName
import com.nrlptt.pttapp.ui.components.spectrumStyleName
import com.nrlptt.pttapp.ui.components.NrlCard
import com.nrlptt.pttapp.ui.theme.NrlBackground
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlBorder
import com.nrlptt.pttapp.ui.theme.NrlCard as NrlCardColor
import com.nrlptt.pttapp.ui.theme.NrlElevated
import com.nrlptt.pttapp.ui.theme.NrlGreen
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlPurple
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlTeal
import com.nrlptt.pttapp.ui.theme.NrlText

@Composable
fun SettingsScreen(
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    onExitApp: () -> Unit = {},
    selectedRoute: String? = null,
    onOpen: (String) -> Unit,
) {
    var clearHistory by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    val (appVersionName, _) = rememberAppVersion()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingsSection(stringResource(R.string.s_296c632ec857a0ba)) {
            SettingsRow(Icons.Rounded.Tune, NrlBlue, stringResource(R.string.s_8fc19e0448724e61), stringResource(R.string.s_a44337a782699738), selected = selectedRoute == "audio") { onOpen("audio") }
            SettingsRow(
                Icons.Rounded.Mic, NrlBlue, stringResource(R.string.software_ptt), stringResource(R.string.software_ptt_visibility),
                trailing = { Switch(checked = state.softwarePttEnabled, onCheckedChange = { dispatch(AppAction.SetSoftwarePttEnabled(it)) }, modifier = Modifier.testTag("software-ptt-switch")) },
                onClick = { dispatch(AppAction.SetSoftwarePttEnabled(!state.softwarePttEnabled)) },
            )
            val pttBaseSummary = state.pttKeyBinding.bluetoothSummary() ?: when {
                state.pttKeyBinding.keyCode != null -> stringResource(R.string.bound_keycode, state.pttKeyBinding.keyCode ?: 0)
                state.pttKeyBinding.downAction != null -> stringResource(R.string.bound_broadcast, state.pttKeyBinding.downAction ?: "")
                else -> stringResource(R.string.no_ptt_binding)
            }
            val shortcutCount = state.shortcutKeyMap.bindings.size
            val pttCombinedSummary = if (shortcutCount > 0) "$pttBaseSummary · 已绑定 $shortcutCount 个快捷键" else pttBaseSummary
            SettingsRow(
                Icons.Rounded.Radio, NrlOrange, stringResource(R.string.learn_ptt_key),
                pttCombinedSummary,
                selected = selectedRoute == "pttkeys",
                modifier = Modifier.testTag("settings-ptt-key-learning"),
            ) { onOpen("pttkeys") }
            SettingsRow(Icons.Rounded.GraphicEq, NrlOrange, stringResource(R.string.s_4dfcf7d18945c910), stringResource(R.string.s_95d46243fb145e79), selected = selectedRoute == "tailtones") { onOpen("tailtones") }
            SettingsRow(Icons.Rounded.Description, NrlTeal, stringResource(R.string.s_dc8edc3dabc4306d), stringResource(R.string.s_87c33378a2a2d550), selected = selectedRoute == "speech") { onOpen("speech") }
        }
        SettingsSection(stringResource(R.string.s_7af68d7ac6f9605b)) {
            SettingsRow(Icons.Rounded.Headphones, NrlBlue, stringResource(R.string.s_be8c46d8eb367422), stringResource(R.string.s_3fa3b3fd67c8e18d), selected = selectedRoute == "nrl") { onOpen("nrl") }
            SettingsRow(Icons.Rounded.Radio, NrlOrange, stringResource(R.string.s_f7d02bc1306341f9), stringResource(R.string.s_e120c957859aa9f7), selected = selectedRoute == "dmr") { onOpen("dmr") }
            SettingsRow(Icons.Rounded.Radio, NrlTeal, stringResource(R.string.s_d44df5943d2384da), stringResource(R.string.s_dea81dafff72fdc3), selected = selectedRoute == "fmo") { onOpen("fmo") }
        }
        SettingsSection(stringResource(R.string.s_9bb882c6229ac143)) {
            SettingsRow(Icons.Rounded.Description, NrlBlue, stringResource(R.string.s_58a32667af6daf41), stringResource(R.string.s_6051d6ef7e5bb489, state.records.size + state.messages.size), onClick = null)
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Mic, null, tint = NrlRed, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("通话录音", fontSize = 15.sp, color = NrlText)
                        Text("开启后保存本地语音录音；关闭后仅保留文字通联记录", color = NrlSecondary, fontSize = 11.sp)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 36.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NetworkMode.entries.forEach { mode ->
                        val enabled = state.isRecordingEnabled(mode)
                        FilterChip(
                            selected = enabled,
                            onClick = { dispatch(AppAction.SetNetworkRecording(mode, !enabled)) },
                            label = { Text("${mode.label} ${if (enabled) "开" else "关"}", fontSize = 12.sp) },
                            modifier = Modifier.testTag("record-toggle-${mode.name}"),
                        )
                    }
                }
            }
            SettingsRow(Icons.Rounded.Delete, NrlRed, stringResource(R.string.s_52948c76002d847d), stringResource(R.string.s_7b5b16a4a8293d00)) { clearHistory = true }
            SettingsRow(Icons.Rounded.PersonOff, NrlOrange, stringResource(R.string.s_34ee7f42354ead76), if (state.blockedCallsigns.isEmpty()) stringResource(R.string.s_a2b3b12edb751469) else stringResource(R.string.s_2351f9da3179ce30, state.blockedCallsigns.size), selected = selectedRoute == "blocked") { onOpen("blocked") }
        }
        SettingsSection(stringResource(R.string.s_b2d0ea723c82fec8)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(NrlPurple.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.DarkMode, null, tint = NrlPurple, modifier = Modifier.size(18.dp))
                }
                Text("外观主题", fontSize = 15.sp, modifier = Modifier.weight(1f))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(NrlElevated)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf(
                        AppThemeMode.SYSTEM to "自动",
                        AppThemeMode.LIGHT to "浅色",
                        AppThemeMode.DARK to "深色",
                    ).forEach { (mode, label) ->
                        val selected = state.appThemeMode == mode
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (selected) NrlCardColor else Color.Transparent)
                                .clickable { dispatch(AppAction.SetThemeMode(mode)) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) NrlText else NrlSecondary,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(start = 56.dp), color = com.nrlptt.pttapp.ui.theme.NrlDivider)
            SettingsRow(
                Icons.Rounded.Language,
                NrlPurple,
                stringResource(R.string.s_9f6fee1aba17a565),
                com.nrlptt.pttapp.LocaleController.nativeDisplayName(state.appLanguage)
                    ?: stringResource(R.string.s_217cfe7db1e3d10a),
                selected = selectedRoute == "language",
            ) { onOpen("language") }
            SettingsRow(Icons.Rounded.Security, NrlPurple, stringResource(R.string.s_5e005e16af379ce9), selected = selectedRoute == "permissions") { onOpen("permissions") }
            SettingsRow(Icons.Rounded.Help, NrlGreen, stringResource(R.string.s_a57cfcb8428da408), selected = selectedRoute == "help") { onOpen("help") }
            SettingsRow(
                icon = Icons.Rounded.SystemUpdate,
                color = if (state.appUpdate.hasUpdate) NrlOrange else NrlBlue,
                title = stringResource(R.string.settings_check_update),
                subtitle = when {
                    state.appUpdate.isChecking -> stringResource(R.string.settings_checking_update)
                    state.appUpdate.isDownloading -> stringResource(R.string.settings_downloading_update, state.appUpdate.availableRelease?.versionName.orEmpty())
                    state.appUpdate.availableRelease != null -> stringResource(R.string.settings_new_version_found, state.appUpdate.availableRelease.versionName)
                    !state.appUpdate.statusMessage.isNullOrBlank() -> state.appUpdate.statusMessage
                    else -> stringResource(R.string.settings_current_version_footer, appVersionName)
                },
                trailing = {
                    when {
                        state.appUpdate.isChecking -> {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        state.appUpdate.hasUpdate -> {
                            Text(
                                "NEW",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(NrlRed)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                        else -> Icon(Icons.Rounded.ChevronRight, null, tint = NrlSecondary)
                    }
                },
                modifier = Modifier.testTag("settings-check-update"),
                onClick = {
                    if (state.appUpdate.hasUpdate) dispatch(AppAction.OpenUpdateDialog)
                    else dispatch(AppAction.CheckForUpdates(manual = true))
                },
            )
            SettingsRow(
                icon = Icons.Rounded.Update,
                color = NrlTeal,
                title = "启动时自动检查更新",
                subtitle = "检测 GitHub Release 新版本并弹窗提醒",
                trailing = {
                    Switch(
                        checked = state.appUpdate.autoCheckEnabled,
                        onCheckedChange = { dispatch(AppAction.SetAutoCheckUpdates(it)) },
                        modifier = Modifier.testTag("auto-check-update-switch"),
                    )
                },
                onClick = { dispatch(AppAction.SetAutoCheckUpdates(!state.appUpdate.autoCheckEnabled)) },
            )
            SettingsRow(
                icon = Icons.Rounded.Info,
                color = NrlBlue,
                title = stringResource(R.string.s_0e8e4f3783481483),
                subtitle = stringResource(R.string.s_0f50878e665429f5),
                selected = selectedRoute == "about",
                onClick = { onOpen("about") },
            )
            SettingsRow(
                icon = Icons.Rounded.PrivacyTip,
                color = NrlPurple,
                title = stringResource(R.string.s_e464b41fd5c45ba5),
                selected = selectedRoute == "privacy",
                modifier = Modifier.testTag("settings-privacy-row"),
                onClick = { onOpen("privacy") },
            )
            SettingsRow(
                icon = Icons.Rounded.Description,
                color = NrlTeal,
                title = stringResource(R.string.s_4fe66feee9c7718e),
                selected = selectedRoute == "eula",
                modifier = Modifier.testTag("settings-eula-row"),
                onClick = { onOpen("eula") },
            )
        }
        OutlinedButton(
            onClick = { confirmExit = true },
            modifier = Modifier.fillMaxWidth().testTag("settings-exit-app"),
        ) {
            Text(stringResource(R.string.exit_app), color = NrlRed)
        }
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.settings_version_footer, appVersionName), color = NrlSecondary, fontSize = 12.sp)
            Text(stringResource(R.string.s_5d2317072bb096f1), color = NrlSecondary, fontSize = 10.sp)
        }
    }
    if (clearHistory) {
        var selected by remember { mutableStateOf<NetworkMode?>(null) }
        AlertDialog(
            onDismissRequest = { clearHistory = false }, title = { Text(stringResource(R.string.s_52948c76002d847d)) },
            text = {
                Column {
                    Text(stringResource(R.string.s_848d0f9f49a86ea4))
                    Row(Modifier.padding(top = 12.dp)) {
                        FilterChip(selected = selected == null, onClick = { selected = null }, label = { Text(stringResource(R.string.s_5c55a67935af8f45)) })
                        NetworkMode.entries.forEach { mode ->
                            FilterChip(selected = selected == mode, onClick = { selected = mode }, label = { Text(mode.label) }, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dispatch(AppAction.ClearHistory(selected)); clearHistory = false }) { Text(stringResource(R.string.s_bce2377283c2455a), color = NrlRed) } },
            dismissButton = { TextButton(onClick = { clearHistory = false }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
        )
    }
    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text(stringResource(R.string.exit_app_confirm_title)) },
            text = { Text(stringResource(R.string.exit_app_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmExit = false
                    onExitApp()
                }) {
                    Text(stringResource(R.string.exit_app), color = NrlRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmExit = false }) {
                    Text(stringResource(R.string.s_2cd0f3be8738a86c))
                }
            },
        )
    }
}

@Composable
fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, color = NrlSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 7.dp))
        NrlCard { Column { content() } }
    }
}

@Composable
fun SettingsRow(
    icon: ImageVector,
    color: Color,
    title: String,
    subtitle: String? = null,
    selected: Boolean = false,
    trailing: @Composable () -> Unit = { Icon(Icons.Rounded.ChevronRight, null, tint = if (selected) NrlBlue else NrlSecondary) },
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (selected) Modifier.background(NrlBlue.copy(alpha = 0.11f)) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = if (selected) NrlBlue else NrlText)
            if (subtitle != null) Text(subtitle, color = NrlSecondary, fontSize = 11.sp)
        }
        trailing()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDetailScreen(
    route: String,
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    onOpen: (String) -> Unit = {},
    topBarWindowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    onBack: () -> Unit,
) {
    val title = when (route) {
        "audio" -> stringResource(R.string.s_8fc19e0448724e61); "pttkeys" -> stringResource(R.string.learn_ptt_key); "nrl" -> stringResource(R.string.s_be8c46d8eb367422); "dmr" -> stringResource(R.string.s_f7d02bc1306341f9); "fmo" -> stringResource(R.string.s_d44df5943d2384da)
        "my_devices" -> "我的设备"
        "local_devices" -> "局域网设备管理"
        "all_devices", "devices" -> stringResource(R.string.device_management)
        "admin_nodes" -> stringResource(R.string.node_management)
        "admin_users" -> stringResource(R.string.user_management)
        "admin_registrations" -> stringResource(R.string.registration_management)
        "admin" -> stringResource(R.string.admin_management)
        "profile" -> stringResource(R.string.profile_settings)
        "blocked" -> stringResource(R.string.s_34ee7f42354ead76); "permissions" -> stringResource(R.string.s_5e005e16af379ce9); "help" -> stringResource(R.string.s_a57cfcb8428da408); "about" -> stringResource(R.string.s_0e8e4f3783481483)
        "privacy" -> stringResource(R.string.s_e464b41fd5c45ba5); "eula" -> stringResource(R.string.s_4fe66feee9c7718e); else -> stringResource(R.string.s_df3d58c7d84b85f2)
    }
    Column(Modifier.fillMaxSize().background(NrlBackground)) {
        CenterAlignedTopAppBar(
            title = { Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = NrlText) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.s_df53bb702b615c68), tint = NrlText) } },
            windowInsets = topBarWindowInsets,
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                containerColor = NrlBackground,
                titleContentColor = NrlText,
                navigationIconContentColor = NrlText,
            ),
        )
        when (route) {
            "audio" -> AudioSettings(state, dispatch)
            "pttkeys" -> PttKeySettings(state, dispatch)
            "nrl" -> NrlSettings(state, dispatch, onOpen)
            "dmr" -> DmrSettings(state, dispatch)
            "fmo" -> FmoSettings(state, dispatch)
            "my_devices" -> NrlDeviceListScreen(state, DeviceListScope.MY_DEVICES, dispatch)
            "local_devices" -> LocalDevicesScreen(state, dispatch)
            "all_devices" -> NrlDeviceListScreen(state, DeviceListScope.ALL_DEVICES, dispatch)
            "devices" -> DeviceManagementScreen(state, dispatch)
            "admin_nodes" -> AdminNodesScreen(state, dispatch)
            "admin_users" -> AdminUsersScreen(state, dispatch)
            "admin_registrations" -> AdminRegistrationsScreen(state, dispatch)
            "admin" -> AdminManagementScreen(state, dispatch)
            "profile" -> ProfileScreen(state, dispatch)
            "blocked" -> BlockedUsers(state, dispatch)
            "permissions" -> PermissionSettingsScreen()
            "help" -> HelpInfo()
            "about" -> AboutInfo(state, dispatch)
            "privacy" -> PrivacyPolicyScreen()
            "eula" -> EulaScreen()
        }
    }
}

@Composable
private fun PttKeySettings(state: AppUiState, dispatch: (AppAction) -> Unit) {
    val context = LocalContext.current
    val hyteraPdc = remember(context) { HyteraPdcController.getInstance(context) }
    val pdcStatus by hyteraPdc.status.collectAsState()
    val bluetoothPtt = remember(context) { BluetoothPttController.getInstance(context) }
    val btPttStatus by bluetoothPtt.status.collectAsState()
    val pttStore = remember(context) { com.nrlptt.pttapp.platform.push.PttKeyBindingStore(context) }
    var btHfpAutoRelease by remember { mutableStateOf(pttStore.isBtHfpAutoReleaseEnabled()) }
    var btHfpSilenceMs by remember { mutableStateOf(pttStore.btHfpSilenceReleaseMs()) }
    var showManual by remember { mutableStateOf(false) }
    var manualCode by remember { mutableStateOf("") }
    var pdcTopPickerAction by remember { mutableStateOf<ShortcutAction?>(null) }
    var showPdcDisplayStylePicker by remember { mutableStateOf(false) }
    var manualShortcutAction by remember { mutableStateOf<ShortcutAction?>(null) }
    var manualShortcutCode by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (pdcStatus.supported) {
            SettingsSection("海能达 PDC680 / PDC690 硬件联动") {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = when {
                            pdcStatus.pttInterceptedByThirdParty -> "物理 PTT 已接管（按机身 PTT 可直接发射，不弹出窄带窗口）"
                            pdcStatus.serviceBound -> "已连接系统对讲服务（当前 PTT 归属窄带，请在系统“对讲设置 -> 第三方宽带应用”开启或按切换键切至宽带）"
                            else -> "正在连接海能达对讲服务（com.dream.call）..."
                        },
                        color = if (pdcStatus.pttInterceptedByThirdParty) NrlGreen else NrlOrange,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "音量旋钮切频道：宽带连接状态下按下音量旋钮再旋转，可切换 NRL 房间 / DMR TG 组 / FMO 已验证可连接服务器。",
                        color = NrlSecondary,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "顶部点阵屏与主屏卡片已联动；DSP 物理键直连：${if (pdcStatus.dspKeyConnected) "已连接（无需额外配置即可响应顶部键、侧键、P1–P3、前面板键）" else "待连接（支持顶部键与第三方自定义广播）"}。",
                        color = if (pdcStatus.dspKeyConnected) NrlGreen else NrlSecondary,
                        fontSize = 11.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("系统屏守候显示样式", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "${pdcStatus.displayStyle.label}（${pdcStatus.displayStyle.description}）",
                                color = NrlSecondary,
                                fontSize = 11.sp,
                            )
                        }
                        TextButton(onClick = { showPdcDisplayStylePicker = true }) {
                            Text("调整样式")
                        }
                    }
                }
            }
        }
        if (showPdcDisplayStylePicker) {
            AlertDialog(
                onDismissRequest = { showPdcDisplayStylePicker = false },
                title = { Text("海能达系统屏显示样式", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "说明：海能达系统自带屏（顶部小屏/内置卡）由固件固定为单行显示，仅支持调整单行文本精简度；如需多行分层显示与大号 DMR 来话 TG 组，请在桌面长按添加本 App 的「NRL」小组件。",
                            color = NrlSecondary,
                            fontSize = 11.sp,
                        )
                        HyteraPdcDisplayStyle.entries.forEach { style ->
                            val selected = pdcStatus.displayStyle == style
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) NrlBlue.copy(alpha = 0.12f) else Color.Transparent)
                                    .clickable {
                                        hyteraPdc.setDisplayStyle(style)
                                        showPdcDisplayStylePicker = false
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (selected) "${style.label} ✓" else style.label,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) NrlBlue else NrlText,
                                    )
                                    Text(style.description, color = NrlSecondary, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showPdcDisplayStylePicker = false }) { Text("关闭") }
                },
            )
        }
        SettingsSection(stringResource(R.string.learn_ptt_key)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { dispatch(if (state.isLearningPttKey) AppAction.CancelPttKeyLearning else AppAction.StartPttKeyLearning) },
                        modifier = Modifier.testTag("learn-ptt-key"),
                    ) {
                        Text(stringResource(if (state.isLearningPttKey && !state.isLearningBluetoothDirect) R.string.cancel_learning else R.string.learn_ptt_key))
                    }
                    TextButton(
                        onClick = {
                            dispatch(
                                if (state.isLearningBluetoothDirect) AppAction.CancelPttKeyLearning
                                else AppAction.StartBluetoothDirectPttLearning,
                            )
                        },
                        modifier = Modifier.testTag("learn-bt-direct-ptt-key"),
                    ) {
                        Text(if (state.isLearningBluetoothDirect) "取消探测" else "探测蓝牙 SPP/BLE/HFP")
                    }
                }
                if (state.isLearningPttKey) {
                    Text(
                        if (state.isLearningBluetoothDirect) {
                            "已跳过媒体键（87/88），请按下并松开蓝牙手咪 PTT，单独探测 SPP 串口 / BLE / HFP AT 通道"
                        } else {
                            "请按下机身或蓝牙手咪 PTT 按键（同时监听按键/广播、蓝牙媒体键、HFP AT、串口 SPP 与 BLE 低功耗手咪）"
                        },
                        color = NrlOrange,
                        fontSize = 12.sp,
                    )
                    if (btPttStatus.missingBluetoothPermission) {
                        Text(
                            "未授予“附近设备”蓝牙权限，无法监听蓝牙串口 SPP / BLE 手咪，请允许蓝牙权限后重试。",
                            color = NrlRed,
                            fontSize = 11.sp,
                        )
                    } else {
                        val btDevices = (btPttStatus.connectedSppDevices + btPttStatus.connectedBleDevices).distinct()
                        val btDesc = when {
                            btDevices.isNotEmpty() -> "已连上蓝牙通道：${btDevices.joinToString("、")}"
                            btPttStatus.probeSummary.isNotBlank() -> btPttStatus.probeSummary
                            else -> "正在监听蓝牙媒体键 / HFP AT / 已配对 SPP 与 BLE 手咪..."
                        }
                        Text(btDesc, color = NrlSecondary, fontSize = 11.sp)
                    }
                }
                val connectedNative = buildList {
                    btPttStatus.connectedSppDevices.forEach { add("SPP: $it") }
                    btPttStatus.connectedBleDevices.forEach { add("BLE: $it") }
                }
                if (connectedNative.isNotEmpty()) {
                    Text(
                        "已连上蓝牙原生通道（HFP 下支持精准松手）：${connectedNative.joinToString("、")}",
                        color = NrlGreen,
                        fontSize = 11.sp,
                    )
                }
                if (btPttStatus.lastEventSummary.isNotBlank()) {
                    Text(
                        "最近蓝牙信号：${btPttStatus.lastEventSummary}",
                        color = NrlBlue,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { showManual = !showManual }) { Text(stringResource(R.string.manual_ptt_keycode)) }
                    if (state.pttKeyBinding.isBound) {
                        TextButton(onClick = { dispatch(AppAction.ClearPttKeyBinding) }) { Text(stringResource(R.string.clear_ptt_binding)) }
                    }
                }
                if (showManual) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = manualCode, onValueChange = { manualCode = it.filter(Char::isDigit).take(5) },
                            modifier = Modifier.weight(1f).testTag("manual-ptt-keycode-input"), singleLine = true)
                        TextButton(onClick = {
                            PttKeyBinding.fromManualKeyCode(manualCode)?.let { binding ->
                                dispatch(AppAction.CapturePttKey(binding))
                                showManual = false
                            }
                        }) { Text(stringResource(R.string.save_ptt_keycode)) }
                    }
                }
                Text(
                    state.pttKeyBinding.bluetoothSummary() ?: when {
                        state.pttKeyBinding.keyCode != null -> stringResource(R.string.bound_keycode, state.pttKeyBinding.keyCode ?: 0)
                        state.pttKeyBinding.downAction != null -> stringResource(R.string.bound_broadcast, state.pttKeyBinding.downAction ?: "")
                        else -> stringResource(R.string.no_ptt_binding)
                    },
                    color = NrlSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SettingsSection("常用功能按键映射（快捷键学习）") {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (pdcStatus.supported) {
                        "可为常用功能直接选择或学习 PDC680 / PDC690 物理键（顶部键、侧键 SK1–SK3、P1–P3、前面板 P1/P2 及音量/蓝环键），也支持普通物理键与系统广播。PDC 物理键与广播键支持后台/锁屏触发，普通按键在前台生效。"
                    } else {
                        "可为常用功能学习机身侧键、音量键、三防机自定义键或蓝牙键盘按键。系统广播键支持后台触发，普通物理键在应用前台生效。"
                    },
                    color = NrlSecondary,
                    fontSize = 11.sp,
                )
                ShortcutAction.entries.forEachIndexed { index, action ->
                    if (index > 0) HorizontalDivider(color = NrlBorder)
                    val bound = state.shortcutKeyMap[action]
                    val isLearningThis = state.learningShortcutAction == action
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(action.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text(action.description, color = NrlSecondary, fontSize = 11.sp)
                            }
                            TextButton(
                                onClick = {
                                    dispatch(
                                        if (isLearningThis) AppAction.CancelShortcutKeyLearning
                                        else AppAction.StartShortcutKeyLearning(action),
                                    )
                                },
                                modifier = Modifier.testTag("learn-shortcut-${action.name}"),
                            ) {
                                Text(if (isLearningThis) "取消学习" else "学习按键")
                            }
                        }
                        if (isLearningThis) {
                            Text(
                                if (pdcStatus.supported) {
                                    "等待按键：请按下 PDC 顶部键、侧键 SK1–SK3、P1–P3、前面板 P1/P2，或任意物理键..."
                                } else {
                                    "等待按键：请按下要绑定的物理按键或侧键..."
                                },
                                color = NrlOrange,
                                fontSize = 11.sp,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = when {
                                    bound == null -> "当前：未绑定"
                                    bound.worksInBackground -> "已绑定：${bound.displaySummary()}（支持后台）"
                                    else -> "已绑定：${bound.displaySummary()}（前台生效）"
                                },
                                color = if (bound != null) NrlGreen else NrlSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (pdcStatus.supported) {
                                TextButton(onClick = { pdcTopPickerAction = action }) {
                                    Text("PDC按键", fontSize = 11.sp)
                                }
                            }
                            TextButton(
                                onClick = {
                                    manualShortcutAction = action
                                    manualShortcutCode = bound?.keyCode?.toString().orEmpty()
                                },
                            ) {
                                Text("键码", fontSize = 11.sp)
                            }
                            if (bound != null) {
                                TextButton(onClick = { dispatch(AppAction.ClearShortcutKey(action)) }) {
                                    Text("清除", color = NrlRed, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                if (!state.shortcutKeyMap.isEmpty) {
                    HorizontalDivider(color = NrlBorder)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { dispatch(AppAction.ClearAllShortcutKeys) }) {
                            Text("清除全部快捷键", color = NrlRed)
                        }
                    }
                }
            }
        }
        pdcTopPickerAction?.let { targetAction ->
            AlertDialog(
                onDismissRequest = { pdcTopPickerAction = null },
                title = { Text("为「${targetAction.label}」选择 PDC 物理键", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "已直连海能达 DSP 硬件键服务（后台/锁屏均可触发），若部分系统默认功能仍同时响应，可在系统「按键设置」中将对应按键设为「无」或「第三方自定义」。",
                            color = NrlSecondary,
                            fontSize = 11.sp,
                        )
                        HyteraPdcKey.entries.forEachIndexed { keyIdx, pdcKey ->
                            if (keyIdx > 0) HorizontalDivider(color = NrlBorder)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(pdcKey.label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(pdcKey.subtitle, color = NrlSecondary, fontSize = 10.sp)
                                val pressTypes = if (pdcKey.supportsDouble) {
                                    listOf(ShortcutPressType.SHORT, ShortcutPressType.LONG, ShortcutPressType.DOUBLE)
                                } else {
                                    listOf(ShortcutPressType.SHORT, ShortcutPressType.LONG)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    pressTypes.forEach { pressType ->
                                        val option = pdcKey.triggerFor(pressType)
                                        val existingAction = state.shortcutKeyMap.actionForTrigger(option)
                                        val isCurrent = existingAction == targetAction
                                        val chipLabel = when {
                                            isCurrent -> "${pressType.label} ✓"
                                            existingAction != null -> "${pressType.label}·已占"
                                            else -> pressType.label
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                dispatch(AppAction.BindShortcutKey(targetAction, option))
                                                pdcTopPickerAction = null
                                            },
                                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                chipLabel,
                                                fontSize = 11.sp,
                                                color = if (isCurrent) NrlGreen else NrlText,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { pdcTopPickerAction = null }) { Text("关闭") }
                },
            )
        }
        manualShortcutAction?.let { targetAction ->
            val parsedTrigger = ShortcutTrigger.fromManualKeyCode(manualShortcutCode)
            val conflictsPtt = parsedTrigger?.conflictsWithPtt(state.pttKeyBinding) == true
            AlertDialog(
                onDismissRequest = { manualShortcutAction = null },
                title = { Text("为「${targetAction.label}」输入 KeyCode", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("请输入 Android KeyEvent 键码（1–65535），例如音量上 24、音量下 25、相机键 27。", color = NrlSecondary, fontSize = 11.sp)
                        OutlinedTextField(
                            value = manualShortcutCode,
                            onValueChange = { manualShortcutCode = it.filter(Char::isDigit).take(5) },
                            label = { Text("KeyCode") },
                            singleLine = true,
                            isError = conflictsPtt,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (conflictsPtt) {
                            Text("该键码已绑定为 PTT 键，请先清除 PTT 绑定或换用其他键码。", color = NrlRed, fontSize = 11.sp)
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            parsedTrigger?.let { trigger ->
                                dispatch(AppAction.BindShortcutKey(targetAction, trigger))
                                manualShortcutAction = null
                            }
                        },
                        enabled = parsedTrigger != null && !conflictsPtt,
                    ) { Text("保存") }
                },
                dismissButton = {
                    TextButton(onClick = { manualShortcutAction = null }) { Text("取消") }
                },
            )
        }
        val blePermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            if (grants.values.all { it }) {
                bluetoothPtt.startBleDeviceScan()
            }
        }
        SettingsSection("BLE 低功耗蓝牙手咪 / PTT 按键直连") {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "兼容 PTT-Z、ELET-PTT、BTctr、海能达 POA47 及各类 BLE 无线手咪/指环按键；直连 BLE 通道不受 HFP 通话模式干扰，松手即停。",
                    color = NrlSecondary,
                    fontSize = 11.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (btPttStatus.bleScanning) {
                                bluetoothPtt.stopBleDeviceScan()
                            } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                blePermLauncher.launch(
                                    arrayOf(
                                        android.Manifest.permission.BLUETOOTH_CONNECT,
                                        android.Manifest.permission.BLUETOOTH_SCAN,
                                    ),
                                )
                            } else {
                                bluetoothPtt.startBleDeviceScan()
                            }
                        },
                    ) {
                        Text(if (btPttStatus.bleScanning) "停止扫描 BLE" else "扫描并选择 BLE 手咪")
                    }
                }
                if (btPttStatus.bleScanning) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (btPttStatus.discoveredBleDevices.isNotEmpty()) {
                    btPttStatus.discoveredBleDevices.forEach { dev ->
                        val isBoundDev = state.pttKeyBinding.btDeviceAddress.equals(dev.address, ignoreCase = true)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { bluetoothPtt.connectAndBindBleDevice(dev.address, dev.name) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = if (dev.likelyPtt) "${dev.name}（推荐）" else dev.name,
                                    fontSize = 13.sp,
                                    fontWeight = if (dev.likelyPtt || isBoundDev) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isBoundDev) NrlGreen else Color.Unspecified,
                                )
                                Text(
                                    text = "${dev.address}  ·  ${dev.rssi} dBm",
                                    color = NrlSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                            Text(
                                text = if (isBoundDev) "已绑定" else "连接",
                                color = if (isBoundDev) NrlGreen else NrlBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
        SettingsSection("蓝牙 HFP 发射自动松开") {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("讲话结束静音自动松开 PTT（实验兜底）", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "默认关闭。仅针对无 SPP / BLE / HFP AT 通道且在 HFP 下硬件屏蔽松开键的纯媒体键（如 87/88）耳机；常规手咪请直接走原生按键松开。",
                            color = NrlSecondary,
                            fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = btHfpAutoRelease,
                        onCheckedChange = { enabled ->
                            btHfpAutoRelease = enabled
                            pttStore.setBtHfpAutoReleaseEnabled(enabled)
                        },
                    )
                }
                if (btHfpAutoRelease) {
                    Text("静音松开延迟", color = NrlSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(1_000L to "1.0秒", 1_500L to "1.5秒", 2_000L to "2.0秒", 3_000L to "3.0秒").forEach { (ms, label) ->
                            FilterChip(
                                selected = btHfpSilenceMs == ms,
                                onClick = {
                                    btHfpSilenceMs = ms
                                    pttStore.setBtHfpSilenceReleaseMs(ms)
                                },
                                label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                            )
                        }
                    }
                }
            }
        }
        val diagLines by com.nrlptt.pttapp.platform.push.BluetoothPttDiagLog.lines.collectAsState()
        val appInstance = remember(context) { context.applicationContext as? com.nrlptt.pttapp.NrlApplication }
        val diagHeader = remember(diagLines.size, state.pttKeyBinding, btPttStatus, pdcStatus) {
            val routeSnap = runCatching { appInstance?.audioRoutes?.diagnosticSnapshot() }.getOrNull().orEmpty()
            buildString {
                appendLine("设备: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} | Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
                appendLine("音频: $routeSnap")
                appendLine("绑定: ${state.pttKeyBinding.bluetoothSummary() ?: "key=${state.pttKeyBinding.keyCode}/${state.pttKeyBinding.releaseKeyCode}"}")
                appendLine("蓝牙: ms=${btPttStatus.mediaSessionActive} spp=${btPttStatus.connectedSppDevices} ble=${btPttStatus.connectedBleDevices}")
                if (pdcStatus.supported) {
                    appendLine("PDC: bound=${pdcStatus.serviceBound} reg=${pdcStatus.registered} dspKey=${pdcStatus.dspKeyConnected} inCall=${pdcStatus.inCall} suppressPoc=${hyteraPdc.suppressPocAudioStatus}")
                }
            }.trim()
        }
        SettingsSection("蓝牙 PTT 调试日志") {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "请先回到对讲界面按住蓝牙手咪 PTT 讲话并松开，再回到此处点击“复制日志”发给开发者定位。",
                    color = NrlSecondary,
                    fontSize = 11.sp,
                )
                Text(
                    text = diagHeader,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = NrlBlue,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = {
                            val full = com.nrlptt.pttapp.platform.push.BluetoothPttDiagLog.exportText(diagHeader)
                            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("bt-ptt-log", full))
                            android.widget.Toast.makeText(context, "已复制蓝牙调试日志（${diagLines.size} 条）", android.widget.Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Text("复制日志 (${diagLines.size})")
                    }
                    TextButton(
                        onClick = { com.nrlptt.pttapp.platform.push.BluetoothPttDiagLog.clear() },
                    ) {
                        Text("清空")
                    }
                }
                if (diagLines.isNotEmpty()) {
                    val preview = diagLines.takeLast(30).joinToString("\n")
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.08f))
                            .padding(8.dp),
                    ) {
                        Text(
                            text = preview,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                        )
                    }
                } else {
                    Text("暂无日志，请操作蓝牙手咪 PTT 后查看。", color = NrlSecondary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun AudioSettings(state: AppUiState, dispatch: (AppAction) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            SettingsSection(stringResource(R.string.s_b941fdac77c25c72)) {
                VolumeRow(stringResource(R.string.s_c4f385ac4fea32f8), state.speakerVolume) { dispatch(AppAction.SetSpeakerVolume(it)) }
                VolumeRow(stringResource(R.string.s_b67949e3ae79944c), state.microphoneVolume) { dispatch(AppAction.SetMicrophoneVolume(it)) }
                SettingsRow(Icons.Rounded.Speaker, NrlBlue, stringResource(R.string.s_c6b456b9e40a98e8), stringResource(R.string.s_1554bb88b0db8208), onClick = null)
            }
        }
        item {
            SettingsSection(stringResource(R.string.s_536f0acc08cc3e47)) {
                SettingsRow(Icons.Rounded.Mic, NrlBlue, stringResource(R.string.s_3dd745709ce09f22), if (state.speechRecognition) stringResource(R.string.s_849a5f3c61b914ce) else stringResource(R.string.s_3fd47edce45b3603), trailing = {
                    Switch(checked = state.speechRecognition, onCheckedChange = { dispatch(AppAction.SetSpeechRecognition(it)) })
                }) { dispatch(AppAction.SetSpeechRecognition(!state.speechRecognition)) }
            }
        }
    }
}

@Composable
private fun VolumeRow(label: String, value: Float, onChange: (Float) -> Unit) {
    Column(Modifier.padding(14.dp)) {
        Row { Text(label, modifier = Modifier.weight(1f)); Text("${(value * 100).toInt()}%", color = NrlSecondary) }
        Slider(value = value, onValueChange = onChange)
    }
}

@Composable
private fun NrlSettings(state: AppUiState, dispatch: (AppAction) -> Unit, onOpen: (String) -> Unit) {
    var showEffectPicker by remember { mutableStateOf(false) }
    var showSpectrumPicker by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            val codecLocked = state.isTransmitting || state.currentGroup?.isConference == true || state.currentGroup?.isSfu == true
            SettingsSection(stringResource(R.string.s_c3a1a6bca0801188)) {
                SettingsRow(Icons.Rounded.Radio, NrlPurple, stringResource(R.string.s_50f91f016c847062), if (state.txCodec == AudioCodec.OPUS) stringResource(R.string.s_ae2e6e33a00963a4) else stringResource(R.string.s_bb6c3d7b50d0124b), trailing = {
                    Switch(checked = state.txCodec == AudioCodec.OPUS, enabled = !codecLocked, onCheckedChange = { dispatch(AppAction.SetCodec(if (it) AudioCodec.OPUS else AudioCodec.G711)) })
                }, onClick = if (codecLocked) null else {
                    { dispatch(AppAction.SetCodec(if (state.txCodec == AudioCodec.OPUS) AudioCodec.G711 else AudioCodec.OPUS)) }
                })
                SettingsRow(
                    Icons.Rounded.Mic,
                    if (state.isRecordingEnabled(NetworkMode.NRL)) NrlRed else NrlSecondary,
                    "NRL 通话录音",
                    if (state.isRecordingEnabled(NetworkMode.NRL)) "已开启：保存本地语音录音，可点击回放" else "已关闭：仅记录文字通联信息，不保存音频",
                    trailing = {
                        Switch(
                            checked = state.isRecordingEnabled(NetworkMode.NRL),
                            onCheckedChange = { dispatch(AppAction.SetNetworkRecording(NetworkMode.NRL, it)) },
                        )
                    },
                    onClick = { dispatch(AppAction.SetNetworkRecording(NetworkMode.NRL, !state.isRecordingEnabled(NetworkMode.NRL))) },
                )
                SettingsRow(
                    Icons.Rounded.Description,
                    if (state.speechRecognition) NrlBlue else NrlSecondary,
                    "语音识别（实时字幕）",
                    if (state.speechRecognition) "已开启：接收语音时显示实时字幕" else "关闭：不进行语音识别",
                    trailing = {
                        Switch(checked = state.speechRecognition, onCheckedChange = { dispatch(AppAction.SetSpeechRecognition(it)) })
                    },
                    onClick = { dispatch(AppAction.SetSpeechRecognition(!state.speechRecognition)) },
                )
                SettingsRow(Icons.Rounded.Headphones, NrlTeal, stringResource(R.string.s_d99aa0d1de40138c), if (state.voiceStyle == VoiceStyle.RADIO) stringResource(R.string.s_259222ff5c2c39b3) else stringResource(R.string.s_4f030f2b499c762c)) {
                    dispatch(AppAction.ToggleVoiceStyle)
                }
                SettingsRow(Icons.Rounded.GraphicEq, NrlGreen, stringResource(R.string.s_5d2a92f78308c204), pttEffectName(state.pttEffect), modifier = Modifier.testTag("ptt-effect-settings")) { showEffectPicker = true }
                SettingsRow(Icons.Rounded.Radio, NrlOrange, stringResource(R.string.s_37ac6efb542f417f), spectrumStyleName(state.spectrumStyle), modifier = Modifier.testTag("spectrum-style-settings")) { showSpectrumPicker = true }
                SettingsRow(
                    Icons.Rounded.Tune,
                    NrlTeal,
                    "会议模式样式",
                    if (state.conferenceTheme == com.nrlptt.pttapp.model.ConferenceTheme.RADIO) "无线电风格" else "现代风格",
                ) {
                    val next = if (state.conferenceTheme == com.nrlptt.pttapp.model.ConferenceTheme.RADIO) {
                        com.nrlptt.pttapp.model.ConferenceTheme.MODERN
                    } else com.nrlptt.pttapp.model.ConferenceTheme.RADIO
                    dispatch(AppAction.SetConferenceTheme(next))
                }
            }
        }
        item {
            SettingsSection("电台控制") {
                SettingsRow(Icons.Rounded.Radio, NrlOrange, "远程电台控制（Icom / Yaesu）", "支持 IC-718 / 7300 / 705 等 CI-V 串口透传及 Yaesu 网关") {
                    dispatch(AppAction.SetRigMode(true))
                }
            }
        }
        item {
            SettingsSection("管理功能") {
                SettingsRow(Icons.Rounded.Tune, NrlTeal, "我的设备", "查看并管理当前账号下的设备") { onOpen("my_devices") }
                SettingsRow(Icons.Rounded.Language, NrlTeal, "局域网设备管理", "mDNS 发现、手工添加、HTTP/UDP 直连") { onOpen("local_devices") }
                SettingsRow(Icons.Rounded.PersonOff, NrlPurple, stringResource(R.string.profile_settings), "呼号、SSID、DMR/MDC ID 与密码") { onOpen("profile") }
                if (state.isLoggedIn && state.isAdmin) {
                    SettingsRow(Icons.Rounded.Tune, NrlOrange, stringResource(R.string.device_management), "管理当前服务器的全部设备") { onOpen("all_devices") }
                    SettingsRow(Icons.Rounded.Language, NrlOrange, stringResource(R.string.node_management), "管理服务器互联节点") { onOpen("admin_nodes") }
                    SettingsRow(Icons.Rounded.Security, NrlBlue, stringResource(R.string.user_management), "管理用户账号、权限") { onOpen("admin_users") }
                    SettingsRow(Icons.Rounded.Description, NrlPurple, stringResource(R.string.registration_management), "审核用户注册申请") { onOpen("admin_registrations") }
                }
            }
        }
        item {
            SettingsSection(stringResource(R.string.s_2181f8e55df2331a)) {
                SettingsRow(Icons.Rounded.Headphones, NrlBlue, state.identity, if (state.isLoggedIn) stringResource(R.string.s_fe88da3ecd0391aa) else if (state.isGuestMode) stringResource(R.string.s_51bd266d1c0e266c) else stringResource(R.string.s_a4d8f9c8f88facb6), onClick = null)
                SettingsRow(Icons.Rounded.Description, NrlTeal, stringResource(R.string.s_e7113338da2069c8), "${state.selectedServer.udpHost}:${state.selectedServer.udpPort}", onClick = null)
                SettingsRow(Icons.Rounded.Description, NrlTeal, stringResource(R.string.s_aefd113a6aa4263a), state.currentGroup?.name ?: stringResource(R.string.s_3d52574ce1500561), onClick = null)
            }
        }
    }
    if (showEffectPicker) PttEffectPicker(state, dispatch) { showEffectPicker = false }
    if (showSpectrumPicker) SpectrumStylePicker(state, dispatch) { showSpectrumPicker = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DmrSettings(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var config by remember { mutableStateOf(state.dmr) }
    var portText by remember { mutableStateOf(state.dmr.port.toString()) }
    var dmrIdText by remember { mutableStateOf(state.dmr.dmrId.takeIf { it > 0 }?.toString() ?: "") }
    var essidText by remember { mutableStateOf(state.dmr.essid.toString()) }
    var colorCodeText by remember { mutableStateOf(state.dmr.colorCode.toString()) }
    var slot1TgText by remember { mutableStateOf(state.dmr.slot1Talkgroup.toString()) }
    var slot2TgText by remember { mutableStateOf(state.dmr.slot2Talkgroup.toString()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingTalkgroup by remember { mutableStateOf<DmrTalkgroup?>(null) }
    var showSavedBanner by remember { mutableStateOf(false) }
    var radioIdSource by remember(state.radioIdSourceUrl) { mutableStateOf(state.radioIdSourceUrl) }

    LaunchedEffect(state.dmr.favoriteTalkgroups, state.dmr.slot1Talkgroup, state.dmr.slot2Talkgroup, state.dmr.slot, state.dmr.dualSlotMonitor) {
        if (config.favoriteTalkgroups != state.dmr.favoriteTalkgroups) {
            config = config.copy(favoriteTalkgroups = state.dmr.favoriteTalkgroups)
        }
        if (config.slot1Talkgroup != state.dmr.slot1Talkgroup) {
            config = config.copy(slot1Talkgroup = state.dmr.slot1Talkgroup, slot1Name = state.dmr.slot1Name)
            slot1TgText = state.dmr.slot1Talkgroup.toString()
        }
        if (config.slot2Talkgroup != state.dmr.slot2Talkgroup) {
            config = config.copy(slot2Talkgroup = state.dmr.slot2Talkgroup, slot2Name = state.dmr.slot2Name)
            slot2TgText = state.dmr.slot2Talkgroup.toString()
        }
    }
    LaunchedEffect(showSavedBanner) {
        if (showSavedBanner) {
            kotlinx.coroutines.delay(1800)
            showSavedBanner = false
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) dispatch(AppAction.ImportRadioId(uri.toString()))
    }

    val favorites = config.favoriteTalkgroups.filter { it.id in 1..0xffffff }

    fun buildNormalizedConfig(): DmrConfiguration {
        val resolvedPort = portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: config.networkType.defaultPort
        val resolvedDmrId = dmrIdText.toIntOrNull()?.coerceIn(0, 0xffffff) ?: 0
        val resolvedEssid = (essidText.toIntOrNull() ?: 0).coerceIn(0, 99)
        val resolvedColor = (colorCodeText.toIntOrNull() ?: 1).coerceIn(0, 15)
        val resolvedTs1 = slot1TgText.toIntOrNull()?.takeIf { it in 1..0xffffff } ?: config.slot1Talkgroup
        val resolvedTs2 = slot2TgText.toIntOrNull()?.takeIf { it in 1..0xffffff } ?: config.slot2Talkgroup
        val resolvedServer = config.server.trim().ifEmpty { config.networkType.defaultServer.ifEmpty { "dmr.nrlptt.com" } }
        return config.copy(
            server = resolvedServer,
            port = resolvedPort,
            dmrId = resolvedDmrId,
            essid = resolvedEssid,
            colorCode = resolvedColor,
            slot1Talkgroup = resolvedTs1,
            slot2Talkgroup = resolvedTs2,
            slot1Name = favorites.firstOrNull { it.id == resolvedTs1 }?.name ?: "",
            slot2Name = favorites.firstOrNull { it.id == resolvedTs2 }?.name ?: "",
            favoriteTalkgroups = favorites,
        )
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
        SettingsSection(stringResource(R.string.dmr_network_type)) {
            FlowRow(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DmrNetworkType.entries.forEach { type ->
                    FilterChip(
                        selected = config.networkType == type,
                        onClick = {
                            val updated = config.withNetworkType(type)
                            config = updated
                            portText = updated.port.toString()
                        },
                        label = { Text(type.displayName) },
                    )
                }
            }
            Text(dmrNetworkHint(config.networkType), color = NrlSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
            if (config.networkType.presetServers.isNotEmpty()) {
                Text(stringResource(R.string.dmr_server_preset), modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp), fontSize = 13.sp)
                FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    config.networkType.presetServers.forEach { host ->
                        FilterChip(selected = config.server == host, onClick = { config = config.copy(server = host) }, label = { Text(host) })
                    }
                }
            }
            ConfigField(stringResource(R.string.s_2388cbc6a486af9f), config.server) { config = config.copy(server = it.trim()) }
            ConfigField(stringResource(R.string.s_e71ac32b544b0ebf), portText, keyboardType = KeyboardType.Number) { raw ->
                val digits = raw.filter(Char::isDigit).take(5)
                portText = digits
                digits.toIntOrNull()?.takeIf { it in 1..65535 }?.let { config = config.copy(port = it) }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.dmr_hotspot_settings)) {
            ConfigField(stringResource(R.string.s_139323f61009f630), config.callsign) { config = config.copy(callsign = it.uppercase().take(10)) }
            ConfigField("DMR ID", dmrIdText, keyboardType = KeyboardType.Number) { raw ->
                val digits = raw.filter(Char::isDigit).take(8)
                dmrIdText = digits
                config = config.copy(dmrId = digits.toIntOrNull() ?: 0)
            }
            ConfigField(stringResource(R.string.s_a621ab606db2a11f), config.password) { config = config.copy(password = it) }
            ConfigField(stringResource(R.string.dmr_essid), essidText, keyboardType = KeyboardType.Number) { raw ->
                val digits = raw.filter(Char::isDigit).take(2)
                essidText = digits
                config = config.copy(essid = (digits.toIntOrNull() ?: 0).coerceIn(0, 99))
            }
            if (config.essid > 0 && dmrIdText.isNotBlank()) {
                Text(
                    "BM 后台显示：$dmrIdText-${"%02d".format(config.essid)}",
                    color = NrlSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                )
            }
            ConfigField(stringResource(R.string.s_ff685830fc1e3e71), colorCodeText, keyboardType = KeyboardType.Number) { raw ->
                val digits = raw.filter(Char::isDigit).take(2)
                colorCodeText = digits
                digits.toIntOrNull()?.let { config = config.copy(colorCode = it.coerceIn(0, 15)) }
            }
            if (config.networkType == DmrNetworkType.XLX) {
                ConfigField(stringResource(R.string.dmr_module), config.module) { config = config.copy(module = it.uppercase().filter(Char::isLetter).take(1)) }
            }
            ConfigField(stringResource(R.string.dmr_bm_options), config.bmOptions) { config = config.copy(bmOptions = it) }
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.s_2e319f4c7af1270b)) {
            SettingsRow(
                Icons.Rounded.Mic,
                if (state.isRecordingEnabled(NetworkMode.DMR)) NrlRed else NrlSecondary,
                "DMR 通话录音",
                if (state.isRecordingEnabled(NetworkMode.DMR)) "已开启：保存本地语音录音，可点击回放" else "已关闭：仅保留文字通联记录，不保存音频",
                trailing = {
                    Switch(
                        checked = state.isRecordingEnabled(NetworkMode.DMR),
                        onCheckedChange = { dispatch(AppAction.SetNetworkRecording(NetworkMode.DMR, it)) },
                    )
                },
                onClick = { dispatch(AppAction.SetNetworkRecording(NetworkMode.DMR, !state.isRecordingEnabled(NetworkMode.DMR))) },
            )
            HorizontalDivider(color = NrlBorder, modifier = Modifier.padding(horizontal = 14.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.dmr_dual_slot), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("同时守听两个时隙的 TG，发射走当前主时隙", color = NrlSecondary, fontSize = 11.sp)
                }
                Switch(checked = config.dualSlotMonitor, onCheckedChange = { config = config.copy(dualSlotMonitor = it) })
            }
            HorizontalDivider(color = NrlBorder, modifier = Modifier.padding(horizontal = 14.dp))
            Text(stringResource(R.string.dmr_active_slot), modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp), fontSize = 12.sp, color = NrlSecondary)
            Row(Modifier.padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2).forEach { slot ->
                    FilterChip(
                        selected = config.slot == slot,
                        onClick = { config = config.withSlot(slot) },
                        label = { Text("时隙 $slot (TS$slot)") },
                    )
                }
            }
            HorizontalDivider(color = NrlBorder, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
            DmrSlotTalkgroupRow(
                slotNumber = 1,
                isActiveSlot = config.slot == 1,
                tgText = slot1TgText,
                favorites = favorites,
                onTgTextChange = { raw ->
                    val digits = raw.filter(Char::isDigit).take(8)
                    slot1TgText = digits
                    digits.toIntOrNull()?.takeIf { it in 1..0xffffff }?.let { id ->
                        config = config.withTalkgroup(1, id)
                    }
                },
                onPickFavorite = { tg ->
                    slot1TgText = tg.id.toString()
                    config = config.withTalkgroup(1, tg.id, tg.name)
                    dispatch(AppAction.SetDmrTalkgroup(1, tg.id, tg.name))
                },
            )
            HorizontalDivider(color = NrlBorder, modifier = Modifier.padding(horizontal = 14.dp))
            DmrSlotTalkgroupRow(
                slotNumber = 2,
                isActiveSlot = config.slot == 2,
                tgText = slot2TgText,
                favorites = favorites,
                onTgTextChange = { raw ->
                    val digits = raw.filter(Char::isDigit).take(8)
                    slot2TgText = digits
                    digits.toIntOrNull()?.takeIf { it in 1..0xffffff }?.let { id ->
                        config = config.withTalkgroup(2, id)
                    }
                },
                onPickFavorite = { tg ->
                    slot2TgText = tg.id.toString()
                    config = config.withTalkgroup(2, tg.id, tg.name)
                    dispatch(AppAction.SetDmrTalkgroup(2, tg.id, tg.name))
                },
            )
            Text(
                "时隙 1 和时隙 2 可分别设置独立的 TG 组；点击右侧箭头可直接从常用 TG 中快速选择。",
                color = NrlSecondary,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "常用 TG 组",
                    color = NrlSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Rounded.AddCircle, "新增常用 TG", tint = NrlBlue, modifier = Modifier.size(22.dp))
                }
            }
            NrlCard {
                if (favorites.isEmpty()) {
                    Text(
                        "暂无常用 TG，点击右上角 + 添加",
                        color = NrlSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    Column {
                        favorites.forEachIndexed { index, talkgroup ->
                            val isTs1 = config.slot1Talkgroup == talkgroup.id
                            val isTs2 = config.slot2Talkgroup == talkgroup.id
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { editingTalkgroup = talkgroup }
                                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        talkgroup.displayName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "TS1",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isTs1) Color.White else NrlBlue,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isTs1) NrlBlue else NrlBlue.copy(alpha = 0.12f))
                                        .clickable {
                                            slot1TgText = talkgroup.id.toString()
                                            config = config.withTalkgroup(1, talkgroup.id, talkgroup.name)
                                            dispatch(AppAction.SetDmrTalkgroup(1, talkgroup.id, talkgroup.name))
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "TS2",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isTs2) Color.White else NrlTeal,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isTs2) NrlTeal else NrlTeal.copy(alpha = 0.12f))
                                        .clickable {
                                            slot2TgText = talkgroup.id.toString()
                                            config = config.withTalkgroup(2, talkgroup.id, talkgroup.name)
                                            dispatch(AppAction.SetDmrTalkgroup(2, talkgroup.id, talkgroup.name))
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                                IconButton(
                                    onClick = { editingTalkgroup = talkgroup },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(Icons.Rounded.Edit, "编辑 TG", tint = NrlSecondary, modifier = Modifier.size(17.dp))
                                }
                                IconButton(
                                    onClick = {
                                        val next = favorites.filterNot { it.id == talkgroup.id }
                                        config = config.withUpdatedFavorites(next)
                                        dispatch(AppAction.SetDmrFavorites(next))
                                    },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(Icons.Rounded.Delete, "删除 TG", tint = NrlRed, modifier = Modifier.size(17.dp))
                                }
                            }
                            if (index < favorites.lastIndex) {
                                HorizontalDivider(color = NrlBorder, modifier = Modifier.padding(start = 14.dp))
                            }
                        }
                    }
                }
            }
            Text(
                "点击加号新增常用 TG；每个条目可直接点 TS1 或 TS2 按钮快速分配，点击条目可编辑 ID 与名称。",
                color = NrlSecondary,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.radioid_database)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.radioid_records, state.radioIdRecordCount))
                Text(
                    state.radioIdLastUpdated?.let {
                        stringResource(R.string.radioid_last_updated, java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it)))
                    } ?: stringResource(R.string.radioid_not_updated),
                    color = NrlSecondary,
                    fontSize = 12.sp,
                )
                if (state.isUpdatingRadioId) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.radioIdLastError?.let { Text(it, color = NrlRed, fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { dispatch(AppAction.UpdateRadioId) }, enabled = !state.isUpdatingRadioId) { Text(stringResource(R.string.radioid_update)) }
                    OutlinedButton(onClick = { runCatching { importLauncher.launch(arrayOf("text/csv", "text/plain", "application/octet-stream")) } }) {
                        Text(stringResource(R.string.radioid_import))
                    }
                }
            }
            ConfigField(stringResource(R.string.radioid_source), radioIdSource) { radioIdSource = it }
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { dispatch(AppAction.SetRadioIdSource(radioIdSource)) }) { Text(stringResource(R.string.radioid_save_source)) }
                OutlinedButton(onClick = { dispatch(AppAction.ResetRadioIdSource) }) { Text(stringResource(R.string.radioid_reset_source)) }
            }
        }
        if (showSavedBanner) {
            Text(
                "已保存配置",
                color = NrlGreen,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 12.dp, start = 4.dp),
            )
        }
        Button(
            onClick = {
                val normalized = buildNormalizedConfig()
                config = normalized
                portText = normalized.port.toString()
                dmrIdText = normalized.dmrId.takeIf { it > 0 }?.toString() ?: ""
                essidText = normalized.essid.toString()
                colorCodeText = normalized.colorCode.toString()
                slot1TgText = normalized.slot1Talkgroup.toString()
                slot2TgText = normalized.slot2Talkgroup.toString()
                dispatch(AppAction.SetDmrConfiguration(normalized))
                showSavedBanner = true
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        ) {
            Text("保存配置", fontWeight = FontWeight.SemiBold)
        }
    }

    if (showAddDialog) {
        com.nrlptt.pttapp.ui.components.DmrTalkgroupEditorDialog(
            initial = null,
            existingIds = favorites.map { it.id }.toSet(),
            onDismiss = { showAddDialog = false },
            onConfirm = { id, name ->
                val next = favorites + DmrTalkgroup(id, name)
                config = config.withUpdatedFavorites(next)
                dispatch(AppAction.SetDmrFavorites(next))
                showAddDialog = false
            },
        )
    }

    editingTalkgroup?.let { target ->
        com.nrlptt.pttapp.ui.components.DmrTalkgroupEditorDialog(
            initial = target,
            existingIds = favorites.map { it.id }.toSet(),
            onDismiss = { editingTalkgroup = null },
            onConfirm = { newId, newName ->
                val next = favorites.map { if (it.id == target.id) DmrTalkgroup(newId, newName) else it }
                val updated = config.withUpdatedFavorites(next, renamedFrom = target.id, renamedTo = newId)
                config = updated
                slot1TgText = updated.slot1Talkgroup.toString()
                slot2TgText = updated.slot2Talkgroup.toString()
                dispatch(AppAction.SetDmrFavorites(next, renamedFrom = target.id, renamedTo = newId))
                editingTalkgroup = null
            },
        )
    }
}

@Composable
private fun DmrSlotTalkgroupRow(
    slotNumber: Int,
    isActiveSlot: Boolean,
    tgText: String,
    favorites: List<DmrTalkgroup>,
    onTgTextChange: (String) -> Unit,
    onPickFavorite: (DmrTalkgroup) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val currentId = tgText.toIntOrNull()
    val matchedName = favorites.firstOrNull { it.id == currentId }?.name?.trim().orEmpty()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "TS$slotNumber",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = if (isActiveSlot) Color.White else NrlBlue,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (isActiveSlot) NrlBlue else NrlBlue.copy(alpha = 0.14f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("时隙 $slotNumber TG", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (matchedName.isNotEmpty()) {
                Text(matchedName, fontSize = 11.sp, color = NrlSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        OutlinedTextField(
            value = tgText,
            onValueChange = onTgTextChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = androidx.compose.ui.text.TextStyle(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = NrlText,
            ),
            modifier = Modifier.width(108.dp),
        )
        if (favorites.isNotEmpty()) {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.UnfoldMore, "选择常用 TG", tint = NrlBlue)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    favorites.forEach { tg ->
                        DropdownMenuItem(
                            text = { Text(tg.displayName) },
                            trailingIcon = if (currentId == tg.id) {
                                { Icon(Icons.Rounded.Check, null, tint = NrlBlue, modifier = Modifier.size(18.dp)) }
                            } else null,
                            onClick = {
                                menuExpanded = false
                                onPickFavorite(tg)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun dmrNetworkHint(type: DmrNetworkType): String = stringResource(
    when (type) {
        DmrNetworkType.NRL_DMR -> R.string.dmr_hint_nrl
        DmrNetworkType.BRANDMEISTER -> R.string.dmr_hint_bm
        DmrNetworkType.FREEDMR -> R.string.dmr_hint_freedmr
        DmrNetworkType.TGIF -> R.string.dmr_hint_tgif
        DmrNetworkType.HBLINK -> R.string.dmr_hint_hblink
        DmrNetworkType.DMR8601 -> R.string.dmr_hint_8601
        DmrNetworkType.XLX -> R.string.dmr_hint_xlx
    },
)

@Composable
private fun ConfigField(
    label: String,
    value: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
        singleLine = true,
    )
}

@Composable
private fun FmoSettings(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var ssid by remember(state.fmoSsid) { mutableStateOf(state.fmoSsid.toString()) }
    var beacon by remember(state.fmoBeacon) { mutableStateOf(state.fmoBeacon) }
    val slots = listOf(
        Triple("user", R.string.fmo_import_user, Icons.Rounded.Description),
        Triple("intermediate", R.string.fmo_import_intermediate, Icons.Rounded.Description),
        Triple("root", R.string.fmo_import_root, Icons.Rounded.Security),
        Triple("deviceKey", R.string.fmo_import_device, Icons.Rounded.Lock),
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
        SettingsSection(stringResource(R.string.fmo_certificate_identity)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (state.fmoCallsign.isBlank()) stringResource(R.string.s_6b41fabae5fa7737) else "${state.fmoCallsign}-${state.fmoSsid}")
                Text(stringResource(R.string.fmo_certificate_help), color = NrlSecondary, fontSize = 12.sp)
            }
            ConfigField(stringResource(R.string.s_e2b8c8006056d9fb), ssid) { ssid = it.filter(Char::isDigit).take(2) }
            Button(onClick = { dispatch(AppAction.SetFmoIdentity(state.fmoCallsign, ssid.toIntOrNull() ?: 0)) }, modifier = Modifier.padding(14.dp), enabled = state.fmoCallsign.isNotBlank()) {
                Text(stringResource(R.string.s_8a0826341764594d))
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.fmo_auth_account)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(state.fmoAuthenticatedCallsign ?: stringResource(R.string.fmo_not_authenticated))
                if (state.fmoIsLoggingIn || state.fmoIsRequestingCertificate) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.fmoActivationMessage?.let { Text(it, color = NrlGreen, fontSize = 12.sp) }
                state.fmoActivationError?.let { Text(it, color = NrlRed, fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { dispatch(AppAction.FmoRequestCertificate) }, enabled = !state.fmoIsLoggingIn && !state.fmoIsRequestingCertificate) {
                        Text(stringResource(R.string.fmo_request_certificate))
                    }
                    if (state.fmoAuthenticatedCallsign == null) {
                        OutlinedButton(onClick = { dispatch(AppAction.FmoPresentLogin) }) { Text(stringResource(R.string.fmo_login)) }
                    } else OutlinedButton(onClick = { dispatch(AppAction.FmoLogout) }) { Text(stringResource(R.string.fmo_logout)) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.s_dbeb517bfc3b7730)) {
            slots.forEach { (slot, label, icon) ->
                val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) dispatch(AppAction.ImportFmoCertificate(slot, uri.toString()))
                }
                SettingsRow(icon, NrlBlue, stringResource(label), null) {
                    runCatching { launcher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                }
            }
            SettingsRow(Icons.Rounded.Delete, NrlRed, stringResource(R.string.fmo_delete_certificates), null) { dispatch(AppAction.DeleteFmoCertificates) }
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection(stringResource(R.string.fmo_beacon_title)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fmo_beacon_title), modifier = Modifier.weight(1f))
                Switch(checked = beacon.enabled, onCheckedChange = { beacon = beacon.copy(enabled = it) })
            }
            ConfigField(stringResource(R.string.fmo_qso_frequency), beacon.frequencyMHz.takeIf { it > 0 }?.toString() ?: "") { beacon = beacon.copy(frequencyMHz = it.toDoubleOrNull() ?: 0.0) }
            ConfigField(stringResource(R.string.fmo_beacon_latitude), beacon.latitude?.toString() ?: "") { beacon = beacon.copy(latitude = it.toDoubleOrNull()) }
            ConfigField(stringResource(R.string.fmo_beacon_longitude), beacon.longitude?.toString() ?: "") { beacon = beacon.copy(longitude = it.toDoubleOrNull()) }
            ConfigField("RIG", beacon.rig) { beacon = beacon.copy(rig = it) }
            ConfigField("ANT", beacon.antenna) { beacon = beacon.copy(antenna = it) }
            ConfigField("HEIGHT", beacon.heightM.toString()) { beacon = beacon.copy(heightM = it.toIntOrNull() ?: 0) }
            ConfigField(stringResource(R.string.fmo_qso_comment), beacon.statusText) { beacon = beacon.copy(statusText = it) }
            ConfigField(stringResource(R.string.fmo_beacon_interval), beacon.intervalSeconds.toString()) { beacon = beacon.copy(intervalSeconds = it.toIntOrNull() ?: 600) }
            Button(onClick = { dispatch(AppAction.SendFmoBeacon(beacon)) }, modifier = Modifier.fillMaxWidth().padding(14.dp)) { Text(stringResource(R.string.fmo_beacon_send)) }
        }
        Spacer(Modifier.height(16.dp))
        SettingsSection("通话与位置") {
            SettingsRow(
                Icons.Rounded.Mic,
                if (state.isRecordingEnabled(NetworkMode.FMO)) NrlRed else NrlSecondary,
                "FMO 通话录音",
                if (state.isRecordingEnabled(NetworkMode.FMO)) "已开启：保存本地语音录音，可点击回放" else "已关闭：仅保留文字通联记录，不保存音频",
                trailing = {
                    Switch(
                        checked = state.isRecordingEnabled(NetworkMode.FMO),
                        onCheckedChange = { dispatch(AppAction.SetNetworkRecording(NetworkMode.FMO, it)) },
                    )
                },
                onClick = { dispatch(AppAction.SetNetworkRecording(NetworkMode.FMO, !state.isRecordingEnabled(NetworkMode.FMO))) },
            )
            SettingsRow(Icons.Rounded.Radio, NrlTeal, stringResource(R.string.s_f7cf42ea0a0aeeeb), if (state.locationSharing) stringResource(R.string.s_8690043482770e57) else stringResource(R.string.s_6744b4c6a9aa0038), trailing = {
                Switch(checked = state.locationSharing, onCheckedChange = { dispatch(AppAction.SetLocationSharing(it)) })
            }) { dispatch(AppAction.SetLocationSharing(!state.locationSharing)) }
        }
    }
    if (state.fmoLoginPresented) {
        var username by remember(state.fmoSavedUsername) { mutableStateOf(state.fmoSavedUsername) }
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!state.fmoIsLoggingIn) dispatch(AppAction.FmoDismissLogin) },
            title = { Text(stringResource(R.string.fmo_login_title)) },
            text = {
                Column {
                    OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text(stringResource(R.string.fmo_username)) }, singleLine = true)
                    OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text(stringResource(R.string.s_a621ab606db2a11f)) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = { dispatch(AppAction.FmoLogin(username, password)) }, enabled = username.isNotBlank() && password.isNotEmpty() && !state.fmoIsLoggingIn) {
                    Text(stringResource(R.string.fmo_login))
                }
            },
            dismissButton = { TextButton(onClick = { dispatch(AppAction.FmoDismissLogin) }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
        )
    }
}

@Composable
private fun BlockedUsers(state: AppUiState, dispatch: (AppAction) -> Unit) {
    if (state.blockedCallsigns.isEmpty()) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.PersonOff, null, tint = NrlSecondary, modifier = Modifier.size(48.dp))
            Text(stringResource(R.string.s_a2b3b12edb751469), color = NrlSecondary)
        }
    } else LazyColumn(Modifier.fillMaxSize().padding(14.dp)) {
        items(state.blockedCallsigns.toList()) { callsign ->
            NrlCard(Modifier.padding(vertical = 4.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(callsign, modifier = Modifier.weight(1f))
                    TextButton(onClick = { dispatch(AppAction.UnblockUser(callsign)) }) { Text(stringResource(R.string.s_35eab055b51cf969)) }
                }
            }
        }
    }
}

@Composable
private fun PermissionInfo() = LegalText(stringResource(R.string.s_3d69f642439252fd), stringResource(R.string.s_9d2ba0e5ff3e3d5b))

@Composable
private fun HelpInfo() = LegalText(stringResource(R.string.s_334c20e1a48091b9), stringResource(R.string.s_89c3db70ab7eea02))

@Composable
private fun rememberAppVersion(): Pair<String, String> {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context) {
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val vName = info?.versionName?.takeIf(String::isNotBlank) ?: "1.0.0"
        val vCode = info?.let(androidx.core.content.pm.PackageInfoCompat::getLongVersionCode)?.toString() ?: "1"
        vName to vCode
    }
}

@Composable
private fun AboutInfo(state: AppUiState, dispatch: (AppAction) -> Unit) {
    val (versionName, buildNumber) = rememberAppVersion()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 头部 Logo 和版本
        Spacer(Modifier.height(8.dp))
        Image(painterResource(R.drawable.nrl_logo), null, modifier = Modifier.size(100.dp).clip(RoundedCornerShape(22.dp)))
        Text("NRL 互联", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("版本 $versionName (Build $buildNumber)", fontSize = 13.sp, color = NrlSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = {
                    if (state.appUpdate.hasUpdate) dispatch(AppAction.OpenUpdateDialog)
                    else dispatch(AppAction.CheckForUpdates(manual = true))
                },
                enabled = !state.appUpdate.isChecking,
            ) {
                Icon(Icons.Rounded.SystemUpdate, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    when {
                        state.appUpdate.isChecking -> "检查中…"
                        state.appUpdate.availableRelease != null -> "更新至 v${state.appUpdate.availableRelease.versionName}"
                        else -> "检查更新"
                    },
                )
            }
            TextButton(onClick = { dispatch(AppAction.OpenReleasePageInBrowser) }) {
                Text("GitHub Releases")
            }
        }
        state.appUpdate.statusMessage?.takeIf(String::isNotBlank)?.let { status ->
            Text(status, fontSize = 12.sp, color = if (state.appUpdate.hasUpdate) NrlBlue else NrlSecondary)
        }

        // 协议说明
        AboutSectionCard(Icons.Rounded.SettingsInputAntenna, "协议说明", NrlOrange) {
            Text("本应用遵循 NRL21 通信协议", fontSize = 14.sp)
            Text("该协议由 BH4RPN 设计并维护", fontSize = 13.sp, color = NrlSecondary)
            Spacer(Modifier.height(4.dp))
            Text("网络中继基于 nrllink Go 架构实现", fontSize = 13.sp, color = NrlSecondary)
        }

        // 客户端实现
        AboutSectionCard(Icons.Rounded.PhoneAndroid, "客户端实现", NrlBlue) {
            Text("Android 移动客户端", fontSize = 14.sp)
            Text("基于 NRL 互联架构设计与实现", fontSize = 13.sp, color = NrlSecondary)
            Spacer(Modifier.height(6.dp))
            Text("实现范围：", fontSize = 12.sp, color = NrlSecondary)
            listOf(
                "NRL21 / DMR / FMO 多协议客户端",
                "低延迟语音通信链路",
                "实时音频处理与编码",
                "跨平台交互界面",
            ).forEach { feature ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Check, null, tint = NrlGreen, modifier = Modifier.size(15.dp))
                    Text(feature, fontSize = 13.sp)
                }
            }
        }

        // NRL Team
        AboutSectionCard(Icons.Rounded.Groups, "NRL Team", NrlPurple) {
            listOf(
                "软件" to "BH4RPN",
                "运维" to "BG6FCS、BA4TMI",
                "硬件" to "BH4TDV",
                "苹果" to "BG4QG",
                "安卓" to "BA4QGT",
                "测试" to "BA4RN",
                "安装" to "BD4RFG",
            ).forEach { (role, callsign) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(role, fontSize = 13.sp, color = NrlSecondary, modifier = Modifier.width(56.dp))
                    Text(callsign, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // 免责声明
        AboutSectionCard(Icons.Rounded.Security, "免责声明", NrlRed) {
            Text("本软件按「现状」提供，不作任何明示或暗示的保证。作者不对因使用本软件产生的任何直接或间接损失承担责任。", fontSize = 12.sp, color = NrlSecondary, lineHeight = 19.sp)
            Text("本应用仅供业余无线电爱好者学习与交流使用，用户应遵守所在地区的无线电管理法规。", fontSize = 12.sp, color = NrlSecondary, lineHeight = 19.sp)
        }

        // 底部版权
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(Modifier.padding(horizontal = 32.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("© 2024-2026 刘光辉（BG4QG）", fontSize = 12.sp, color = NrlSecondary)
            Text("客户端实现保留所有权利", fontSize = 11.sp, color = NrlSecondary.copy(alpha = 0.8f))
            Spacer(Modifier.height(4.dp))
            Text("NRL21 协议 © BH4RPN", fontSize = 11.sp, color = NrlSecondary.copy(alpha = 0.8f))
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AboutSectionCard(icon: ImageVector, title: String, color: Color, content: @Composable () -> Unit) {
    NrlCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            HorizontalDivider()
            Column(Modifier.padding(start = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                content()
            }
        }
    }
}

@Composable
internal fun PrivacyPolicyScreen() {
    val useChinese = LocalConfiguration.current.locales.get(0)?.language?.equals("zh", ignoreCase = true) == true
    if (!useChinese) {
        LegalDocumentScreen(
            title = "Privacy Policy",
            updatedLabel = "Last updated: December 18, 2026",
            introduction = "Welcome to NRL Link (\"the App\"). We value your privacy. This embedded policy explains how the App collects, uses, stores, and protects your information without requiring any network page load.",
            sections = listOf(
                "1. Information We Process" to "To provide voice communication and amateur radio features, the App may process:\n\n• Account & Radio Identity: username, callsign, SSID, DMR ID, MDC ID, server and group settings.\n• Voice & Text: real-time voice audio and text messages during QSOs, plus optional local recordings only when recording is enabled.\n• Location: optional GPS coordinates when you enable location sharing, track logging, or APRS beacons.\n• Device Diagnostics: device model and OS version for audio routing and troubleshooting.",
                "2. How Information Is Used" to "We use this information solely to:\n\n• Provide NRL, DMR, and FMO voice communication.\n• Display callsign, online status, and QSO metadata in rooms/talkgroups.\n• Support optional location sharing and APRS beacons.\n• Improve reliability and audio compatibility.\n\nVoice audio is transmitted in real time to your selected server and peers. Call history and optional recordings are stored locally on your device and can be cleared anytime in Settings.",
                "3. Local Storage & Security" to "• Local Storage: call history, text messages, and settings are stored locally on your device.\n• Credentials & Keys: passwords, tokens, and FMO certificate private keys are protected using Android Keystore encryption.\n• FMO Certificates: verification results are cached locally by certificate fingerprint.",
                "4. Information Sharing" to "We do not sell or rent your personal information. When you actively connect to NRL, DMR, FMO, or APRS networks, your callsign, audio, device info, and any location/status you choose to broadcast are transmitted according to those protocols.",
                "5. Android Permissions" to "• Microphone: required for PTT voice transmission.\n• Location: optional, for map location and APRS beacons.\n• Bluetooth: optional, for Bluetooth audio routing and headset PTT.\n• Notifications & Foreground Service: keeps voice communication active while locked or in background.\n• Network & Local Network: connects to PTT servers and local LAN NRL devices.",
                "6. Your Rights" to "You may view or edit your profile, disable call recording, clear local call history, turn off location/APRS beacons, revoke permissions in Android Settings, or sign out at any time.",
                "7. Minors" to "This App is designed for amateur radio enthusiasts. Minors should use the App under guardian supervision and in compliance with local radio regulations.",
                "8. Updates & Contact" to "Updates to this Privacy Policy are bundled directly in App releases. For questions, contact:\n\nEmail: cnlghui@outlook.com",
            ),
        )
    } else {
        LegalDocumentScreen(
            title = "隐私政策",
            updatedLabel = "更新日期：2026年12月18日",
            introduction = "欢迎使用 NRL 互联（以下简称“本应用”）。我们非常重视您的隐私保护。本隐私政策完全内置在应用中，无需联网即可随时查看，旨在说明我们如何收集、使用、存储和保护您的个人信息。",
            sections = listOf(
                "一、信息收集" to "为了提供对讲服务，本应用可能处理以下信息：\n\n• 账号与电台身份：用户名、呼号（Callsign）、SSID、DMR ID、MDC ID 等身份识别信息。\n• 语音与文字数据：您通过 PTT 发送的实时语音和文本消息；仅当您开启录音开关时，才会在本机保存通话录音。\n• 位置信息：仅在您授权并主动开启时获取地理位置，用于位置共享、轨迹记录或 APRS 信标。\n• 设备信息：设备型号、操作系统版本，用于音频路由适配与故障排查。",
                "二、信息使用" to "我们收集的信息仅用于以下目的：\n\n• 提供 NRL、DMR、FMO 对讲通信服务。\n• 在群组中显示呼号、在线状态和通联信息。\n• 实现位置共享及个人信标功能（需您授权并主动开启）。\n• 改进应用性能和音频兼容性。\n\n您的语音数据不会由本应用主动归档到服务器，仅在通话期间实时传输给所选服务器与同群组用户。通话历史记录与可选录音保存在您的设备本地，您可在设置中随时清除或关闭录音。",
                "三、信息存储" to "• 本地存储：通话记录、文本消息、可选录音和配置存储在您的设备本地，您可以随时清除。\n• 服务器存储：仅向您所选服务器提交账号、群组等提供通联服务所需的数据。\n• 密码和证书私钥：使用 Android Keystore 加密存储，敏感认证信息采用加密传输。\n• FMO 证书：证书校验结果按证书内容指纹缓存在本地，证书内容发生变化时才重新校验。",
                "四、信息共享" to "我们不会将您的个人信息出售、出租或以其他方式提供给第三方，除非：\n\n• 获得您的明确同意。\n• 根据法律法规的要求。\n• 为保护本应用及其用户的合法权益。\n\n您主动加入 NRL、DMR、FMO 网络或开启 APRS 个人信标时，呼号、设备信息及您选择广播的位置和状态信息会按相应协议传输给网络服务提供方及其他用户。",
                "五、权限说明" to "本应用可能需要以下权限：\n\n• 麦克风：用于 PTT 语音通信（必需）。\n• 位置：用于位置共享和 APRS 信标（可选，可在系统设置中关闭）。\n• 蓝牙连接：用于蓝牙音频路由与耳机按键控制（可选）。\n• 通知与前台服务：用于锁屏与后台保持语音通联状态。\n• 本地网络：用于与 PTT 服务器及局域网 NRL 设备建立连接。",
                "六、数据安全" to "我们采取以下措施保护您的数据安全：\n\n• 网络通信按服务配置使用 HTTPS、TLS 或协议加密机制。\n• 密码、令牌和证书私钥使用 Android Keystore 安全存储。\n• 位置广播默认关闭，只有您主动配置并启用后才发送。",
                "七、您的权利" to "您有权：\n\n• 查看和修改账号及协议身份信息。\n• 随时在设置中开启或关闭 NRL、DMR、FMO 的本地录音。\n• 删除本地存储的通话记录、录音和消息。\n• 随时关闭位置共享和个人信标。\n• 分别退出各 NRL 服务器或 FMO 账号。",
                "八、未成年人保护" to "本应用主要面向业余无线电爱好者。如果您是未成年人，请在监护人的指导下使用本应用，并遵守当地无线电管理规定。",
                "九、政策更新" to "我们可能会不时更新本隐私政策。更新后的政策将直接内置在新版本应用中，重大变更时会通过应用内通知告知您。",
                "十、联系我们" to "如果您对本隐私政策有任何疑问，请联系：\n\n邮箱：cnlghui@outlook.com",
            ),
        )
    }
}

@Composable
internal fun EulaScreen() {
    val useChinese = LocalConfiguration.current.locales.get(0)?.language?.equals("zh", ignoreCase = true) == true
    if (!useChinese) {
        LegalDocumentScreen(
            title = "Terms of Service",
            updatedLabel = "Last updated: December 18, 2026",
            introduction = "Welcome to NRL Link. Please read these Terms of Service carefully before using the App. This agreement is bundled locally in the App and requires no network access.",
            sections = listOf(
                "1. Scope of Service" to "The App provides amateur radio enthusiasts with NRL, DMR, and FMO voice communication, room monitoring, location/APRS features, and related utilities. Available features depend on your selected servers, permissions, and device capabilities.",
                "2. Accounts & Radio Identity" to "You must ensure that your callsign, DMR ID, certificates, and credentials are accurate, lawful, and belong to you. Do not impersonate another operator. Keep your passwords, tokens, and private keys secure.",
                "3. Lawful Use" to "You agree to comply with applicable laws, amateur radio regulations, and network rules:\n\n• Do not transmit unlawful, abusive, or harmful content.\n• Do not maliciously occupy channels or disrupt normal communication.\n• Do not attempt unauthorized access, attacks, or data tampering.\n• You are responsible for all transmissions made with your identity and device.",
                "4. Communication & Broadcasts" to "When connecting to NRL, DMR, or FMO networks, your callsign, status, voice, and metadata are transmitted per protocol. When APRS or location sharing is enabled, the location, rig, antenna, frequency, and status text you configure will be broadcast.",
                "5. Third-Party Services" to "The App can connect to NRL servers, DMR networks such as BrandMeister, FMO/APRS services, and third-party certificate authorities. Those services are operated independently under their own terms and privacy policies.",
                "6. Local Data & Privacy" to "Call history, optional audio recordings, and configuration are stored locally on your device and can be cleared in Settings. Sensitive credentials are encrypted with Android Keystore. See the built-in Privacy Policy for details.",
                "7. Intellectual Property" to "All rights in the App, its interface, code, and trademarks belong to their respective owners. Third-party open-source components follow their respective licenses.",
                "8. Disclaimer" to "The App is provided \"as is\" without warranty of uninterrupted or error-free operation. We are not liable for disruptions caused by third-party servers, network outages, certificates, or device restrictions.",
                "9. Changes & Termination" to "Updated terms are bundled in new App releases. You may stop using and uninstall the App at any time.",
                "10. Contact" to "For questions regarding these Terms, contact:\n\nEmail: cnlghui@outlook.com",
            ),
        )
    } else {
        LegalDocumentScreen(
            title = "用户协议",
            updatedLabel = "更新日期：2026年12月18日",
            introduction = "欢迎使用 NRL 互联。请在使用本应用前仔细阅读本用户协议。本协议完全内置在应用中，无需联网即可查看。下载、安装、启动或使用本应用，即表示您已理解并同意遵守本协议。",
            sections = listOf(
                "一、服务内容" to "本应用为业余无线电爱好者提供 NRL、DMR、FMO 网络通联、群组监听、位置共享、系统 PTT 及相关辅助功能。具体可用功能取决于您选择的服务器、网络、账号权限和设备能力。",
                "二、账号与身份" to "您应确保提供的呼号、DMR ID、证书及其他身份信息真实、合法且归您本人所有，不得冒用他人呼号或证书。各 NRL 服务器的登录状态相互独立，FMO 使用独立的账号和证书体系。您应妥善保管密码、令牌和证书私钥。",
                "三、合法使用" to "您承诺遵守适用的法律法规、无线电管理规定及各网络服务规则：\n\n• 不发送违法、有害、骚扰、辱骂或侵犯他人权益的内容。\n• 不干扰正常通信，不恶意占用信道或频繁发射。\n• 不利用本应用从事未经授权的访问、攻击、窃听或数据篡改。\n• 不使用伪造身份、证书或设备信息。\n• 对您的账号、设备和发射行为承担相应责任。",
                "四、通信与广播" to "加入 NRL、DMR、FMO 网络后，您的呼号、在线状态、语音和通联信息会按相应协议传输。开启位置共享或 APRS 个人信标后，您选择的位置、设备型号、天线、频率、高度和状态文本也会被广播。请谨慎选择公开的信息，并对手动广播的内容负责。",
                "五、第三方服务" to "本应用可连接 NRL 服务器、BrandMeister 等 DMR 网络、FMO/APRS 服务及 RF-LINK 等第三方证书体系。第三方服务的可用性、数据处理和规则由其运营方负责。使用第三方服务前，您应阅读并遵守其服务条款和隐私政策。",
                "六、本地数据与隐私" to "通话记录、可选录音和配置主要保存在您的设备本地，您可以在设置中随时开关录音或清除记录。密码、令牌和证书私钥使用 Android Keystore 加密保存。个人信息的收集和使用详见本应用内置的《隐私政策》。",
                "七、知识产权" to "本应用及其界面、代码、文档和相关标识的权利归相应权利人所有。未经权利人许可，您不得进行超出法律允许或许可协议范围的复制、修改、反向工程、出租、出售或再分发。随应用提供的第三方组件遵循其各自许可证。",
                "八、服务变更与免责" to "我们可能因维护、升级、网络故障或第三方服务变化而暂停或调整部分功能。对于因网络服务中断、服务器配置错误、第三方证书失效、设备限制或不可抗力造成的影响，我们会在法律允许的范围内尽合理努力协助处理，但不保证服务始终不中断或无错误。",
                "九、协议变更与终止" to "我们可根据功能调整和法律要求更新本协议，更新内容直接内置在新版本应用中。若您违反本协议，我们有权限制或终止向您提供部分或全部服务。您也可以随时停止使用并删除本应用。",
                "十、联系我们" to "如果您对本协议有任何疑问，请联系：\n\n邮箱：cnlghui@outlook.com",
            ),
        )
    }
}

@Composable
private fun LegalDocumentScreen(
    title: String,
    updatedLabel: String,
    introduction: String,
    sections: List<Pair<String, String>>,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(20.dp)
            .testTag("legal-document-screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = NrlText)
            Text(updatedLabel, fontSize = 12.sp, color = NrlSecondary)
        }
        Text(introduction, fontSize = 14.sp, lineHeight = 22.sp, color = NrlText)
        sections.forEach { (heading, body) ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(heading, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = NrlText)
                Text(body, fontSize = 13.sp, lineHeight = 21.sp, color = NrlSecondary)
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("NRL 互联 © 2024-2027 BH4RPN", fontSize = 12.sp, color = NrlSecondary)
            Text("NRL21 协议 © BH4RPN", fontSize = 12.sp, color = NrlSecondary)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun LegalText(title: String, body: String) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(20.dp)) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = NrlText)
        Spacer(Modifier.height(16.dp))
        Text(body, lineHeight = 23.sp, color = NrlSecondary)
    }
}
