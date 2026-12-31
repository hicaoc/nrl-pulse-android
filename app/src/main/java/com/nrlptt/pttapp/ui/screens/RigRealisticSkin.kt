package com.nrlptt.pttapp.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.ConnectionStatus
import com.nrlptt.pttapp.rig.model.RigConnectionState
import com.nrlptt.pttapp.rig.model.RigMeterKind
import com.nrlptt.pttapp.rig.model.RigMeterMath
import com.nrlptt.pttapp.rig.model.RigOption
import com.nrlptt.pttapp.rig.model.RigProtocolFamily
import com.nrlptt.pttapp.rig.model.RigPttPolicy
import com.nrlptt.pttapp.rig.model.RigSliderKind
import com.nrlptt.pttapp.rig.model.RigState
import com.nrlptt.pttapp.rig.model.RigToggleKind
import com.nrlptt.pttapp.rig.model.RigUiSkin
import com.nrlptt.pttapp.rig.model.RigUserConfig
import com.nrlptt.pttapp.yaesu.YaesuTuner
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private object PanelPalette {
    val chassisTop = Color(0xFF1F242D)
    val chassisBottom = Color(0xFF101318)
    val bezel = Color(0xFF2B313C)
    val bezelBorder = Color(0xFF3E4654)
    val lcdBg = Color(0xFF070B0E)
    val lcdGhost = Color(0xFF1B2328)
    val amber = Color(0xFFFFBC1A)
    val amberDim = Color(0xFF8C6410)
    val green = Color(0xFF32E67A)
    val red = Color(0xFFFF453A)
    val cyan = Color(0xFF38BDF8)
    val purple = Color(0xFFC084FC)
    val lcdDivider = Color(0xFF1F2730)
    val lcdDotOff = Color(0xFF171F26)
    val silkscreen = Color(0xFFAAB4C4)
    val silkscreenDim = Color(0xFF6B7688)
    val buttonTop = Color(0xFF2E3440)
    val buttonBottom = Color(0xFF191D24)
    val buttonPressed = Color(0xFF14181F)
}

private data class VfoStepPreset(
    val label: String,
    val segment: String,
    val multiplier: Int,
)

private const val VFO_THROTTLE_MS = 200L

private class DialThrottleState(
    var lastSentHz: Long = 0L,
    var lastSentAtMs: Long = 0L,
)

private val vfoStepPresets = listOf(
    VfoStepPreset("10Hz", "Hz", 10),
    VfoStepPreset("100Hz", "Hz", 100),
    VfoStepPreset("1kHz", "kHz", 1),
    VfoStepPreset("10kHz", "kHz", 10),
    VfoStepPreset("100kHz", "kHz", 100),
    VfoStepPreset("1MHz", "MHz", 1),
)

@Composable
internal fun RealisticRigPanelScreen(
    state: AppUiState,
    rig: RigState,
    config: RigUserConfig,
    needsPrivateRoom: Boolean,
    showSerialLog: Boolean,
    rawInput: String,
    pttLocked: Boolean,
    onAction: (AppAction) -> Unit,
    onOpenRooms: () -> Unit,
    onOpenPicker: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenKeypad: () -> Unit,
    onToggleLog: () -> Unit,
    onRawInputChange: (String) -> Unit,
    onToggleLock: () -> Unit,
    onPttDown: () -> Unit,
    onPttUp: () -> Unit,
) {
    var stepIndex by remember { mutableIntStateOf(2) } // default 1kHz
    var dialLocked by remember { mutableStateOf(false) }
    var tuningSegment by remember { mutableStateOf("kHz") }
    var dialPreviewHz by remember { mutableStateOf<Long?>(null) }
    val dialThrottle = remember { DialThrottleState() }
    val currentStep = vfoStepPresets[stepIndex.coerceIn(0, vfoStepPresets.lastIndex)]
    val isTx = if (config.demoMode) rig.isTransmitting else (state.isTransmitting || rig.isTransmitting)
    val displayedFrequencyHz = dialPreviewHz ?: rig.frequencyHz

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PanelPalette.chassisTop, PanelPalette.chassisBottom))),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 5.dp),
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

            RealisticFaceplateHeader(
                rig = rig,
                config = config,
                isTx = isTx,
                showSerialLog = showSerialLog,
                onOpenPicker = onOpenPicker,
                onOpenSkinPicker = onOpenSkinPicker,
                onToggleDemo = { onAction(AppAction.SetRigDemoMode(!config.demoMode)) },
                onOpenFavorites = onOpenFavorites,
                onToggleLog = onToggleLog,
                onSync = { onAction(AppAction.RigCommand("sync")) },
            )

            rig.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = PanelPalette.red.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, PanelPalette.red.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        err,
                        color = PanelPalette.red,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }

            // Main recessed faceplate bezel housing LCD + integrated LED dot-bar meters
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF232831), Color(0xFF14171D))))
                    .border(1.dp, PanelPalette.bezelBorder, RoundedCornerShape(14.dp))
                    .padding(10.dp),
            ) {
                CornerScrews()
                RealisticLcdPanel(
                    rig = rig,
                    displayedFrequencyHz = displayedFrequencyHz,
                    isTx = isTx,
                    tuningSegment = tuningSegment,
                    onSelectSegment = { seg ->
                        tuningSegment = seg
                        val idx = when (seg) {
                            "MHz" -> 5
                            "kHz" -> 2
                            else -> 1
                        }
                        stepIndex = idx
                    },
                    onOpenKeypad = onOpenKeypad,
                    onVfo = { cmd -> onAction(AppAction.RigCommand("vfo", cmd)) },
                    onToggleSplit = {
                        onAction(AppAction.RigCommand("split", (!rig.splitOn).toString()))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }

            // VFO Dial Deck
            VfoDialDeck(
                currentStep = currentStep,
                dialLocked = dialLocked,
                isTx = isTx,
                onCycleStep = { stepIndex = (stepIndex + 1) % vfoStepPresets.size },
                onSelectStep = { idx ->
                    stepIndex = idx
                    tuningSegment = vfoStepPresets[idx].segment
                },
                onToggleDialLock = { dialLocked = !dialLocked },
                onFineStep = { detents ->
                    if (!dialLocked && detents != 0) {
                        val totalSteps = detents * currentStep.multiplier
                        onAction(AppAction.RigCommand("tune", currentStep.segment, totalSteps.toString()))
                    }
                },
                onWheelStart = {
                    val base = dialPreviewHz ?: rig.frequencyHz
                    dialPreviewHz = base
                    dialThrottle.lastSentHz = base
                    dialThrottle.lastSentAtMs = android.os.SystemClock.uptimeMillis()
                },
                onWheelDelta = { detents ->
                    if (!dialLocked && detents != 0) {
                        val base = dialPreviewHz ?: rig.frequencyHz
                        val nextHz = YaesuTuner.tune(base, currentStep.segment, detents * currentStep.multiplier, rig.frequencyRange)
                        dialPreviewHz = nextHz
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - dialThrottle.lastSentAtMs >= VFO_THROTTLE_MS && nextHz != dialThrottle.lastSentHz) {
                            onAction(AppAction.RigCommand("frequency", nextHz.toString()))
                            dialThrottle.lastSentHz = nextHz
                            dialThrottle.lastSentAtMs = now
                        }
                    }
                },
                onWheelEnd = {
                    val finalHz = dialPreviewHz
                    if (finalHz != null && finalHz != dialThrottle.lastSentHz) {
                        onAction(AppAction.RigCommand("frequency", finalHz.toString()))
                        dialThrottle.lastSentHz = finalHz
                        dialThrottle.lastSentAtMs = android.os.SystemClock.uptimeMillis()
                    }
                    dialPreviewHz = null
                },
            )

            // Rotary Potentiometer Bank
            if (rig.capabilities.sliders.isNotEmpty()) {
                RotaryKnobBank(
                    rig = rig,
                    onSliderChange = { kind, pct ->
                        onAction(AppAction.RigCommand("slider", kind.name, pct.toString()))
                    },
                )
            }

            // Hardware push-button matrix
            HardwareBandModeFunctions(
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
                onToggle = { kind, value ->
                    onAction(AppAction.RigCommand("toggle", kind.name, value.toString()))
                },
                onPower = { on -> onAction(AppAction.RigCommand("power", on.toString())) },
            )

            AnimatedVisibility(visible = showSerialLog) {
                RigSerialConsoleCard(
                    rig = rig,
                    rawInput = rawInput,
                    onRawInputChange = onRawInputChange,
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

        RealisticBottomPttDock(
            state = state,
            rig = rig,
            config = config,
            pttLocked = pttLocked,
            onToggleLock = onToggleLock,
            onPttDown = onPttDown,
            onPttUp = onPttUp,
        )
    }
}

@Composable
private fun CornerScrews() {
    Box(Modifier.fillMaxSize()) {
        ScrewDot(Modifier.align(Alignment.TopStart))
        ScrewDot(Modifier.align(Alignment.TopEnd))
        ScrewDot(Modifier.align(Alignment.BottomStart))
        ScrewDot(Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun ScrewDot(modifier: Modifier = Modifier) {
    Canvas(modifier.size(8.dp)) {
        val r = size.minDimension / 2f
        drawCircle(Color(0xFF0E1115), radius = r)
        drawCircle(
            brush = Brush.linearGradient(listOf(Color(0xFF5A6373), Color(0xFF1D222B))),
            radius = r * 0.82f,
        )
        drawLine(
            color = Color(0xFF14171D),
            start = Offset(r * 0.45f, r * 0.45f),
            end = Offset(size.width - r * 0.45f, size.height - r * 0.45f),
            strokeWidth = 1.2f,
        )
    }
}

@Composable
private fun RealisticFaceplateHeader(
    rig: RigState,
    config: RigUserConfig,
    isTx: Boolean,
    showSerialLog: Boolean,
    onOpenPicker: () -> Unit,
    onOpenSkinPicker: () -> Unit,
    onToggleDemo: () -> Unit,
    onOpenFavorites: () -> Unit,
    onToggleLog: () -> Unit,
    onSync: () -> Unit,
) {
    val linkColor = when (rig.connection) {
        RigConnectionState.CONNECTED -> PanelPalette.green
        RigConnectionState.CONNECTING -> PanelPalette.amber
        RigConnectionState.ERROR -> PanelPalette.red
        RigConnectionState.DETACHED -> Color(0xFF475060)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF262B34), Color(0xFF15181E))))
            .border(1.dp, PanelPalette.bezelBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpenPicker),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    rig.brand.displayName.uppercase(Locale.US),
                    color = PanelPalette.silkscreenDim,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    rig.modelName,
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(1.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LedDot("LINK", linkColor, lit = rig.connection == RigConnectionState.CONNECTED || rig.connection == RigConnectionState.CONNECTING)
                LedDot(if (isTx) "TX" else "RX", if (isTx) PanelPalette.red else PanelPalette.green, lit = true)
                if (config.demoMode) {
                    LedDot("DEMO", PanelPalette.cyan, lit = true)
                }
                if (rig.protocol == RigProtocolFamily.ICOM_CIV) {
                    Text(
                        "0x${config.civAddressHex}",
                        color = PanelPalette.cyan,
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.verticalGradient(
                            if (config.demoMode) listOf(Color(0xFF0E4A52), Color(0xFF092B30))
                            else listOf(PanelPalette.buttonTop, PanelPalette.buttonBottom),
                        ),
                    )
                    .border(1.dp, if (config.demoMode) PanelPalette.cyan else PanelPalette.bezelBorder, RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleDemo),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.PlayCircle,
                    contentDescription = if (config.demoMode) "退出演示模式" else "演示模式",
                    tint = if (config.demoMode) PanelPalette.cyan else PanelPalette.silkscreen,
                    modifier = Modifier.size(14.dp),
                )
            }
            FaceplateIconBtn(Icons.Rounded.Palette, PanelPalette.amber, "切换皮肤", onOpenSkinPicker)
            FaceplateIconBtn(Icons.Rounded.Bookmark, PanelPalette.cyan, "频率收藏", onOpenFavorites)
            FaceplateIconBtn(Icons.Rounded.Terminal, if (showSerialLog) PanelPalette.amber else PanelPalette.silkscreen, "串口日志", onToggleLog)
            FaceplateIconBtn(Icons.Rounded.Refresh, PanelPalette.green, "同步", onSync)
            FaceplateIconBtn(Icons.Rounded.Tune, PanelPalette.silkscreen, "设置", onOpenPicker)
        }
    }
}

@Composable
private fun LedDot(label: String, color: Color, lit: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(if (lit) color else color.copy(alpha = 0.28f)),
        )
        Text(
            label,
            color = if (lit) PanelPalette.silkscreen else PanelPalette.silkscreenDim,
            fontSize = 8.5.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun FaceplateIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Brush.verticalGradient(listOf(PanelPalette.buttonTop, PanelPalette.buttonBottom)))
            .border(1.dp, Color(0xFF3E4654), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun RealisticLcdPanel(
    rig: RigState,
    displayedFrequencyHz: Long,
    isTx: Boolean,
    tuningSegment: String,
    onSelectSegment: (String) -> Unit,
    onOpenKeypad: () -> Unit,
    onVfo: (String) -> Unit,
    onToggleSplit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mainColor = if (isTx) PanelPalette.red else PanelPalette.amber
    val sProgress = if (rig.protocol == RigProtocolFamily.YAESU_JSON_GATEWAY) {
        (rig.sMeterRaw / 15f).coerceIn(0f, 1f)
    } else {
        (rig.sMeterRaw / 241f).coerceIn(0f, 1f)
    }
    val txMeters = remember(rig.capabilities.meters) {
        rig.capabilities.meters.filter { it != RigMeterKind.S_METER && it != RigMeterKind.COMP }.take(3)
    }
    val primaryStatusText = if (isTx && txMeters.any { it == RigMeterKind.POWER }) {
        "PO ${(rig.powerPct * rig.maxPowerWatts) / 100}W"
    } else {
        rig.sMeterLabel
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PanelPalette.lcdBg)
            .border(1.5.dp, Color(0xFF2D3440), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Annunciator row with SQL/MUTE and primary S/PO readout merged from traditional meter
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false),
            ) {
                LcdFlag("VFO ${rig.activeVfo}", PanelPalette.cyan, active = true)
                LcdFlag(
                    buildString {
                        append(rig.mode)
                        if (rig.dataMode) append("-D")
                    },
                    mainColor,
                    active = true,
                )
                if (rig.capabilities.supportsFilterSelect) {
                    LcdFlag("FIL${rig.filterIndex}", PanelPalette.green, active = true)
                }
                if (rig.splitOn) LcdFlag("SPLIT", PanelPalette.red, active = true)
                if (rig.preampCode != 0) LcdFlag("PRE", PanelPalette.amber, active = true)
                if (rig.attCode != 0) LcdFlag("ATT", PanelPalette.amber, active = true)
                if (rig.nrOn) LcdFlag("NR", PanelPalette.green, active = true)
                if (rig.nbOn) LcdFlag("NB", PanelPalette.green, active = true)
                if (rig.tunerOn) LcdFlag("ATU", PanelPalette.cyan, active = true)
            }
            Spacer(Modifier.width(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (rig.capabilities.supportsSqlStatus) {
                    Text(
                        if (rig.sqlOpen) "SQL" else "MUTE",
                        color = if (rig.sqlOpen) PanelPalette.green else PanelPalette.silkscreenDim,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFF141B22))
                            .border(
                                0.5.dp,
                                if (rig.sqlOpen) PanelPalette.green.copy(alpha = 0.55f) else Color(0xFF2B343E),
                                RoundedCornerShape(3.dp),
                            )
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
                Text(
                    primaryStatusText,
                    color = if (isTx) PanelPalette.red else PanelPalette.amber,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            if (isTx) PanelPalette.red.copy(alpha = 0.16f) else PanelPalette.amber.copy(alpha = 0.14f),
                        )
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }

        // Main 5x7 dot-matrix instrument frequency readout
        DotMatrixFrequencyReadout(
            frequencyHz = displayedFrequencyHz,
            mainColor = mainColor,
            tuningSegment = tuningSegment,
            onSelectSegment = onSelectSegment,
            rightAligned = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
        )

        // Sub LCD row: VFO B + micro keys
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (rig.capabilities.supportsVfoControl || rig.capabilities.supportsDualVfoRead) {
                Text(
                    String.format(Locale.US, "B %.6f %s", rig.vfoBHz / 1e6, rig.vfoBMode),
                    color = PanelPalette.green.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            } else {
                Text(
                    rig.transport.label,
                    color = PanelPalette.silkscreenDim,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (rig.capabilities.supportsVfoControl) {
                    LcdMicroKey("A/B") { onVfo("SWAP") }
                    LcdMicroKey("A=B") { onVfo("EQ") }
                }
                if (rig.capabilities.supportsSplit) {
                    LcdMicroKey("SPL", active = rig.splitOn, activeColor = PanelPalette.red, onClick = onToggleSplit)
                }
                LcdMicroKey("直输", icon = true, onClick = onOpenKeypad)
            }
        }

        // Hairline divider separating LCD frequency section from LED dot-bar meters
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 1.dp)
                .height(0.5.dp)
                .background(PanelPalette.lcdDivider),
        )

        // Row 1: full-width 24-dot LED S-METER
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "S-METER",
                color = PanelPalette.silkscreenDim,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            LedDotMeterBar(
                progress = sProgress,
                dotCount = 24,
                modifier = Modifier
                    .weight(1f)
                    .height(7.dp),
                colorForDot = { index, count ->
                    val frac = (index + 1).toFloat() / count.toFloat()
                    when {
                        frac > 0.78f -> PanelPalette.red
                        frac > 0.55f -> PanelPalette.amber
                        else -> PanelPalette.green
                    }
                },
            )
            Text(
                rig.sMeterLabel,
                color = PanelPalette.amber,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
        }

        // Row 2: 3-column 12-dot LED TX meters (PWR / SWR / ALC / VD / ID)
        if (txMeters.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                txMeters.forEach { meter ->
                    when (meter) {
                        RigMeterKind.POWER -> LcdCompactDotMeter(
                            label = "PWR",
                            valueText = "${(rig.powerPct * rig.maxPowerWatts) / 100}W",
                            valueColor = PanelPalette.amber,
                            progress = (rig.powerPct / 100f).coerceIn(0f, 1f),
                            modifier = Modifier.weight(1f),
                            colorForDot = { idx, count ->
                                val f = (idx + 1).toFloat() / count
                                when {
                                    f > 0.80f -> PanelPalette.red
                                    f > 0.50f -> PanelPalette.amber
                                    else -> PanelPalette.green
                                }
                            },
                        )
                        RigMeterKind.SWR -> {
                            val swrValue = RigMeterMath.normalizeSwr(rig.swr)
                            LcdCompactDotMeter(
                                label = "SWR",
                                valueText = RigMeterMath.formatSwr(swrValue),
                                valueColor = when {
                                    !swrValue.isFinite() || swrValue >= 3.0 -> PanelPalette.red
                                    swrValue >= 2.0 -> PanelPalette.amber
                                    else -> PanelPalette.cyan
                                },
                                progress = RigMeterMath.swrProgress(swrValue),
                                modifier = Modifier.weight(1f),
                                colorForDot = { idx, count ->
                                    val f = (idx + 1).toFloat() / count
                                    when {
                                        f > 0.50f -> PanelPalette.red
                                        f > 0.33f -> PanelPalette.amber
                                        else -> PanelPalette.cyan
                                    }
                                },
                            )
                        }
                        RigMeterKind.ALC -> LcdCompactDotMeter(
                            label = "ALC",
                            valueText = "${rig.alcPct}%",
                            valueColor = PanelPalette.purple,
                            progress = (rig.alcPct / 100f).coerceIn(0f, 1f),
                            modifier = Modifier.weight(1f),
                            colorForDot = { idx, count ->
                                val f = (idx + 1).toFloat() / count
                                when {
                                    f > 0.80f -> PanelPalette.red
                                    f > 0.60f -> PanelPalette.amber
                                    else -> PanelPalette.purple
                                }
                            },
                        )
                        RigMeterKind.VD -> LcdCompactDotMeter(
                            label = "VD",
                            valueText = String.format(Locale.US, "%.1fV", (rig.vdRaw / 241f) * 16f),
                            valueColor = PanelPalette.cyan,
                            progress = (rig.vdRaw / 241f).coerceIn(0f, 1f),
                            modifier = Modifier.weight(1f),
                            colorForDot = { _, _ -> PanelPalette.cyan },
                        )
                        RigMeterKind.ID -> LcdCompactDotMeter(
                            label = "ID",
                            valueText = String.format(Locale.US, "%.1fA", (rig.idRaw / 241f) * 25f),
                            valueColor = PanelPalette.cyan,
                            progress = (rig.idRaw / 241f).coerceIn(0f, 1f),
                            modifier = Modifier.weight(1f),
                            colorForDot = { _, _ -> PanelPalette.cyan },
                        )
                        else -> Unit
                    }
                }
            }
        }
    }
}

private val DOT_MATRIX_5X7: Map<Char, List<String>> = mapOf(
    '0' to listOf("01110", "10001", "10011", "10101", "11001", "10001", "01110"),
    '1' to listOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
    '2' to listOf("01110", "10001", "00001", "00110", "01000", "10000", "11111"),
    '3' to listOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
    '4' to listOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
    '5' to listOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
    '6' to listOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
    '7' to listOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
    '8' to listOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
    '9' to listOf("01110", "10001", "10001", "01111", "00001", "00010", "01100"),
    ' ' to listOf("00000", "00000", "00000", "00000", "00000", "00000", "00000"),
)

private val DOT_MATRIX_DECIMAL: List<String> = listOf(
    "00",
    "00",
    "00",
    "00",
    "00",
    "11",
    "11",
)

private fun dotMatrixCols(text: String): Int {
    var total = 0
    for ((i, ch) in text.withIndex()) {
        total += if (ch == '.') 2 else 5
        if (i < text.lastIndex) total += 1
    }
    return total
}

@Composable
internal fun DotMatrixFrequencyReadout(
    frequencyHz: Long,
    mainColor: Color,
    tuningSegment: String,
    onSelectSegment: (String) -> Unit,
    modifier: Modifier = Modifier,
    rightAligned: Boolean = true,
) {
    val parts = YaesuTuner.parts(frequencyHz)
    val mhzStr = String.format(Locale.US, "%3d.", parts.first)
    val khzStr = String.format(Locale.US, "%03d.", parts.second)
    val hzStr = String.format(Locale.US, "%03d", parts.third)

    val unitWidthDp = 26.dp
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = if (rightAligned) Alignment.CenterEnd else Alignment.Center,
    ) {
        // Total units: mhz(20) + gap(1) + khz(20) + gap(1.2) + hz(17*0.78=13.26) + gap(1.2) = 56.66
        val availableForDots = (maxWidth - unitWidthDp).value.coerceAtLeast(120f)
        val pitch = (availableForDots / 56.66f).coerceIn(2.6f, 4.6f).dp
        val hzPitch = pitch * 0.78f

        Row(verticalAlignment = Alignment.Bottom) {
            DotMatrixSegmentCanvas(
                text = mhzStr,
                pitch = pitch,
                litColor = if (tuningSegment == "MHz") Color.White else mainColor,
                modifier = Modifier.clickable { onSelectSegment("MHz") },
            )
            Spacer(Modifier.width(pitch))
            DotMatrixSegmentCanvas(
                text = khzStr,
                pitch = pitch,
                litColor = if (tuningSegment == "kHz") Color.White else mainColor,
                modifier = Modifier.clickable { onSelectSegment("kHz") },
            )
            Spacer(Modifier.width(pitch * 1.2f))
            DotMatrixSegmentCanvas(
                text = hzStr,
                pitch = hzPitch,
                litColor = if (tuningSegment == "Hz") Color.White else mainColor,
                modifier = Modifier
                    .padding(bottom = 0.5.dp)
                    .clickable { onSelectSegment("Hz") },
            )
            Spacer(Modifier.width(pitch * 1.2f))
            Text(
                "MHz",
                color = PanelPalette.silkscreenDim,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(bottom = 1.dp),
            )
        }
    }
}

@Composable
private fun DotMatrixSegmentCanvas(
    text: String,
    pitch: Dp,
    litColor: Color,
    modifier: Modifier = Modifier,
) {
    val cols = dotMatrixCols(text)
    val rows = 7
    Canvas(
        modifier = modifier.size(width = pitch * cols, height = pitch * rows),
    ) {
        val p = pitch.toPx()
        val dotSize = p * 0.76f
        val dotOffset = (p - dotSize) / 2f
        val haloPad = 0.8.dp.toPx()
        val coreRadius = CornerRadius(0.6.dp.toPx(), 0.6.dp.toPx())
        val haloRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())

        var colCursor = 0
        for ((idx, ch) in text.withIndex()) {
            val glyph = if (ch == '.') DOT_MATRIX_DECIMAL else (DOT_MATRIX_5X7[ch] ?: DOT_MATRIX_5X7[' ']!!)
            val glyphWidth = glyph[0].length
            for (r in 0 until rows) {
                val rowBits = glyph[r]
                for (c in 0 until glyphWidth) {
                    val x = (colCursor + c) * p + dotOffset
                    val y = r * p + dotOffset
                    if (rowBits[c] == '1') {
                        drawRoundRect(
                            color = litColor.copy(alpha = 0.28f),
                            topLeft = Offset(x - haloPad, y - haloPad),
                            size = Size(dotSize + haloPad * 2f, dotSize + haloPad * 2f),
                            cornerRadius = haloRadius,
                        )
                        drawRoundRect(
                            color = litColor,
                            topLeft = Offset(x, y),
                            size = Size(dotSize, dotSize),
                            cornerRadius = coreRadius,
                        )
                    } else {
                        drawRoundRect(
                            color = PanelPalette.lcdDotOff,
                            topLeft = Offset(x, y),
                            size = Size(dotSize, dotSize),
                            cornerRadius = coreRadius,
                        )
                    }
                }
            }
            colCursor += glyphWidth
            if (idx < text.lastIndex) colCursor += 1
        }
    }
}

@Composable
private fun LcdCompactDotMeter(
    label: String,
    valueText: String,
    valueColor: Color,
    progress: Float,
    modifier: Modifier = Modifier,
    colorForDot: (Int, Int) -> Color,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                color = PanelPalette.silkscreenDim,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                valueText,
                color = valueColor,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
            )
        }
        LedDotMeterBar(
            progress = progress,
            dotCount = 12,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            colorForDot = colorForDot,
        )
    }
}

@Composable
private fun LedDotMeterBar(
    progress: Float,
    dotCount: Int,
    modifier: Modifier = Modifier,
    colorForDot: (index: Int, count: Int) -> Color,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
        label = "led_dot_meter",
    )
    Canvas(modifier = modifier) {
        if (dotCount <= 0 || size.width <= 0f || size.height <= 0f) return@Canvas
        val gap = 2.dp.toPx()
        val totalGap = gap * (dotCount - 1)
        val dotW = ((size.width - totalGap) / dotCount).coerceAtLeast(1.5f)
        val dotH = size.height
        val radius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        val haloRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
        val hiRadius = CornerRadius(0.5.dp.toPx(), 0.5.dp.toPx())
        val litCount = (animatedProgress * dotCount).roundToInt().coerceIn(0, dotCount)
        val haloPad = 1.dp.toPx()
        for (i in 0 until dotCount) {
            val x = i * (dotW + gap)
            val isLit = i < litCount
            if (isLit) {
                val c = colorForDot(i, dotCount)
                // Soft outer LED halo
                drawRoundRect(
                    color = c.copy(alpha = 0.35f),
                    topLeft = Offset(x - haloPad, -haloPad),
                    size = Size(dotW + haloPad * 2f, dotH + haloPad * 2f),
                    cornerRadius = haloRadius,
                )
                // Glowing square LED core
                drawRoundRect(
                    color = c,
                    topLeft = Offset(x, 0f),
                    size = Size(dotW, dotH),
                    cornerRadius = radius,
                )
                // Subtle specular pin highlight
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.32f),
                    topLeft = Offset(x + dotW * 0.14f, dotH * 0.12f),
                    size = Size(dotW * 0.72f, dotH * 0.28f),
                    cornerRadius = hiRadius,
                )
            } else {
                drawRoundRect(
                    color = PanelPalette.lcdDotOff,
                    topLeft = Offset(x, 0f),
                    size = Size(dotW, dotH),
                    cornerRadius = radius,
                )
            }
        }
    }
}

@Composable
private fun LcdFlag(text: String, color: Color, active: Boolean) {
    Text(
        text,
        color = if (active) Color(0xFF0A0D10) else PanelPalette.silkscreenDim,
        fontSize = 9.sp,
        fontWeight = FontWeight.ExtraBold,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(if (active) color else Color.Transparent)
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

@Composable
private fun LcdMicroKey(
    label: String,
    active: Boolean = false,
    activeColor: Color = PanelPalette.amber,
    icon: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) activeColor.copy(alpha = 0.25f) else Color(0xFF1A2029))
            .border(1.dp, if (active) activeColor else Color(0xFF333B48), RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (icon) {
            Icon(Icons.Rounded.Dialpad, contentDescription = null, tint = PanelPalette.cyan, modifier = Modifier.size(11.dp))
        }
        Text(
            label,
            color = if (active) activeColor else PanelPalette.silkscreen,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun VfoDialDeck(
    currentStep: VfoStepPreset,
    dialLocked: Boolean,
    isTx: Boolean,
    onCycleStep: () -> Unit,
    onSelectStep: (Int) -> Unit,
    onToggleDialLock: () -> Unit,
    onFineStep: (Int) -> Unit,
    onWheelStart: () -> Unit,
    onWheelDelta: (Int) -> Unit,
    onWheelEnd: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var dialAngleDeg by remember { mutableFloatStateOf(0f) }
    val latestOnWheelStart by rememberUpdatedState(onWheelStart)
    val latestOnWheelDelta by rememberUpdatedState(onWheelDelta)
    val latestOnWheelEnd by rememberUpdatedState(onWheelEnd)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF1F242C), Color(0xFF12151B))))
            .border(1.dp, PanelPalette.bezelBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Step preset strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "STEP",
                color = PanelPalette.silkscreenDim,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp,
            )
            vfoStepPresets.forEachIndexed { idx, preset ->
                val selected = preset == currentStep
                HardwareKey(
                    label = preset.label,
                    active = selected,
                    ledColor = PanelPalette.amber,
                    onClick = { onSelectStep(idx) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left buttons: STEP cycle + minus fine tune
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HardwareRoundButton(
                    label = "STEP",
                    value = currentStep.label,
                    active = true,
                    ledColor = PanelPalette.cyan,
                    onClick = onCycleStep,
                )
                HardwareRoundButton(
                    label = "FINE",
                    value = "−",
                    active = false,
                    ledColor = PanelPalette.amber,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onFineStep(-1)
                    },
                )
            }

            // Center machined aluminum rotary VFO knob
            Box(
                modifier = Modifier
                    .size(152.dp)
                    .pointerInput(dialLocked) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (dialLocked) {
                                waitForUpOrCancellation()
                                return@awaitEachGesture
                            }
                            latestOnWheelStart()
                            val center = Offset(size.width / 2f, size.height / 2f)
                            var prevAngle = atan2(down.position.y - center.y, down.position.x - center.x)
                            var accumDeg = 0f
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    change.consume()
                                    val angle = atan2(change.position.y - center.y, change.position.x - center.x)
                                    var delta = angle - prevAngle
                                    if (delta > PI) delta -= (2.0 * PI).toFloat()
                                    if (delta < -PI) delta += (2.0 * PI).toFloat()
                                    val deltaDeg = (delta * 180.0 / PI).toFloat()
                                    prevAngle = angle
                                    dialAngleDeg += deltaDeg
                                    accumDeg += deltaDeg
                                    val detent = 15f
                                    if (abs(accumDeg) >= detent) {
                                        val steps = (accumDeg / detent).toInt()
                                        accumDeg -= steps * detent
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        latestOnWheelDelta(steps)
                                    }
                                }
                            } finally {
                                latestOnWheelEnd()
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val outerR = size.minDimension / 2f

                    // Outer fixed perimeter scale ring (60 ticks)
                    for (i in 0 until 60) {
                        val deg = i * 6f - 90f
                        val rad = deg * (PI / 180.0)
                        val isMajor = i % 5 == 0
                        val rIn = outerR - (if (isMajor) 9.dp.toPx() else 5.dp.toPx())
                        val rOut = outerR - 1.dp.toPx()
                        drawLine(
                            color = if (isMajor) PanelPalette.silkscreen else PanelPalette.silkscreenDim.copy(alpha = 0.6f),
                            start = Offset(c.x + (cos(rad) * rIn).toFloat(), c.y + (sin(rad) * rIn).toFloat()),
                            end = Offset(c.x + (cos(rad) * rOut).toFloat(), c.y + (sin(rad) * rOut).toFloat()),
                            strokeWidth = if (isMajor) 1.5.dp.toPx() else 0.9.dp.toPx(),
                        )
                    }
                    // Top reference triangle
                    val markerPath = Path().apply {
                        moveTo(c.x, 2.dp.toPx())
                        lineTo(c.x - 4.dp.toPx(), 9.dp.toPx())
                        lineTo(c.x + 4.dp.toPx(), 9.dp.toPx())
                        close()
                    }
                    drawPath(markerPath, color = if (dialLocked) PanelPalette.amber else if (isTx) PanelPalette.red else PanelPalette.cyan)

                    val dialR = outerR - 12.dp.toPx()
                    // Drop shadow under aluminum wheel
                    drawCircle(Color.Black.copy(alpha = 0.55f), radius = dialR + 2.dp.toPx(), center = Offset(c.x, c.y + 3.dp.toPx()))

                    rotate(degrees = dialAngleDeg, pivot = c) {
                        // Knurled edge ridges (48 teeth)
                        for (i in 0 until 48) {
                            val rad = i * 7.5 * (PI / 180.0)
                            drawLine(
                                color = if (i % 2 == 0) Color(0xFF5D6676) else Color(0xFF1D222A),
                                start = Offset(c.x + (cos(rad) * (dialR - 5.dp.toPx())).toFloat(), c.y + (sin(rad) * (dialR - 5.dp.toPx())).toFloat()),
                                end = Offset(c.x + (cos(rad) * dialR).toFloat(), c.y + (sin(rad) * dialR).toFloat()),
                                strokeWidth = 2.dp.toPx(),
                            )
                        }
                        // Brushed aluminum body
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    Color(0xFF424A57),
                                    Color(0xFF8C96A6),
                                    Color(0xFF2B313B),
                                    Color(0xFF7B8596),
                                    Color(0xFF343B46),
                                    Color(0xFF939CAE),
                                    Color(0xFF424A57),
                                ),
                                center = c,
                            ),
                            radius = dialR - 4.dp.toPx(),
                            center = c,
                        )
                        // Recessed concave dark center cap
                        val capR = dialR * 0.72f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFF2D333E), Color(0xFF15181F)),
                                center = Offset(c.x - 6.dp.toPx(), c.y - 6.dp.toPx()),
                                radius = capR * 1.2f,
                            ),
                            radius = capR,
                            center = c,
                        )
                        drawCircle(
                            color = Color(0xFF5A6373).copy(alpha = 0.45f),
                            radius = capR,
                            center = c,
                            style = Stroke(width = 1.dp.toPx()),
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.08f),
                            radius = capR * 0.65f,
                            center = c,
                            style = Stroke(width = 0.8.dp.toPx()),
                        )
                        // Orbiting finger spinner dimple
                        val dimpleOffset = Offset(c.x, c.y - capR * 0.62f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFF0A0C10), Color(0xFF2E3440), Color(0xFF4B5563)),
                                center = Offset(dimpleOffset.x + 2.dp.toPx(), dimpleOffset.y + 2.dp.toPx()),
                                radius = 14.dp.toPx(),
                            ),
                            radius = 12.dp.toPx(),
                            center = dimpleOffset,
                        )
                        drawCircle(
                            color = if (dialLocked) PanelPalette.amber.copy(alpha = 0.6f) else PanelPalette.cyan.copy(alpha = 0.45f),
                            radius = 12.dp.toPx(),
                            center = dimpleOffset,
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                }
                Text(
                    if (dialLocked) "LOCK" else "VFO",
                    color = if (dialLocked) PanelPalette.amber else PanelPalette.silkscreenDim,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.5.sp,
                )
            }

            // Right buttons: LOCK + plus fine tune
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HardwareRoundButton(
                    label = "DIAL",
                    value = if (dialLocked) "LOCK" else "FREE",
                    active = dialLocked,
                    ledColor = PanelPalette.amber,
                    onClick = onToggleDialLock,
                )
                HardwareRoundButton(
                    label = "FINE",
                    value = "+",
                    active = false,
                    ledColor = PanelPalette.amber,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onFineStep(1)
                    },
                )
            }
        }
    }
}

@Composable
private fun HardwareRoundButton(
    label: String,
    value: String,
    active: Boolean,
    ledColor: Color,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = PanelPalette.silkscreenDim, fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Column(
            modifier = Modifier
                .width(62.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Brush.verticalGradient(if (active) listOf(Color(0xFF28303D), Color(0xFF151921)) else listOf(PanelPalette.buttonTop, PanelPalette.buttonBottom)))
                .border(1.dp, if (active) ledColor.copy(alpha = 0.7f) else PanelPalette.bezelBorder, RoundedCornerShape(8.dp))
                .clickable(onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier
                    .width(18.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (active) ledColor else Color(0xFF3A414E)),
            )
            Spacer(Modifier.height(3.dp))
            Text(
                value,
                color = if (active) ledColor else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun RotaryKnobBank(
    rig: RigState,
    onSliderChange: (RigSliderKind, Int) -> Unit,
) {
    val rows = rig.capabilities.sliders.chunked(3)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF1D222A), Color(0xFF13161C))))
            .border(1.dp, PanelPalette.bezelBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "LEVEL / GAIN CONTROLS",
            color = PanelPalette.silkscreenDim,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp,
        )
        rows.forEach { rowSliders ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                rowSliders.forEach { kind ->
                    val valPct = when (kind) {
                        RigSliderKind.RF_POWER -> rig.rfPowerPct
                        RigSliderKind.AF_GAIN -> rig.afGainPct
                        RigSliderKind.RF_GAIN -> rig.rfGainPct
                        RigSliderKind.SQL -> rig.sqlPct
                        RigSliderKind.MIC_GAIN -> rig.micGainPct
                        RigSliderKind.NR_LEVEL -> rig.nrLevelPct
                    }
                    val accent = when (kind) {
                        RigSliderKind.RF_POWER -> PanelPalette.amber
                        RigSliderKind.AF_GAIN -> PanelPalette.green
                        RigSliderKind.RF_GAIN -> PanelPalette.cyan
                        RigSliderKind.SQL -> Color(0xFF60A5FA)
                        RigSliderKind.MIC_GAIN -> PanelPalette.red
                        RigSliderKind.NR_LEVEL -> Color(0xFFC084FC)
                    }
                    val valueText = if (kind == RigSliderKind.RF_POWER) {
                        "${valPct}%·${(valPct * rig.maxPowerWatts) / 100}W"
                    } else {
                        "$valPct%"
                    }
                    RotaryPotKnob(
                        label = kind.label,
                        percent = valPct,
                        valueText = valueText,
                        accentColor = accent,
                        onPercentChanged = { pct -> onSliderChange(kind, pct) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RotaryPotKnob(
    label: String,
    percent: Int,
    valueText: String,
    accentColor: Color,
    sizeDp: Dp = 56.dp,
    onPercentChanged: (Int) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var localPct by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    var lastSent by remember(percent) { mutableIntStateOf(percent) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.width(88.dp),
    ) {
        Text(label, color = PanelPalette.silkscreen, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Box(
            modifier = Modifier
                .size(sizeDp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var startY = down.position.y
                        var basePct = localPct
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                val finalPct = localPct.roundToInt().coerceIn(0, 100)
                                onPercentChanged(finalPct)
                                lastSent = finalPct
                                break
                            }
                            change.consume()
                            val deltaY = startY - change.position.y
                            val next = (basePct + deltaY * 0.65f).coerceIn(0f, 100f)
                            if ((next == 0f || next == 100f) && next != localPct) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            localPct = next
                            val rounded = next.roundToInt()
                            if (abs(rounded - lastSent) >= 2) {
                                lastSent = rounded
                                onPercentChanged(rounded)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f
                val arcR = r - 3.dp.toPx()
                val startAngle = 135f
                val totalSweep = 270f
                val frac = (localPct / 100f).coerceIn(0f, 1f)

                // Track collar
                drawArc(
                    color = Color(0xFF2E3542),
                    startAngle = startAngle,
                    sweepAngle = totalSweep,
                    useCenter = false,
                    topLeft = Offset(c.x - arcR, c.y - arcR),
                    size = Size(arcR * 2, arcR * 2),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                )
                // Active LED collar
                drawArc(
                    color = accentColor,
                    startAngle = startAngle,
                    sweepAngle = totalSweep * frac,
                    useCenter = false,
                    topLeft = Offset(c.x - arcR, c.y - arcR),
                    size = Size(arcR * 2, arcR * 2),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
                )

                // Machined knob body
                val bodyR = r - 9.dp.toPx()
                drawCircle(Color.Black.copy(alpha = 0.5f), radius = bodyR + 1.dp.toPx(), center = Offset(c.x, c.y + 1.5.dp.toPx()))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF475060), Color(0xFF1A1E25)),
                        center = Offset(c.x - 3.dp.toPx(), c.y - 3.dp.toPx()),
                        radius = bodyR * 1.4f,
                    ),
                    radius = bodyR,
                    center = c,
                )
                drawCircle(
                    color = Color(0xFF5D6777).copy(alpha = 0.5f),
                    radius = bodyR,
                    center = c,
                    style = Stroke(width = 0.9.dp.toPx()),
                )

                // Pointer line
                val pointerDeg = startAngle + totalSweep * frac
                val rad = pointerDeg * (PI / 180.0)
                drawLine(
                    color = accentColor,
                    start = Offset(c.x + (cos(rad) * (bodyR * 0.25f)).toFloat(), c.y + (sin(rad) * (bodyR * 0.25f)).toFloat()),
                    end = Offset(c.x + (cos(rad) * (bodyR * 0.88f)).toFloat(), c.y + (sin(rad) * (bodyR * 0.88f)).toFloat()),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        Text(
            valueText,
            color = accentColor,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardwareBandModeFunctions(
    rig: RigState,
    onSelectBand: (com.nrlptt.pttapp.rig.model.RigBandPreset) -> Unit,
    onSelectMode: (String) -> Unit,
    onSelectFilter: (Int) -> Unit,
    onToggleData: () -> Unit,
    onToggle: (RigToggleKind, Int) -> Unit,
    onPower: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF1D222A), Color(0xFF13161C))))
            .border(1.dp, PanelPalette.bezelBorder, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Text("BAND", color = PanelPalette.silkscreenDim, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            rig.bands.forEach { band ->
                val inBand = abs(rig.frequencyHz - band.frequencyHz) < 500_000L
                HardwareKey(
                    label = band.label,
                    active = inBand,
                    ledColor = PanelPalette.amber,
                    onClick = { onSelectBand(band) },
                )
            }
        }

        Text("MODE", color = PanelPalette.silkscreenDim, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rig.modes.forEach { mode ->
                HardwareKey(
                    label = mode,
                    active = rig.mode.equals(mode, ignoreCase = true),
                    ledColor = PanelPalette.cyan,
                    onClick = { onSelectMode(mode) },
                )
            }
            if (rig.capabilities.supportsDataMode) {
                HardwareKey("DATA", rig.dataMode, PanelPalette.amber, onClick = onToggleData)
            }
            if (rig.capabilities.supportsFilterSelect) {
                listOf(1, 2, 3).forEach { fil ->
                    HardwareKey("FIL$fil", rig.filterIndex == fil, PanelPalette.green) { onSelectFilter(fil) }
                }
            }
        }

        val caps = rig.capabilities
        val toggles = caps.toggles.filter { it != RigToggleKind.DATA && it != RigToggleKind.SPLIT }
        if (toggles.isNotEmpty() || caps.supportsPowerControl) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("FUNCTIONS", color = PanelPalette.silkscreenDim, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
                if (caps.supportsPowerControl) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HardwareKey("PWR ON", rig.rigPowerOn == true, PanelPalette.green) { onPower(true) }
                        HardwareKey("PWR OFF", rig.rigPowerOn == false, PanelPalette.red) { onPower(false) }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                toggles.forEach { toggle ->
                    when (toggle) {
                        RigToggleKind.PREAMP -> {
                            val opts = caps.preampOptions
                            val cur = opts.firstOrNull { it.code == rig.preampCode } ?: opts.firstOrNull()
                            val next = nextRigOption(opts, rig.preampCode)
                            HardwareKey(
                                label = cur?.label?.let { if (it == "OFF") "PRE" else it } ?: "PRE",
                                active = rig.preampCode != 0,
                                ledColor = PanelPalette.amber,
                                onClick = { next?.let { onToggle(RigToggleKind.PREAMP, it.code) } },
                            )
                        }
                        RigToggleKind.ATT -> {
                            val opts = caps.attOptions
                            val cur = opts.firstOrNull { it.code == rig.attCode } ?: opts.firstOrNull()
                            val next = nextRigOption(opts, rig.attCode)
                            HardwareKey(
                                label = cur?.label?.let { if (it == "OFF") "ATT" else it } ?: "ATT",
                                active = rig.attCode != 0,
                                ledColor = PanelPalette.amber,
                                onClick = { next?.let { onToggle(RigToggleKind.ATT, it.code) } },
                            )
                        }
                        RigToggleKind.AGC -> {
                            val opts = caps.agcOptions
                            val cur = opts.firstOrNull { it.code == rig.agcCode } ?: opts.firstOrNull()
                            val next = nextRigOption(opts, rig.agcCode)
                            HardwareKey(
                                label = "AGC ${cur?.label ?: ""}",
                                active = true,
                                ledColor = PanelPalette.cyan,
                                onClick = { next?.let { onToggle(RigToggleKind.AGC, it.code) } },
                            )
                        }
                        RigToggleKind.NB -> HardwareKey("NB", rig.nbOn, PanelPalette.green) { onToggle(toggle, if (rig.nbOn) 0 else 1) }
                        RigToggleKind.NR -> HardwareKey("NR", rig.nrOn, PanelPalette.green) { onToggle(toggle, if (rig.nrOn) 0 else 1) }
                        RigToggleKind.ANF -> HardwareKey("ANF", rig.anfOn, PanelPalette.green) { onToggle(toggle, if (rig.anfOn) 0 else 1) }
                        RigToggleKind.COMP -> HardwareKey("COMP", rig.compOn, PanelPalette.amber) { onToggle(toggle, if (rig.compOn) 0 else 1) }
                        RigToggleKind.VOX -> HardwareKey("VOX", rig.voxOn, PanelPalette.red) { onToggle(toggle, if (rig.voxOn) 0 else 1) }
                        RigToggleKind.BK_IN -> HardwareKey("BK-IN", rig.bkInOn, PanelPalette.cyan) { onToggle(toggle, if (rig.bkInOn) 0 else 1) }
                        RigToggleKind.TUNER -> {
                            HardwareKey(if (rig.tunerOn) "ATU ON" else "ATU", rig.tunerOn, PanelPalette.green) {
                                onToggle(RigToggleKind.TUNER, if (rig.tunerOn) 0 else 1)
                            }
                            HardwareKey(if (rig.tuningActive) "TUNING" else "TUNE", rig.tuningActive, PanelPalette.amber) {
                                onToggle(RigToggleKind.TUNER, 2)
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun HardwareKey(
    label: String,
    active: Boolean,
    ledColor: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(
                Brush.verticalGradient(
                    if (active) listOf(Color(0xFF282E3A), Color(0xFF14181F))
                    else listOf(PanelPalette.buttonTop, PanelPalette.buttonBottom),
                ),
            )
            .border(1.dp, if (active) ledColor.copy(alpha = 0.7f) else PanelPalette.bezelBorder, RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .width(16.dp)
                .height(2.5.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (active) ledColor else Color(0xFF39404E)),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            color = if (active) Color.White else PanelPalette.silkscreen,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun RealisticBottomPttDock(
    state: AppUiState,
    rig: RigState,
    config: RigUserConfig,
    pttLocked: Boolean,
    onToggleLock: () -> Unit,
    onPttDown: () -> Unit,
    onPttUp: () -> Unit,
) {
    val tx = if (config.demoMode) rig.isTransmitting else state.isTransmitting
    val pttModeHint = when {
        config.demoMode -> "离线演示模拟发射"
        rig.protocol == RigProtocolFamily.YAESU_JSON_GATEWAY -> "NRL 语音 + 网关软 PTT"
        rig.capabilities.supportsSoftPtt && config.pttPolicy == RigPttPolicy.CIV_AND_NRL -> "NRL + CI-V 1C 00"
        else -> "NRL 硬件 PTT"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFF20252E), Color(0xFF0E1116))))
            .border(1.dp, PanelPalette.bezelBorder)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.width(116.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                LedDot("TX", PanelPalette.red, lit = tx)
                LedDot("RX", PanelPalette.green, lit = !tx && state.activeSpeaker != null)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                if (tx) "TRANSMITTING" else state.activeSpeaker ?: "STANDBY",
                color = if (tx) PanelPalette.red else if (state.activeSpeaker != null) PanelPalette.green else PanelPalette.silkscreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(pttModeHint, color = PanelPalette.silkscreenDim, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .shadow(if (tx) 2.dp else 6.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.verticalGradient(
                        if (tx) listOf(Color(0xFFEF4444), Color(0xFF991B1B))
                        else listOf(Color(0xFF3E4756), Color(0xFF1D222B)),
                    ),
                )
                .border(1.5.dp, if (tx) Color(0xFFFF8A80) else Color(0xFF5A6577), RoundedCornerShape(12.dp))
                .pointerInput(pttLocked) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        onPttDown()
                        waitForUpOrCancellation()
                        onPttUp()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                Text(
                    if (pttLocked && tx) "TX LOCKED · 锁定中" else if (tx) "TRANSMIT · 发射中" else "TRANSMIT · 按住发射",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }

        Column(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.verticalGradient(if (pttLocked) listOf(Color(0xFF471F21), Color(0xFF261012)) else listOf(PanelPalette.buttonTop, PanelPalette.buttonBottom)))
                .border(1.dp, if (pttLocked) PanelPalette.red else PanelPalette.bezelBorder, RoundedCornerShape(10.dp))
                .clickable(onClick = onToggleLock),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                if (pttLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = "锁定发射",
                tint = if (pttLocked) PanelPalette.red else PanelPalette.silkscreen,
                modifier = Modifier.size(18.dp),
            )
            Text("LOCK", color = if (pttLocked) PanelPalette.red else PanelPalette.silkscreenDim, fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
internal fun RigSkinPickerSheet(
    currentSkin: RigUiSkin,
    onSelectSkin: (RigUiSkin) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("选择电台面板皮肤", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("切换即时生效，无需重新连接 CI-V 或网关。", fontSize = 12.sp, color = PanelPalette.silkscreen)

        RigUiSkin.entries.forEach { skin ->
            val selected = skin == currentSkin
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (selected) PanelPalette.amber.copy(alpha = 0.12f) else Color(0xFF1A1E26),
                border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) PanelPalette.amber else PanelPalette.bezelBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectSkin(skin) },
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SkinMiniPreview(skin)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            skin.displayName,
                            color = if (selected) PanelPalette.amber else Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(skin.subtitle, color = PanelPalette.silkscreen, fontSize = 11.sp)
                    }
                    if (selected) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "已选中", tint = PanelPalette.amber)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SkinMiniPreview(skin: RigUiSkin) {
    Box(
        modifier = Modifier
            .width(74.dp)
            .height(54.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (skin == RigUiSkin.REALISTIC_PANEL) Color(0xFF12151B) else Color(0xFF1F2937))
            .border(1.dp, Color(0xFF3E4654), RoundedCornerShape(8.dp))
            .padding(5.dp),
    ) {
        if (skin == RigUiSkin.REALISTIC_PANEL) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFF282B20)),
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawLine(PanelPalette.amber, Offset(size.width * 0.5f, size.height), Offset(size.width * 0.72f, 2f), strokeWidth = 1.6f)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(34.dp).height(10.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF070A0D)))
                    Box(Modifier.size(18.dp).clip(CircleShape).background(Color(0xFF6B7280)).border(1.dp, PanelPalette.amber, CircleShape))
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF374151)))
                Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF111827)))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(3) {
                        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF3B82F6)))
                    }
                }
            }
        }
    }
}

private fun nextRigOption(options: List<RigOption>, currentCode: Int): RigOption? {
    if (options.isEmpty()) return null
    val idx = options.indexOfFirst { it.code == currentCode }
    return options[(idx + 1) % options.size]
}
