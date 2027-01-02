package com.nrlptt.pttapp.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.ConnectionStatus
import com.nrlptt.pttapp.rig.model.RigCatalog
import com.nrlptt.pttapp.rig.model.RigConnectionState
import com.nrlptt.pttapp.rig.model.RigMeterKind
import com.nrlptt.pttapp.rig.model.RigMeterMath
import com.nrlptt.pttapp.rig.model.RigOption
import com.nrlptt.pttapp.rig.model.RigProtocolFamily
import com.nrlptt.pttapp.rig.model.RigPttPolicy
import com.nrlptt.pttapp.rig.model.RigSliderKind
import com.nrlptt.pttapp.rig.model.RigState
import com.nrlptt.pttapp.rig.model.RigToggleKind
import com.nrlptt.pttapp.rig.model.RigTransportKind
import com.nrlptt.pttapp.rig.model.RigUiSkin
import com.nrlptt.pttapp.rig.model.RigUserConfig
import com.nrlptt.pttapp.ui.components.NrlCard
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlBorder
import com.nrlptt.pttapp.ui.theme.NrlCard
import com.nrlptt.pttapp.ui.theme.NrlDivider
import com.nrlptt.pttapp.ui.theme.NrlElevated
import com.nrlptt.pttapp.ui.theme.NrlGreen
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlPurple
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlTeal
import com.nrlptt.pttapp.ui.theme.NrlText
import com.nrlptt.pttapp.yaesu.YaesuFrequencyKeypad
import com.nrlptt.pttapp.yaesu.YaesuTuner
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

internal const val RIG_PTT_HOLD_THRESHOLD_MS = 400L

internal fun rigShortPttTag(rig: RigState, config: RigUserConfig): String = when {
    config.demoMode -> "模拟PTT"
    rig.protocol == RigProtocolFamily.YAESU_JSON_GATEWAY -> "网关PTT"
    rig.capabilities.supportsSoftPtt && config.pttPolicy == RigPttPolicy.CIV_AND_NRL -> "CI-V软PTT"
    else -> "硬件PTT"
}

@Composable
internal fun Modifier.rigHybridPttGesture(
    isTx: Boolean,
    onPttDown: () -> Unit,
    onPttUp: () -> Unit,
): Modifier {
    val currentIsTx by rememberUpdatedState(isTx)
    val currentOnPttDown by rememberUpdatedState(onPttDown)
    val currentOnPttUp by rememberUpdatedState(onPttUp)
    val haptic = LocalHapticFeedback.current
    return this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val downAt = android.os.SystemClock.uptimeMillis()
            if (currentIsTx) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                currentOnPttUp()
                waitForUpOrCancellation()
            } else {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                currentOnPttDown()
                val up = waitForUpOrCancellation()
                val elapsed = android.os.SystemClock.uptimeMillis() - downAt
                if (up == null || elapsed >= RIG_PTT_HOLD_THRESHOLD_MS) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnPttUp()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RigControlScreen(
    state: AppUiState,
    onAction: (AppAction) -> Unit,
    onOpenRooms: () -> Unit,
) {
    val rig = state.rig
    val config = state.rigConfig
    var showProfileSheet by remember { mutableStateOf(false) }
    var showSkinSheet by remember { mutableStateOf(false) }
    var showFavoritesSheet by remember { mutableStateOf(false) }
    var showKeypad by remember { mutableStateOf(false) }
    var showSerialLog by remember { mutableStateOf(false) }
    var tuningSegment by remember { mutableStateOf("kHz") }
    var rawInput by remember { mutableStateOf("") }

    val realTx = if (config.demoMode) rig.isTransmitting else state.isTransmitting
    var optimisticTx by remember { mutableStateOf(false) }
    var optimisticStop by remember { mutableStateOf(false) }
    val visualTx = !optimisticStop && (realTx || optimisticTx)

    LaunchedEffect(realTx) {
        if (realTx) optimisticTx = false else optimisticStop = false
    }
    LaunchedEffect(config.demoMode) {
        optimisticTx = false
        optimisticStop = false
    }
    LaunchedEffect(optimisticTx) {
        if (optimisticTx) {
            delay(450L)
            if (!realTx) optimisticTx = false
        }
    }
    LaunchedEffect(optimisticStop) {
        if (optimisticStop) {
            delay(450L)
            if (realTx) optimisticStop = false
        }
    }

    val isPrivateRoom = (state.currentGroup?.id ?: 0) in 1..3
    val needsPrivateRoom = !config.demoMode && rig.transport == RigTransportKind.NRL_COM && !isPrivateRoom

    val handlePttDown = {
        optimisticStop = false
        optimisticTx = true
        if (config.demoMode) onAction(AppAction.RigCommand("softPtt", "true"))
        else onAction(AppAction.PttDown)
    }
    val handlePttUp = {
        optimisticTx = false
        optimisticStop = true
        if (config.demoMode) onAction(AppAction.RigCommand("softPtt", "false"))
        else onAction(AppAction.PttUp)
    }

    when (config.uiSkin) {
        RigUiSkin.REALISTIC_PANEL -> {
            RealisticRigPanelScreen(
                state = state,
                rig = rig,
                config = config,
                needsPrivateRoom = needsPrivateRoom,
                showSerialLog = showSerialLog,
                rawInput = rawInput,
                isTx = visualTx,
                onAction = onAction,
                onOpenRooms = onOpenRooms,
                onOpenPicker = { showProfileSheet = true },
                onOpenSkinPicker = { showSkinSheet = true },
                onOpenFavorites = { showFavoritesSheet = true },
                onOpenKeypad = { showKeypad = true },
                onToggleLog = { showSerialLog = !showSerialLog },
                onRawInputChange = { rawInput = it },
                onPttDown = handlePttDown,
                onPttUp = handlePttUp,
            )
        }
        RigUiSkin.MODERN_CARD -> {
            Column(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (!config.demoMode && needsPrivateRoom) {
                        PrivateRoomWarningBanner(
                            groupName = state.currentGroup?.name,
                            groupId = state.currentGroup?.id,
                            connected = state.connectionStatus == ConnectionStatus.CONNECTED,
                            onSwitchRoom = onOpenRooms,
                            onStartDemo = { onAction(AppAction.SetRigDemoMode(true)) },
                        )
                    }

                    RigHeaderCard(
                        rig = rig,
                        config = config,
                        isTx = visualTx,
                        activeSpeaker = state.activeSpeaker,
                        showSerialLog = showSerialLog,
                        onOpenPicker = { showProfileSheet = true },
                        onOpenSkinPicker = { showSkinSheet = true },
                        onToggleDemo = { onAction(AppAction.SetRigDemoMode(!config.demoMode)) },
                        onOpenFavorites = { showFavoritesSheet = true },
                        onToggleLog = { showSerialLog = !showSerialLog },
                        onSync = { onAction(AppAction.RigCommand("sync")) },
                    )

                    rig.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = NrlRed.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                err,
                                color = NrlRed,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }

                    RigFrequencyCard(
                        rig = rig,
                        tuningSegment = tuningSegment,
                        onSelectSegment = { tuningSegment = it },
                        onSetFrequency = { hz ->
                            onAction(AppAction.RigCommand("frequency", hz.toString()))
                        },
                    )

                    RigTuningCard(
                        rig = rig,
                        tuningSegment = tuningSegment,
                        onSelectSegment = { tuningSegment = it },
                        onTune = { seg, steps ->
                            onAction(AppAction.RigCommand("tune", seg, steps.toString()))
                        },
                        onOpenKeypad = { showKeypad = true },
                        onVfo = { cmd -> onAction(AppAction.RigCommand("vfo", cmd)) },
                        onToggleSplit = {
                            onAction(AppAction.RigCommand("split", (!rig.splitOn).toString()))
                        },
                    )

                    RigBandAndModeCard(
                        rig = rig,
                        onSelectBand = { band ->
                            onAction(AppAction.RigCommand("frequency", band.frequencyHz.toString()))
                            if (rig.modes.any { it.equals(band.defaultMode, ignoreCase = true) }) {
                                onAction(AppAction.RigCommand("mode", band.defaultMode))
                            }
                        },
                        onSelectMode = { mode -> onAction(AppAction.RigCommand("mode", mode)) },
                        onSelectFilter = { fil -> onAction(AppAction.RigCommand("mode", rig.mode, fil.toString())) },
                        onToggleData = {
                            onAction(AppAction.RigCommand("toggle", RigToggleKind.DATA.name, if (rig.dataMode) "0" else "1"))
                        },
                    )

                    RigFunctionsCard(
                        rig = rig,
                        onToggle = { kind, value ->
                            onAction(AppAction.RigCommand("toggle", kind.name, value.toString()))
                        },
                        onPower = { on -> onAction(AppAction.RigCommand("power", on.toString())) },
                    )

                    if (rig.capabilities.sliders.isNotEmpty()) {
                        RigSlidersCard(
                            rig = rig,
                            onSliderChange = { kind, pct ->
                                onAction(AppAction.RigCommand("slider", kind.name, pct.toString()))
                            },
                        )
                    }

                    AnimatedVisibility(visible = showSerialLog) {
                        RigSerialConsoleCard(
                            rig = rig,
                            rawInput = rawInput,
                            onRawInputChange = { rawInput = it },
                            onSendRaw = {
                                if (rawInput.isNotBlank()) {
                                    onAction(AppAction.RigCommand("raw", rawInput.trim()))
                                }
                            },
                            onClear = { onAction(AppAction.ClearRigSerialLog) },
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                }

                RigBottomPttBar(
                    isTx = visualTx,
                    onPttDown = handlePttDown,
                    onPttUp = handlePttUp,
                )
            }
        }
    }

    if (showKeypad) {
        RigKeypadDialog(
            range = rig.frequencyRange,
            initialHz = rig.frequencyHz,
            onDismiss = { showKeypad = false },
            onConfirm = { hz ->
                onAction(AppAction.RigCommand("frequency", hz.toString()))
                showKeypad = false
            },
        )
    }

    if (showFavoritesSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFavoritesSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = NrlCard,
        ) {
            RigFavoritesSheet(
                state = state,
                rig = rig,
                onAddCurrent = { onAction(AppAction.AddYaesuFavorite) },
                onSelect = { fav ->
                    onAction(AppAction.SelectYaesuFavorite(fav))
                    showFavoritesSheet = false
                },
                onDelete = { id -> onAction(AppAction.DeleteYaesuFavorite(id)) },
            )
        }
    }

    if (showSkinSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSkinSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF14181F),
        ) {
            RigSkinPickerSheet(
                currentSkin = config.uiSkin,
                onSelectSkin = { skin ->
                    onAction(AppAction.SelectRigSkin(skin))
                    showSkinSheet = false
                },
            )
        }
    }

    if (showProfileSheet) {
        ModalBottomSheet(
            onDismissRequest = { showProfileSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = NrlCard,
        ) {
            RigProfileAndConfigSheet(
                config = config,
                onSelectProfile = { profileId -> onAction(AppAction.SelectRigProfile(profileId)) },
                onSelectSkin = { skin -> onAction(AppAction.SelectRigSkin(skin)) },
                onToggleDemo = { enabled -> onAction(AppAction.SetRigDemoMode(enabled)) },
                onSaveConfig = { updated ->
                    onAction(AppAction.UpdateRigConfig(updated))
                    showProfileSheet = false
                },
            )
        }
    }
}

@Composable
internal fun PrivateRoomWarningBanner(
    groupName: String?,
    groupId: Int?,
    connected: Boolean,
    onSwitchRoom: () -> Unit,
    onStartDemo: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = NrlOrange.copy(alpha = 0.14f),
        border = androidx.compose.foundation.BorderStroke(1.dp, NrlOrange.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = NrlOrange, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "串口透传需要进入个人私有房间（1 / 2 / 3）",
                    color = NrlOrange,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                val desc = if (!connected) {
                    "当前 NRL 未连接，连接后请切换到私有房间"
                } else {
                    "当前房间：${groupName ?: "未选择"}${groupId?.let { " (#$it)" }.orEmpty()}，服务器会丢弃 Type=12 透传包"
                }
                Text(desc, color = NrlSecondary, fontSize = 11.sp)
            }
            if (onStartDemo != null) {
                TextButton(onClick = onStartDemo) {
                    Text("演示", color = NrlTeal, fontWeight = FontWeight.SemiBold)
                }
            }
            TextButton(onClick = onSwitchRoom) {
                Text("切换", color = NrlOrange, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RigHeaderCard(
    rig: RigState,
    config: RigUserConfig,
    isTx: Boolean,
    activeSpeaker: String?,
    showSerialLog: Boolean,
    onOpenPicker: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    onToggleDemo: () -> Unit,
    onOpenFavorites: () -> Unit,
    onToggleLog: () -> Unit,
    onSync: () -> Unit,
) {
    val dotColor = when (rig.connection) {
        RigConnectionState.CONNECTED -> NrlGreen
        RigConnectionState.CONNECTING -> NrlOrange
        RigConnectionState.ERROR -> NrlRed
        RigConnectionState.DETACHED -> NrlSecondary
    }
    NrlCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(NrlOrange.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Radio, contentDescription = null, tint = NrlOrange, modifier = Modifier.size(16.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${rig.brand.displayName} ${rig.modelName}",
                            color = NrlText,
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (rig.protocol == RigProtocolFamily.ICOM_CIV) {
                            Text(
                                "0x${config.civAddressHex}",
                                fontSize = 9.5.sp,
                                lineHeight = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = NrlBlue,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(NrlBlue.copy(alpha = 0.12f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val effectiveDotColor = when {
                            isTx -> NrlRed
                            activeSpeaker != null -> NrlGreen
                            else -> dotColor
                        }
                        Box(Modifier.size(6.dp).clip(CircleShape).background(effectiveDotColor))
                        Text(
                            if (isTx) "TX" else "RX",
                            color = when {
                                isTx -> NrlRed
                                activeSpeaker != null -> NrlGreen
                                else -> NrlSecondary
                            },
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    when {
                                        isTx -> NrlRed.copy(alpha = 0.16f)
                                        activeSpeaker != null -> NrlGreen.copy(alpha = 0.16f)
                                        else -> NrlElevated
                                    },
                                )
                                .padding(horizontal = 4.dp, vertical = 0.5.dp),
                        )
                        if (config.demoMode) {
                            Text(
                                "DEMO",
                                color = NrlTeal,
                                fontSize = 9.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(NrlTeal.copy(alpha = 0.16f))
                                    .padding(horizontal = 4.dp, vertical = 0.5.dp),
                            )
                        }
                        val statusText = when {
                            isTx -> "发射中 · ${rigShortPttTag(rig, config)}"
                            activeSpeaker != null -> "来话 $activeSpeaker"
                            else -> "${rig.connection.label} · ${rigShortPttTag(rig, config)}"
                        }
                        val statusColor = when {
                            isTx -> NrlRed
                            activeSpeaker != null -> NrlGreen
                            else -> NrlSecondary
                        }
                        Text(
                            statusText,
                            color = statusColor,
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (config.demoMode) NrlTeal.copy(alpha = 0.18f) else Color.Transparent)
                        .border(
                            if (config.demoMode) 1.dp else 0.dp,
                            if (config.demoMode) NrlTeal else Color.Transparent,
                            RoundedCornerShape(7.dp),
                        )
                        .clickable(onClick = onToggleDemo),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PlayCircle,
                        contentDescription = if (config.demoMode) "退出演示模式" else "演示模式",
                        tint = if (config.demoMode) NrlTeal else NrlSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                }
                HeaderCompactIconBtn(Icons.Rounded.Palette, "切换皮肤", NrlOrange, onOpenSkinPicker)
                HeaderCompactIconBtn(Icons.Rounded.Bookmark, "频率收藏", NrlBlue, onOpenFavorites)
                HeaderCompactIconBtn(
                    Icons.Rounded.Terminal,
                    "串口日志",
                    if (showSerialLog) NrlOrange else NrlSecondary,
                    onToggleLog,
                )
                HeaderCompactIconBtn(Icons.Rounded.Refresh, "同步电台状态", NrlTeal, onSync)
                HeaderCompactIconBtn(Icons.Rounded.Tune, "电台设置", NrlText, onOpenPicker)
            }
        }
    }
}

@Composable
private fun HeaderCompactIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun RigFrequencyCard(
    rig: RigState,
    tuningSegment: String,
    onSelectSegment: (String) -> Unit,
    onSetFrequency: (Long) -> Unit,
) {
    val meters = rig.capabilities.meters
    val sProgress = if (rig.protocol == RigProtocolFamily.YAESU_JSON_GATEWAY) {
        (rig.sMeterRaw / 15f).coerceIn(0f, 1f)
    } else {
        (rig.sMeterRaw / 241f).coerceIn(0f, 1f)
    }
    val txMeters = meters.filter { it != RigMeterKind.S_METER && it != RigMeterKind.COMP }.take(3)
    var dragPreviewHz by remember { mutableStateOf<Long?>(null) }
    val latestOnSetFrequency = androidx.compose.runtime.rememberUpdatedState(onSetFrequency)
    val displayedFrequencyHz = dragPreviewHz ?: rig.frequencyHz
    NrlCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "VFO ${rig.activeVfo}",
                        color = NrlBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(NrlBlue.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                    Text(
                        buildString {
                            append(rig.mode)
                            if (rig.dataMode) append("-D")
                            if (rig.capabilities.supportsFilterSelect) append(" · FIL${rig.filterIndex}")
                        },
                        color = NrlOrange,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (rig.splitOn) {
                        Text(
                            "SPLIT",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(NrlRed)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (rig.capabilities.supportsVfoControl || rig.capabilities.supportsDualVfoRead) {
                    Text(
                        String.format(Locale.US, "B %.6f %s", rig.vfoBHz / 1e6, rig.vfoBMode),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = NrlSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF101318))
                    .pointerInput(rig.frequencyRange, tuningSegment) {
                        var accumulated = 0f
                        var lastSentAt = 0L
                        var lastSentHz = rig.frequencyHz
                        val flushFinal = {
                            val finalHz = dragPreviewHz
                            if (finalHz != null && finalHz != lastSentHz) {
                                latestOnSetFrequency.value(finalHz)
                                lastSentHz = finalHz
                            }
                            dragPreviewHz = null
                        }
                        detectHorizontalDragGestures(
                            onDragStart = {
                                accumulated = 0f
                                lastSentHz = rig.frequencyHz
                                lastSentAt = android.os.SystemClock.uptimeMillis()
                                dragPreviewHz = rig.frequencyHz
                            },
                            onDragEnd = {
                                accumulated = 0f
                                flushFinal()
                            },
                            onDragCancel = {
                                accumulated = 0f
                                flushFinal()
                            },
                        ) { change, dragAmount ->
                            change.consume()
                            accumulated += dragAmount / 20f
                            if (abs(accumulated) >= 1f) {
                                val steps = accumulated.toInt()
                                val accel = YaesuTuner.acceleration(accumulated * 20f)
                                val base = dragPreviewHz ?: rig.frequencyHz
                                val nextHz = YaesuTuner.tune(base, tuningSegment, steps * accel, rig.frequencyRange)
                                dragPreviewHz = nextHz
                                accumulated -= steps
                                val now = android.os.SystemClock.uptimeMillis()
                                if (now - lastSentAt >= 200L && nextHz != lastSentHz) {
                                    latestOnSetFrequency.value(nextHz)
                                    lastSentHz = nextHz
                                    lastSentAt = now
                                }
                            }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                DotMatrixFrequencyReadout(
                    frequencyHz = displayedFrequencyHz,
                    mainColor = Color(0xFFFFC200),
                    tuningSegment = tuningSegment,
                    onSelectSegment = onSelectSegment,
                    rightAligned = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            HorizontalDivider(color = NrlDivider)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MeterBar("S-METER", sProgress, rig.sMeterLabel, NrlGreen, Modifier.weight(1f))
                    if (rig.capabilities.supportsSqlStatus) {
                        Text(
                            if (rig.sqlOpen) "SQL 开" else "SQL 闭",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (rig.sqlOpen) NrlGreen else NrlSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (rig.sqlOpen) NrlGreen.copy(alpha = 0.14f) else NrlElevated)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                if (txMeters.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        txMeters.forEach { meter ->
                            when (meter) {
                                RigMeterKind.POWER -> MeterBar(
                                    "PWR",
                                    (rig.powerPct / 100f).coerceIn(0f, 1f),
                                    "${(rig.powerPct * rig.maxPowerWatts) / 100}W",
                                    NrlOrange,
                                    Modifier.weight(1f),
                                )
                                RigMeterKind.SWR -> {
                                    val swrValue = RigMeterMath.normalizeSwr(rig.swr)
                                    MeterBar(
                                        "SWR",
                                        RigMeterMath.swrProgress(swrValue),
                                        RigMeterMath.formatSwr(swrValue),
                                        when {
                                            !swrValue.isFinite() || swrValue >= 3.0 -> NrlRed
                                            swrValue >= 2.0 -> NrlOrange
                                            else -> NrlBlue
                                        },
                                        Modifier.weight(1f),
                                    )
                                }
                                RigMeterKind.ALC -> MeterBar(
                                    "ALC",
                                    (rig.alcPct / 100f).coerceIn(0f, 1f),
                                    "${rig.alcPct}%",
                                    NrlPurple,
                                    Modifier.weight(1f),
                                )
                                RigMeterKind.VD -> MeterBar(
                                    "VD",
                                    (rig.vdRaw / 241f).coerceIn(0f, 1f),
                                    String.format(Locale.US, "%.1fV", (rig.vdRaw / 241f) * 16f),
                                    NrlTeal,
                                    Modifier.weight(1f),
                                )
                                RigMeterKind.ID -> MeterBar(
                                    "ID",
                                    (rig.idRaw / 241f).coerceIn(0f, 1f),
                                    String.format(Locale.US, "%.1fA", (rig.idRaw / 241f) * 25f),
                                    NrlBlue,
                                    Modifier.weight(1f),
                                )
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigTuningCard(
    rig: RigState,
    tuningSegment: String,
    onSelectSegment: (String) -> Unit,
    onTune: (String, Int) -> Unit,
    onOpenKeypad: () -> Unit,
    onVfo: (String) -> Unit,
    onToggleSplit: () -> Unit,
) {
    NrlCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("MHz", "kHz", "Hz").forEach { seg ->
                    val selected = tuningSegment == seg
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) NrlBlue.copy(alpha = 0.14f) else NrlElevated,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectSegment(seg) },
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "−",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) NrlBlue else NrlText,
                                modifier = Modifier
                                    .clickable {
                                        onSelectSegment(seg)
                                        onTune(seg, -1)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                            Text(
                                seg,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) NrlBlue else NrlSecondary,
                            )
                            Text(
                                "+",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) NrlBlue else NrlText,
                                modifier = Modifier
                                    .clickable {
                                        onSelectSegment(seg)
                                        onTune(seg, 1)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (rig.capabilities.supportsVfoControl) {
                        MiniChip("A/B") { onVfo("SWAP") }
                        MiniChip("A=B") { onVfo("EQ") }
                    }
                    if (rig.capabilities.supportsSplit) {
                        MiniChip("SPLIT", active = rig.splitOn, activeColor = NrlRed) { onToggleSplit() }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = NrlBlue.copy(alpha = 0.14f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenKeypad),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.Dialpad, contentDescription = null, tint = NrlBlue, modifier = Modifier.size(14.dp))
                        Text("直输", color = NrlBlue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MeterBar(
    label: String,
    progress: Float,
    valueText: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 10.sp, color = NrlSecondary, fontWeight = FontWeight.SemiBold)
            Text(valueText, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = color)
        }
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            color = color,
            trackColor = NrlElevated,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RigBandAndModeCard(
    rig: RigState,
    onSelectBand: (com.nrlptt.pttapp.rig.model.RigBandPreset) -> Unit,
    onSelectMode: (String) -> Unit,
    onSelectFilter: (Int) -> Unit,
    onToggleData: () -> Unit,
) {
    NrlCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("波段", fontSize = 11.sp, color = NrlSecondary, fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(rig.bands, key = { it.label }) { band ->
                    val inBand = abs(rig.frequencyHz - band.frequencyHz) < 500_000L
                    FilterChip(
                        selected = inBand,
                        onClick = { onSelectBand(band) },
                        label = { Text(band.label, fontSize = 12.sp) },
                    )
                }
            }
            Text("模式", fontSize = 11.sp, color = NrlSecondary, fontWeight = FontWeight.SemiBold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                rig.modes.forEach { mode ->
                    FilterChip(
                        selected = rig.mode.equals(mode, ignoreCase = true),
                        onClick = { onSelectMode(mode) },
                        label = { Text(mode, fontSize = 12.sp) },
                    )
                }
                if (rig.capabilities.supportsDataMode) {
                    FilterChip(
                        selected = rig.dataMode,
                        onClick = onToggleData,
                        label = { Text("DATA", fontSize = 12.sp) },
                    )
                }
                if (rig.capabilities.supportsFilterSelect) {
                    listOf(1, 2, 3).forEach { fil ->
                        FilterChip(
                            selected = rig.filterIndex == fil,
                            onClick = { onSelectFilter(fil) },
                            label = { Text("FIL$fil", fontSize = 11.sp) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RigFunctionsCard(
    rig: RigState,
    onToggle: (RigToggleKind, Int) -> Unit,
    onPower: (Boolean) -> Unit,
) {
    val caps = rig.capabilities
    val toggles = caps.toggles.filter { it != RigToggleKind.DATA && it != RigToggleKind.SPLIT }
    if (toggles.isEmpty() && !caps.supportsPowerControl) return

    NrlCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("功能开关", fontSize = 11.sp, color = NrlSecondary, fontWeight = FontWeight.SemiBold)
                if (caps.supportsPowerControl) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniChip("开机", active = rig.rigPowerOn == true, activeColor = NrlGreen) { onPower(true) }
                        MiniChip("关机", active = rig.rigPowerOn == false, activeColor = NrlRed) { onPower(false) }
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                toggles.forEach { toggle ->
                    when (toggle) {
                        RigToggleKind.PREAMP -> {
                            val opts = caps.preampOptions
                            val current = opts.firstOrNull { it.code == rig.preampCode } ?: opts.firstOrNull()
                            val next = nextOption(opts, rig.preampCode)
                            FunctionChip(
                                label = current?.label?.let { if (it == "OFF") "PRE: OFF" else it } ?: "PRE",
                                active = rig.preampCode != 0,
                                onClick = { next?.let { onToggle(RigToggleKind.PREAMP, it.code) } },
                            )
                        }
                        RigToggleKind.ATT -> {
                            val opts = caps.attOptions
                            val current = opts.firstOrNull { it.code == rig.attCode } ?: opts.firstOrNull()
                            val next = nextOption(opts, rig.attCode)
                            FunctionChip(
                                label = current?.label?.let { if (it == "OFF") "ATT: OFF" else "ATT $it" } ?: "ATT",
                                active = rig.attCode != 0,
                                onClick = { next?.let { onToggle(RigToggleKind.ATT, it.code) } },
                            )
                        }
                        RigToggleKind.AGC -> {
                            val opts = caps.agcOptions
                            val current = opts.firstOrNull { it.code == rig.agcCode } ?: opts.firstOrNull()
                            val next = nextOption(opts, rig.agcCode)
                            FunctionChip(
                                label = "AGC ${current?.label ?: ""}",
                                active = true,
                                activeColor = NrlTeal,
                                onClick = { next?.let { onToggle(RigToggleKind.AGC, it.code) } },
                            )
                        }
                        RigToggleKind.NB -> FunctionChip("NB", rig.nbOn) { onToggle(toggle, if (rig.nbOn) 0 else 1) }
                        RigToggleKind.NR -> FunctionChip("NR", rig.nrOn) { onToggle(toggle, if (rig.nrOn) 0 else 1) }
                        RigToggleKind.ANF -> FunctionChip("ANF", rig.anfOn) { onToggle(toggle, if (rig.anfOn) 0 else 1) }
                        RigToggleKind.COMP -> FunctionChip("COMP", rig.compOn) { onToggle(toggle, if (rig.compOn) 0 else 1) }
                        RigToggleKind.VOX -> FunctionChip("VOX", rig.voxOn) { onToggle(toggle, if (rig.voxOn) 0 else 1) }
                        RigToggleKind.BK_IN -> FunctionChip("BK-IN", rig.bkInOn) { onToggle(toggle, if (rig.bkInOn) 0 else 1) }
                        RigToggleKind.TUNER -> {
                            FunctionChip(
                                label = if (rig.tunerOn) "ATU ON" else "ATU OFF",
                                active = rig.tunerOn,
                                activeColor = NrlGreen,
                                onClick = { onToggle(RigToggleKind.TUNER, if (rig.tunerOn) 0 else 1) },
                            )
                            FunctionChip(
                                label = if (rig.tuningActive) "调谐中..." else "TUNE",
                                active = rig.tuningActive,
                                activeColor = NrlOrange,
                                onClick = { onToggle(RigToggleKind.TUNER, 2) },
                            )
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun RigSlidersCard(
    rig: RigState,
    onSliderChange: (RigSliderKind, Int) -> Unit,
) {
    NrlCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("电平与增益", fontSize = 11.sp, color = NrlSecondary, fontWeight = FontWeight.SemiBold)
            rig.capabilities.sliders.forEach { slider ->
                val value = when (slider) {
                    RigSliderKind.RF_POWER -> rig.rfPowerPct
                    RigSliderKind.AF_GAIN -> rig.afGainPct
                    RigSliderKind.RF_GAIN -> rig.rfGainPct
                    RigSliderKind.SQL -> rig.sqlPct
                    RigSliderKind.MIC_GAIN -> rig.micGainPct
                    RigSliderKind.NR_LEVEL -> rig.nrLevelPct
                }
                val displayText = if (slider == RigSliderKind.RF_POWER) {
                    "${value}% (${(value * rig.maxPowerWatts) / 100}W)"
                } else {
                    "${value}%"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(slider.label, fontSize = 12.sp, color = NrlText, modifier = Modifier.width(52.dp))
                    Slider(
                        value = value.toFloat(),
                        onValueChange = { onSliderChange(slider, it.toInt()) },
                        valueRange = 0f..100f,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        displayText,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = NrlSecondary,
                        modifier = Modifier.width(72.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun RigSerialConsoleCard(
    rig: RigState,
    rawInput: String,
    onRawInputChange: (String) -> Unit,
    onSendRaw: () -> Unit,
    onClear: () -> Unit,
) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }
    NrlCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("串口调试终端", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NrlText)
                    Text("TX ${rig.txBytesTotal} B · RX ${rig.rxBytesTotal} B", fontSize = 11.sp, color = NrlSecondary)
                }
                TextButton(onClick = onClear) { Text("清空", fontSize = 12.sp) }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 90.dp, max = 180.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF101318))
                    .padding(8.dp),
            ) {
                if (rig.serialLogs.isEmpty()) {
                    Text("暂无串口透传数据", color = Color(0xFF6B7280), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                } else {
                    LazyColumn(reverseLayout = false, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(rig.serialLogs.takeLast(40)) { entry ->
                            val color = when (entry.direction) {
                                "TX" -> Color(0xFFFFC200)
                                "RX" -> Color(0xFF4ADE80)
                                else -> Color(0xFF93C5FD)
                            }
                            Text(
                                "${formatter.format(Date(entry.timestampMs))} [${entry.direction}] ${entry.text}",
                                color = color,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 14.sp,
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = onRawInputChange,
                    placeholder = {
                        Text(
                            if (rig.protocol == RigProtocolFamily.ICOM_CIV) "输入 HEX，如 03 或 FE FE 5E E0 03 FD" else "输入 CAT 命令，如 FA;",
                            fontSize = 11.sp,
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = onSendRaw) {
                    Icon(Icons.Rounded.Send, contentDescription = "发送", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun RigBottomPttBar(
    isTx: Boolean,
    onPttDown: () -> Unit,
    onPttUp: () -> Unit,
) {
    val scale by animateFloatAsState(if (isTx) 0.985f else 1f, label = "rigPttScale")
    Surface(
        color = NrlCard,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .height(50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(
                        if (isTx) listOf(Color(0xFFEF4444), Color(0xFFDC2626))
                        else listOf(NrlBlue, Color(0xFF1D4ED8)),
                    ),
                )
                .border(
                    1.dp,
                    if (isTx) Color(0xFFFFA39E) else Color(0xFF60A5FA).copy(alpha = 0.65f),
                    RoundedCornerShape(14.dp),
                )
                .rigHybridPttGesture(
                    isTx = isTx,
                    onPttDown = onPttDown,
                    onPttUp = onPttUp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                Text(
                    if (isTx) "正在发射 · 轻按结束" else "按住发射 / 轻按锁定",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun RigKeypadDialog(
    range: LongRange,
    initialHz: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val keypad = remember(range) { YaesuFrequencyKeypad(range) }
    var digits by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("输入频率（Hz）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    digits.ifEmpty { initialHz.toString() },
                    fontSize = 24.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = NrlBlue,
                )
                Text(
                    "范围: ${range.first / 1000.0} kHz – ${range.last / 1_000_000.0} MHz",
                    fontSize = 11.sp,
                    color = NrlSecondary,
                )
                listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9')).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { d ->
                            OutlinedButton(
                                onClick = {
                                    keypad.input(d)
                                    digits = keypad.digits
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(d.toString()) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { keypad.clear(); digits = "" }, modifier = Modifier.weight(1f)) { Text("清空") }
                    OutlinedButton(onClick = { keypad.input('0'); digits = keypad.digits }, modifier = Modifier.weight(1f)) { Text("0") }
                    OutlinedButton(onClick = { keypad.backspace(); digits = keypad.digits }, modifier = Modifier.weight(1f)) { Text("←") }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { keypad.confirm()?.let(onConfirm) },
                enabled = keypad.confirm() != null,
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun RigFavoritesSheet(
    state: AppUiState,
    rig: RigState,
    onAddCurrent: () -> Unit,
    onSelect: (com.nrlptt.pttapp.yaesu.YaesuFavorite) -> Unit,
    onDelete: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("常用频率收藏", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NrlText)
            Button(onClick = onAddCurrent) {
                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(String.format(Locale.US, "收藏 %.3f", rig.frequencyHz / 1e6), fontSize = 12.sp)
            }
        }
        LazyColumn(
            modifier = Modifier.heightIn(max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(state.yaesuFavorites, key = { it.id }) { fav ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(NrlElevated)
                        .clickable { onSelect(fav) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(fav.label.ifBlank { "未命名" }, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NrlText)
                        Text(
                            String.format(Locale.US, "%.6f MHz · %s", fav.frequencyHz / 1e6, fav.mode),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = NrlSecondary,
                        )
                    }
                    IconButton(onClick = { onDelete(fav.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "删除收藏", tint = NrlRed, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RigProfileAndConfigSheet(
    config: RigUserConfig,
    onSelectProfile: (String) -> Unit,
    onSelectSkin: (RigUiSkin) -> Unit,
    onToggleDemo: (Boolean) -> Unit,
    onSaveConfig: (RigUserConfig) -> Unit,
) {
    val activeProfile = RigCatalog.byId(config.selectedProfileId)
    var modelDropdownExpanded by remember { mutableStateOf(false) }
    var civAddrText by remember(config.civAddress, config.selectedProfileId) { mutableStateOf(config.civAddressHex) }
    var ctrlAddrText by remember(config.controllerAddress) { mutableStateOf(config.controllerAddressHex) }
    var baudRate by remember(config.baudRate, config.selectedProfileId) { mutableStateOf(config.baudRate) }
    var pttPolicy by remember(config.pttPolicy, config.selectedProfileId) { mutableStateOf(config.pttPolicy) }
    var pollMs by remember(config.pollIntervalMs) { mutableStateOf(config.pollIntervalMs) }
    var filterEcho by remember(config.filterEcho) { mutableStateOf(config.filterEcho) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("电台设置", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NrlText)
        Text("界面皮肤", fontSize = 12.sp, color = NrlSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RigUiSkin.entries.forEach { skin ->
                FilterChip(
                    selected = config.uiSkin == skin,
                    onClick = { onSelectSkin(skin) },
                    label = { Text(skin.displayName) },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("离线演示模式（无需连接电台）", fontSize = 13.sp, color = NrlText)
            Switch(checked = config.demoMode, onCheckedChange = onToggleDemo)
        }
        Text("电台型号", fontSize = 12.sp, color = NrlSecondary)
        Box(Modifier.fillMaxWidth()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = NrlElevated,
                border = androidx.compose.foundation.BorderStroke(1.dp, NrlBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { modelDropdownExpanded = true },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${activeProfile.brand.displayName} ${activeProfile.modelName}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NrlText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            activeProfile.subtitle,
                            fontSize = 11.sp,
                            color = NrlSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (activeProfile.protocol == RigProtocolFamily.ICOM_CIV) {
                        Text(
                            "0x${activeProfile.defaultCivAddress.toString(16).uppercase().padStart(2, '0')}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = NrlBlue,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(NrlBlue.copy(alpha = 0.12f))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "选择电台型号",
                        tint = NrlSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            DropdownMenu(
                expanded = modelDropdownExpanded,
                onDismissRequest = { modelDropdownExpanded = false },
                modifier = Modifier.heightIn(max = 360.dp),
            ) {
                RigCatalog.allProfiles.forEach { profile ->
                    val selected = profile.id == config.selectedProfileId
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    "${profile.brand.displayName} ${profile.modelName}",
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) NrlBlue else NrlText,
                                )
                                Text(
                                    profile.subtitle,
                                    fontSize = 11.sp,
                                    color = NrlSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        trailingIcon = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (profile.protocol == RigProtocolFamily.ICOM_CIV) {
                                    Text(
                                        "0x${profile.defaultCivAddress.toString(16).uppercase().padStart(2, '0')}",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = NrlSecondary,
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = NrlBlue,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        },
                        onClick = {
                            onSelectProfile(profile.id)
                            modelDropdownExpanded = false
                        },
                    )
                }
            }
        }

        if (activeProfile.protocol == RigProtocolFamily.ICOM_CIV) {
            HorizontalDivider(color = NrlDivider)
            Text("CI-V 串口参数（${activeProfile.modelName}）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NrlText)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = civAddrText,
                    onValueChange = { civAddrText = it.filter { ch -> ch.isDigit() || ch.lowercaseChar() in 'a'..'f' }.take(2).uppercase() },
                    label = { Text("电台地址 HEX") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = ctrlAddrText,
                    onValueChange = { ctrlAddrText = it.filter { ch -> ch.isDigit() || ch.lowercaseChar() in 'a'..'f' }.take(2).uppercase() },
                    label = { Text("控制器地址 HEX") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Text("波特率", fontSize = 12.sp, color = NrlSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(4800, 9600, 19200).forEach { rate ->
                    FilterChip(selected = baudRate == rate, onClick = { baudRate = rate }, label = { Text("$rate") })
                }
            }
            Text("PTT 发射策略", fontSize = 12.sp, color = NrlSecondary)
            if (activeProfile.capabilities.supportsSoftPtt) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RigPttPolicy.entries.forEach { policy ->
                        FilterChip(
                            selected = pttPolicy == policy,
                            onClick = { pttPolicy = policy },
                            label = { Text(policy.label, fontSize = 11.sp) },
                        )
                    }
                }
            } else {
                Text(
                    "${activeProfile.modelName} 硬件无 CI-V 软 PTT 指令 (1C 00)，自动使用 NRL 盒子硬件 PTT。",
                    fontSize = 11.sp,
                    color = NrlOrange,
                )
            }
            Text("状态轮询间隔", fontSize = 12.sp, color = NrlSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(500L to "500ms", 1000L to "1s", 2000L to "2s", 0L to "关闭").forEach { (ms, label) ->
                    FilterChip(selected = pollMs == ms, onClick = { pollMs = ms }, label = { Text(label) })
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("过滤单线 CI-V 回显", fontSize = 13.sp, color = NrlText)
                Switch(checked = filterEcho, onCheckedChange = { filterEcho = it })
            }
            Button(
                onClick = {
                    val civ = civAddrText.toIntOrNull(16)?.coerceIn(0x01, 0xEF) ?: activeProfile.defaultCivAddress
                    val ctrl = ctrlAddrText.toIntOrNull(16)?.coerceIn(0x01, 0xEF) ?: 0xE0
                    onSaveConfig(
                        config.copy(
                            civAddress = civ,
                            controllerAddress = ctrl,
                            baudRate = baudRate,
                            pttPolicy = if (activeProfile.capabilities.supportsSoftPtt) pttPolicy else RigPttPolicy.HARDWARE_ONLY,
                            pollIntervalMs = pollMs,
                            filterEcho = filterEcho,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存并重新连接 CI-V") }
        } else {
            Button(
                onClick = { onSaveConfig(config) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("使用 ${activeProfile.modelName}") }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun FunctionChip(
    label: String,
    active: Boolean,
    activeColor: Color = NrlBlue,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (active) activeColor.copy(alpha = 0.16f) else NrlElevated,
        border = if (active) androidx.compose.foundation.BorderStroke(1.dp, activeColor.copy(alpha = 0.6f)) else null,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) activeColor else NrlText,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun MiniChip(
    label: String,
    active: Boolean = false,
    activeColor: Color = NrlBlue,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = if (active) activeColor.copy(alpha = 0.18f) else NrlElevated,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) activeColor else NrlText,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private fun nextOption(options: List<RigOption>, currentCode: Int): RigOption? {
    if (options.isEmpty()) return null
    val idx = options.indexOfFirst { it.code == currentCode }
    return options[(idx + 1) % options.size]
}
