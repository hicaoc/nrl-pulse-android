package com.nrlptt.pttapp.ui.components

import com.nrlptt.pttapp.R
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppTab
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.AudioCodec
import com.nrlptt.pttapp.model.CallRecord
import com.nrlptt.pttapp.model.ConnectionStatus
import com.nrlptt.pttapp.model.DmrTalkgroup
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.VoiceStyle
import com.nrlptt.pttapp.model.displayName
import com.nrlptt.pttapp.ui.theme.LocalNrlColors
import com.nrlptt.pttapp.ui.theme.NrlBackground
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
import com.nrlptt.pttapp.ui.theme.NrlSky
import com.nrlptt.pttapp.ui.theme.NrlTeal
import com.nrlptt.pttapp.ui.theme.NrlText
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

@Composable
fun NrlCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = NrlCard),
        border = if (LocalNrlColors.current.isDark) androidx.compose.foundation.BorderStroke(0.5.dp, NrlBorder) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = if (LocalNrlColors.current.isDark) 0.dp else 0.5.dp),
    ) { content() }
}

@Composable
fun NetworkSwitcher(
    selected: NetworkMode,
    onSelected: (NetworkMode) -> Unit,
    modifier: Modifier = Modifier,
    rigModeActive: Boolean = false,
    onSelectRig: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(NrlElevated)
            .padding(3.dp),
    ) {
        NetworkMode.entries.forEach { network ->
            val isSelected = !rigModeActive && network == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) NrlCard else Color.Transparent)
                    .clickable { onSelected(network) }
                    .testTag("network-${network.name}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    network.label,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) NrlText else NrlSecondary,
                )
            }
        }
        if (onSelectRig != null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (rigModeActive) NrlCard else Color.Transparent)
                    .clickable(onClick = onSelectRig)
                    .testTag("network-RIG"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "电台",
                    fontSize = 14.sp,
                    fontWeight = if (rigModeActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (rigModeActive) NrlOrange else NrlSecondary,
                )
            }
        }
    }
}

@Composable
fun SpeakingStatusBar(state: AppUiState, modifier: Modifier = Modifier) {
    val isActive = state.isTransmitting || state.activeSpeaker != null
    val barColor = when {
        state.isTransmitting -> NrlRed
        state.activeSpeaker != null -> if (state.selectedNetwork == NetworkMode.NRL && state.txCodec == com.nrlptt.pttapp.model.AudioCodec.OPUS) NrlPurple else NrlGreen
        else -> NrlSky
    }
    val idleIdentity = when (state.selectedNetwork) {
        NetworkMode.DMR -> {
            val cs = state.dmr.callsign.ifBlank { state.identity }
            if (state.dmr.dmrId > 0) "$cs (${state.dmr.dmrId})" else cs
        }
        else -> state.identity
    }
    val statusText = when {
        state.isTransmitting -> "$idleIdentity 正在发射..."
        state.activeSpeaker != null -> "${state.activeSpeaker} 正在讲话..."
        else -> idleIdentity
    }
    val connLabel = if (state.connectionStatus == ConnectionStatus.CONNECTED) {
        connectionText(state.connectionStatus)
    } else {
        state.statusMessage.ifBlank { connectionText(state.connectionStatus) }
    }
    val connDotColor = when {
        isActive -> Color.White
        state.connectionStatus == ConnectionStatus.CONNECTED -> NrlGreen
        state.connectionStatus == ConnectionStatus.CONNECTING -> NrlOrange
        state.connectionStatus == ConnectionStatus.ERROR -> NrlRed
        else -> NrlSecondary
    }
    val primary = when (state.selectedNetwork) {
        NetworkMode.NRL -> {
            val roomLabel = state.currentGroup?.name ?: state.selectedServer.displayName(stringResource(R.string.s_cbf02cab259fbc00))
            val onlineLabel = state.currentGroup?.let { " · ${stringResource(R.string.s_4c9ba40ec70bcb0a, it.onlineCount)}" }.orEmpty()
            "$roomLabel · ${state.txCodec.label}$onlineLabel"
        }
        NetworkMode.DMR -> state.dmrLiveStatusPrimary
        NetworkMode.FMO -> if (state.activeSpeaker != null) {
            buildList {
                (state.fmoActiveSpeakerUid?.takeIf { it > 0L } ?: state.fmoActiveSpeakerUser?.uid?.takeIf { it > 0L })?.let { add("UID $it") }
                state.fmoActiveSpeakerCodec.takeIf { it.isNotBlank() }?.let(::add)
                state.fmoActiveSpeakerUser?.frequencyMHz?.takeIf { it > 0.0 }?.let { add(String.format(java.util.Locale.US, "%.4f MHz", it)) }
                state.fmoServer.name.takeIf { it.isNotBlank() }?.let(::add)
            }.joinToString(" · ").ifBlank { state.fmoServer.name }
        } else {
            "${state.fmoServer.name} · ${stringResource(R.string.s_b6e42a4882f6f1c2, state.fmoServer.callsign, state.fmoServer.online)}"
        }
    }
    val secondary = when {
        state.isTransmitting -> stringResource(R.string.s_68f9c8fd3a5a1925)
        state.selectedNetwork == NetworkMode.DMR -> state.dmrLiveStatusSecondary
        state.selectedNetwork == NetworkMode.FMO && state.activeSpeaker != null -> {
            val peer = state.fmoActiveSpeakerUser
            buildList {
                peer?.deviceSummary?.takeIf { it.isNotBlank() }?.let(::add)
                peer?.locationSummary?.takeIf { it.isNotBlank() }?.let(::add)
            }.joinToString(" · ")
        }
        else -> ""
    }
    val primaryTextColor = if (isActive) Color.White else NrlText
    val secondaryTextColor = if (isActive) Color.White.copy(alpha = 0.85f) else NrlSecondary
    val spectrumColor = if (isActive) Color.White else barColor
    val shape = RoundedCornerShape(20.dp)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = Color.Transparent,
        shadowElevation = if (isActive) 0.dp else 2.dp,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(
                    if (isActive) {
                        Modifier.background(Brush.linearGradient(listOf(barColor, barColor.copy(alpha = 0.85f))))
                    } else {
                        Modifier.background(NrlCard)
                    }
                )
                .border(
                    width = 1.dp,
                    color = if (isActive) Color.White.copy(alpha = 0.14f) else NrlBorder,
                    shape = shape,
                ),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpeakingSpectrum(state.spectrumStyle, spectrumColor, state.audioLevel, Modifier.width(36.dp).height(28.dp))
                Text(
                    statusText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 21.sp,
                    lineHeight = 24.sp,
                    color = primaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                SpeakingSpectrum(state.spectrumStyle, spectrumColor, state.audioLevel, Modifier.width(36.dp).height(28.dp))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(0.5.dp)
                    .background(if (isActive) Color.White.copy(alpha = 0.22f) else NrlDivider),
            )
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(connDotColor))
                    Text(
                        connLabel,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = connDotColor,
                        maxLines = 1,
                    )
                    Text(
                        "·",
                        fontSize = 10.5.sp,
                        color = secondaryTextColor,
                    )
                    Text(
                        primary,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        color = primaryTextColor.copy(alpha = if (isActive) 0.96f else 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (secondary.isNotBlank()) {
                    Text(
                        secondary,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        color = secondaryTextColor,
                        maxLines = if (state.selectedNetwork == NetworkMode.FMO && state.activeSpeaker != null) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun Spectrum(color: Color) {
    val heights = listOf(6, 10, 15, 20, 15, 10, 7, 12, 7)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        heights.forEach { height ->
            Box(Modifier.width(2.dp).height(height.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
fun MessageInput(value: String, onValueChange: (String) -> Unit, onSend: () -> Unit, modifier: Modifier = Modifier) {
    val sendDescription = stringResource(R.string.s_9f511dcd97ff98ea)
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(23.dp)).background(NrlElevated).padding(horizontal = 18.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value, onValueChange = onValueChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = NrlText),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (value.isEmpty()) Text(stringResource(R.string.s_5e7ed2e27d808605), color = NrlSecondary.copy(alpha = 0.7f))
                    inner()
                },
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.size(46.dp).clip(CircleShape)
                .background(if (value.isBlank()) Color(0xFF8E8E93) else NrlBlue)
                .clickable(enabled = value.isNotBlank(), onClick = onSend)
                .semantics { contentDescription = sendDescription },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Send, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
    }
}

@Composable
fun PttButton(
    isTransmitting: Boolean,
    onDown: () -> Unit,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    effect: com.nrlptt.pttapp.model.PttEffectType = com.nrlptt.pttapp.model.PttEffectType.RIPPLE,
    audioLevel: Float = 0f,
    heightDp: Int = 80,
) {
    val pttLabel = if (isTransmitting) stringResource(R.string.s_cfd5ab87d11c7950) else stringResource(R.string.s_4e6046e3c0e59881)
    var pressed by remember { mutableStateOf(false) }
    val currentTransmitting by androidx.compose.runtime.rememberUpdatedState(isTransmitting)
    val currentOnDown by androidx.compose.runtime.rememberUpdatedState(onDown)
    val currentOnUp by androidx.compose.runtime.rememberUpdatedState(onUp)
    val shape = RoundedCornerShape(18.dp)
    val colors = LocalNrlColors.current
    val brush = if (isTransmitting) Brush.linearGradient(colors.pttTxColors)
    else Brush.linearGradient(colors.pttIdleColors)
    Box(
        modifier = modifier
            .height(heightDp.dp)
            .clip(shape)
            .background(brush)
            .border(if (isTransmitting || pressed) 2.dp else 1.dp, if (isTransmitting) NrlRed.copy(alpha = 0.5f) else NrlBlue.copy(alpha = if (pressed) 0.8f else 0.3f), shape)
            .pointerInput(Unit) {
                val detector = com.nrlptt.pttapp.nrl.PttGestureDetector()
                fun perform(action: com.nrlptt.pttapp.nrl.PttGestureAction?) {
                    when (action) {
                        com.nrlptt.pttapp.nrl.PttGestureAction.START -> currentOnDown()
                        com.nrlptt.pttapp.nrl.PttGestureAction.STOP -> currentOnUp()
                        null -> Unit
                    }
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    detector.down(android.os.SystemClock.uptimeMillis())
                    pressed = true
                    var finished = false
                    try {
                        while (!finished) {
                            val event = withTimeoutOrNull(30) { awaitPointerEvent() }
                            if (event == null) {
                                perform(detector.tick(android.os.SystemClock.uptimeMillis()))
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null) {
                                perform(detector.cancel())
                                finished = true
                                continue
                            }
                            val now = android.os.SystemClock.uptimeMillis()
                            val moved = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            if (change.changedToUp() || !change.pressed) {
                                perform(detector.tick(now))
                                perform(detector.up(currentTransmitting, now))
                                finished = true
                            } else perform(detector.tick(now, moved))
                        }
                    } finally {
                        perform(detector.cancel())
                        pressed = false
                    }
                }
            }
            .semantics {
                contentDescription = pttLabel
                onClick {
                    if (isTransmitting) onUp() else onDown()
                    true
                }
            }
            .testTag("ptt-button"),
        contentAlignment = Alignment.Center,
    ) {
        if (isTransmitting) {
            PttEffect(
                type = effect,
                amplitude = audioLevel.coerceAtLeast(0.25f),
                color = NrlRed.copy(alpha = 0.35f),
                active = true,
                modifier = Modifier.fillMaxWidth().height(heightDp.dp),
            )
        }
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Mic, null, tint = if (isTransmitting) NrlRed else NrlSky, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                pttLabel,
                color = if (isTransmitting) NrlRed else NrlSky,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PttDock(
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    modifier: Modifier = Modifier,
    onFmoQsoClick: () -> Unit = {},
    onFmoServerPickerClick: () -> Unit = {},
    buttonHeightDp: Int = 80,
) {
    var showAudio by remember { mutableStateOf(false) }
    var showTones by remember { mutableStateOf(false) }

    @Composable
    fun RightModeButtons() {
        when (state.selectedNetwork) {
            NetworkMode.NRL -> {
                DockIcon(
                    icon = if (state.voiceStyle == VoiceStyle.RADIO) Icons.Rounded.ChatBubble else Icons.Rounded.Radio,
                    label = if (state.voiceStyle == VoiceStyle.RADIO) stringResource(R.string.s_e574a5a971f13df4) else stringResource(R.string.s_98ef1ba9e954753a),
                    color = NrlPurple,
                ) { dispatch(AppAction.ToggleVoiceStyle) }
                val isOpus = state.txCodec == AudioCodec.OPUS
                val codecColor = if (isOpus) NrlPurple else NrlGreen
                val codecEnabled = !state.isTransmitting &&
                    state.currentGroup?.isConference != true &&
                    state.currentGroup?.isSfu != true
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(codecColor.copy(alpha = if (codecEnabled) 0.14f else 0.07f))
                        .clickable(enabled = codecEnabled) {
                            dispatch(AppAction.SetCodec(if (isOpus) AudioCodec.G711 else AudioCodec.OPUS))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (isOpus) "OPUS" else "G711",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (codecEnabled) codecColor else codecColor.copy(alpha = 0.5f),
                        maxLines = 1,
                    )
                }
            }
            NetworkMode.DMR -> {
                val slotColor = if (state.dmr.slot == 1) NrlBlue else NrlTeal
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(slotColor.copy(alpha = 0.14f))
                        .clickable(enabled = !state.isTransmitting) {
                            dispatch(AppAction.SetDmrSlot(if (state.dmr.slot == 1) 2 else 1))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.SwapHoriz, "TS${state.dmr.slot}", tint = slotColor, modifier = Modifier.size(14.dp))
                        Text("TS${state.dmr.slot}", fontSize = 8.5.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = slotColor)
                    }
                }
                val dualColor = if (state.dmr.dualSlotMonitor) NrlTeal else NrlSecondary
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(dualColor.copy(alpha = 0.14f))
                        .clickable { dispatch(AppAction.ToggleDmrDualSlot) },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Hearing, null, tint = dualColor, modifier = Modifier.size(14.dp))
                        Text(if (state.dmr.dualSlotMonitor) "双守" else "单守", fontSize = 8.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, color = dualColor)
                    }
                }
            }
            NetworkMode.FMO -> {
                val hasPendingQso = state.fmoPendingQso != null
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (hasPendingQso) NrlGreen else NrlOrange.copy(alpha = 0.14f))
                        .clickable(onClick = onFmoQsoClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.CheckCircle, "QSO", tint = if (hasPendingQso) Color.White else NrlOrange, modifier = Modifier.size(14.dp))
                        Text("QSO", fontSize = 8.5.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = if (hasPendingQso) Color.White else NrlOrange)
                    }
                }
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(NrlTeal.copy(alpha = 0.14f))
                        .clickable(onClick = onFmoServerPickerClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Router, "节点", tint = NrlTeal, modifier = Modifier.size(14.dp))
                        Text("节点", fontSize = 8.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, color = NrlTeal)
                    }
                }
            }
        }
    }

    if (!state.softwarePttEnabled) {
        // Compact single-row 4-button bar when software PTT is disabled, maximizing space for call history above.
        Row(
            modifier
                .fillMaxWidth()
                .background(NrlCard)
                .padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Row(
                Modifier.weight(1f).testTag("ptt-left-controls"),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DockIcon(Icons.Rounded.VolumeUp, stringResource(R.string.s_2e07333c8c740978), NrlBlue) { showAudio = true }
                DockIcon(Icons.Rounded.GraphicEq, stringResource(R.string.s_198fa11ff56997b2), NrlSky) { showTones = true }
            }
            Row(
                Modifier.weight(1f).testTag("ptt-right-controls"),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RightModeButtons()
            }
        }
    } else {
        // Centered PTT dock with no status row underneath.
        Box(
            modifier
                .fillMaxWidth()
                .background(NrlCard)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!state.pttExpanded) {
                    Column(
                        Modifier.testTag("ptt-left-controls"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DockIcon(Icons.Rounded.VolumeUp, stringResource(R.string.s_2e07333c8c740978), NrlBlue) { showAudio = true }
                        DockIcon(Icons.Rounded.GraphicEq, stringResource(R.string.s_198fa11ff56997b2), NrlSky) { showTones = true }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    PttButton(
                        state.isTransmitting,
                        { dispatch(AppAction.PttDown) },
                        { dispatch(AppAction.PttUp) },
                        Modifier.fillMaxWidth(),
                        expanded = state.pttExpanded,
                        effect = state.pttEffect,
                        audioLevel = state.audioLevel,
                        heightDp = buttonHeightDp,
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable { dispatch(AppAction.TogglePttExpanded) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (state.pttExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            stringResource(if (state.pttExpanded) R.string.collapse_ptt else R.string.expand_ptt),
                            tint = (if (state.isTransmitting) NrlRed else NrlSecondary).copy(alpha = 0.65f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                if (!state.pttExpanded) {
                    Spacer(Modifier.width(8.dp))
                    Column(
                        Modifier.testTag("ptt-right-controls"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RightModeButtons()
                    }
                }
            }
        }
    }
    if (showAudio) {
        val app = LocalContext.current.applicationContext as? com.nrlptt.pttapp.NrlApplication
        if (app != null) {
            ModalBottomSheet(onDismissRequest = { showAudio = false }) {
                com.nrlptt.pttapp.settings.AudioSettingsScreen(
                    app.audioEngine.mixer, app.audioRoutes, app.systemVolume, app.audioSettings,
                    microphoneVolume = state.microphoneVolume,
                    onMicrophoneVolumeChange = { dispatch(AppAction.SetMicrophoneVolume(it)) },
                    onBack = { showAudio = false },
                )
            }
        }
    }
    if (showTones) QuickTailToneMenu(state, dispatch) { showTones = false }
}

@Composable
private fun QuickTailToneMenu(state: AppUiState, dispatch: (AppAction) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.s_198fa11ff56997b2)) }, text = {
        LazyColumn(Modifier.heightIn(max = 380.dp)) {
            items(state.tailTones.distinctBy { it.id }, key = { it.id }) { clip ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(clip.name, fontWeight = FontWeight.SemiBold)
                        Text(formatDuration(clip.durationSeconds), color = NrlSecondary, fontSize = 10.sp)
                    }
                    IconButton(onClick = { dispatch(AppAction.PlayTailTone(clip)) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.s_065ffde11fca43b6)) }
                    TextButton(onClick = { dispatch(AppAction.SendTailTone(clip)); onDismiss() }, enabled = state.connectionStatus == ConnectionStatus.CONNECTED, modifier = Modifier.testTag("send-tone-${clip.id}")) {
                        Text(stringResource(R.string.send_tone))
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_3fd47edce45b3603)) } })
}

@Composable
private fun connectionText(status: ConnectionStatus) = when (status) {
    ConnectionStatus.DISCONNECTED -> stringResource(R.string.s_3d52574ce1500561)
    ConnectionStatus.CONNECTING -> stringResource(R.string.s_a898478be1813b95)
    ConnectionStatus.CONNECTED -> stringResource(R.string.s_5be0323e8adcaeae)
    ConnectionStatus.ERROR -> stringResource(R.string.s_0ef048ba6dff629b)
}

@Composable
private fun DockIcon(icon: ImageVector, label: String, color: Color, enabled: Boolean = true, onClick: () -> Unit = {}) {
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = if (enabled) 0.1f else 0.04f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = color.copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(20.dp))
    }
}

@Composable
fun StatusChip(text: String, active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(if (active) NrlGreen else Color(0xFFAEAEB2)))
        Spacer(Modifier.width(4.dp))
        Text(text, fontSize = 9.sp, color = NrlSecondary, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SwipeToDeleteItem(
    itemKey: Any,
    enabled: Boolean = true,
    onDelete: () -> Unit,
    shape: RoundedCornerShape = RoundedCornerShape(14.dp),
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier) { content() }
        return
    }
    key(itemKey) {
        val density = LocalDensity.current
        val revealWidth = 76.dp
        val revealWidthPx = with(density) { revealWidth.toPx() }
        val offsetX = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()

        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .clip(shape),
        ) {
            if (offsetX.value < -1f) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(NrlRed),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Row(
                        Modifier
                            .width(revealWidth)
                            .fillMaxHeight()
                            .clickable {
                                scope.launch {
                                    offsetX.snapTo(0f)
                                    onDelete()
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.s_2f9daa828907b93f),
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            stringResource(R.string.s_2f9daa828907b93f),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                    .pointerInput(revealWidthPx) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                val target = if (offsetX.value <= -revealWidthPx * 0.4f) -revealWidthPx else 0f
                                scope.launch {
                                    offsetX.animateTo(
                                        targetValue = target,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMedium,
                                        ),
                                    )
                                }
                            },
                            onDragCancel = {
                                val target = if (offsetX.value <= -revealWidthPx * 0.4f) -revealWidthPx else 0f
                                scope.launch { offsetX.animateTo(target) }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                val next = (offsetX.value + dragAmount).coerceIn(-revealWidthPx, 0f)
                                if (next != offsetX.value) {
                                    change.consume()
                                    scope.launch { offsetX.snapTo(next) }
                                }
                            },
                        )
                    },
            ) {
                content()
            }
        }
    }
}

@Composable
fun MiniHistoryCard(
    records: List<CallRecord>,
    onPlay: (CallRecord) -> Unit,
    modifier: Modifier = Modifier,
    playingRecordId: String? = null,
    dmrTalkgroups: List<DmrTalkgroup> = emptyList(),
    onDelete: ((CallRecord) -> Unit)? = null,
    fillAvailableHeight: Boolean = false,
) {
    val ordered = remember(records) { records.sortedByDescending { it.startedAt }.take(30) }
    NrlCard(modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (fillAvailableHeight) Modifier.fillMaxHeight() else Modifier)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.History, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text(stringResource(R.string.s_47f680b0e527927c), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.weight(1f))
                Text("${records.size}", color = NrlSecondary, fontSize = 12.sp)
            }
            if (ordered.isEmpty()) {
                EmptyHistory(if (fillAvailableHeight) Modifier.weight(1f).heightIn(min = 100.dp) else Modifier.height(140.dp))
            } else if (fillAvailableHeight) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(ordered, key = { it.id }) { record ->
                        MiniHistoryRecordItem(
                            record = record,
                            onPlay = onPlay,
                            isPlaying = playingRecordId == record.id,
                            dmrTalkgroups = dmrTalkgroups,
                            onDelete = onDelete,
                        )
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth()) {
                    ordered.forEach { record ->
                        MiniHistoryRecordItem(
                            record = record,
                            onPlay = onPlay,
                            isPlaying = playingRecordId == record.id,
                            dmrTalkgroups = dmrTalkgroups,
                            onDelete = onDelete,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniHistoryRecordItem(
    record: CallRecord,
    onPlay: (CallRecord) -> Unit,
    isPlaying: Boolean,
    dmrTalkgroups: List<DmrTalkgroup>,
    onDelete: ((CallRecord) -> Unit)?,
) {
    if (onDelete != null) {
        SwipeToDeleteItem(
            itemKey = record.id,
            onDelete = { onDelete(record) },
            shape = RoundedCornerShape(10.dp),
        ) {
            Box(Modifier.fillMaxWidth().background(NrlCard)) {
                HistoryRow(
                    record = record,
                    onPlay = onPlay,
                    isPlaying = isPlaying,
                    dmrTalkgroups = dmrTalkgroups,
                )
            }
        }
    } else {
        HistoryRow(
            record = record,
            onPlay = onPlay,
            isPlaying = isPlaying,
            dmrTalkgroups = dmrTalkgroups,
        )
    }
}

internal data class HistoryRecordPresentation(
    val title: String,
    val slotBadge: String?,
    val talkgroupBadge: String?,
    val secondaryDevice: String?,
)

internal fun formatHistoryRecord(
    record: CallRecord,
    dmrTalkgroups: List<DmrTalkgroup> = emptyList(),
): HistoryRecordPresentation {
    if (record.network == NetworkMode.DMR) {
        val slotBadge = record.ssid.takeIf { it in 1..2 }?.let { "TS$it" }
        val talkgroupBadge = record.groupId.takeIf { it > 0 }?.let { tgId ->
            val matchedName = dmrTalkgroups.firstOrNull { it.id == tgId }?.name?.trim().orEmpty()
            if (matchedName.isNotEmpty()) "TG$tgId $matchedName" else "TG$tgId"
        }
        val secondaryDevice = record.deviceName.trim()
            .takeIf { it.isNotEmpty() && !it.equals(record.callsign.trim(), ignoreCase = true) }
        return HistoryRecordPresentation(
            title = record.callsign.ifBlank { record.dmrId.takeIf { it.isNotBlank() }?.let { "DMR $it" } ?: "DMR" },
            slotBadge = slotBadge,
            talkgroupBadge = talkgroupBadge,
            secondaryDevice = secondaryDevice,
        )
    }
    return HistoryRecordPresentation(
        title = "${record.callsign}-${record.ssid}",
        slotBadge = null,
        talkgroupBadge = null,
        secondaryDevice = record.deviceName.takeIf { it.isNotBlank() },
    )
}

@Composable
fun HistoryRow(
    record: CallRecord,
    onPlay: (CallRecord) -> Unit,
    onTranscribe: ((CallRecord) -> Unit)? = null,
    isPlaying: Boolean = false,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    dmrTalkgroups: List<DmrTalkgroup> = emptyList(),
) {
    val display = formatHistoryRecord(record, dmrTalkgroups)
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        if (selectionMode) Checkbox(checked = isSelected, onCheckedChange = { onToggleSelect?.invoke() })
        Box(Modifier.size(23.dp).clip(CircleShape).background(if (record.isSelf) NrlOrange else NrlGreen), contentAlignment = Alignment.Center) {
            Icon(
                if (record.isSelf) Icons.Rounded.Mic else if (record.hasAudio) Icons.Rounded.PlayArrow else Icons.Rounded.GraphicEq,
                null,
                tint = Color.White,
                modifier = Modifier.size(13.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(display.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                display.slotBadge?.let { slot ->
                    Text(
                        slot,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = NrlTeal,
                        modifier = Modifier
                            .background(NrlTeal.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                display.talkgroupBadge?.let { tg ->
                    Text(
                        tg,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        color = NrlBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .background(NrlBlue.copy(alpha = 0.12f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                if (record.network == NetworkMode.FMO) {
                    record.dmrId.takeIf { it.isNotBlank() && it != "0" }?.let { uid ->
                        Text(
                            uid,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = NrlSecondary,
                            maxLines = 1,
                        )
                    }
                    if (record.codec.isNotBlank()) {
                        Text(
                            record.codec,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                            color = NrlTeal,
                            maxLines = 1,
                            modifier = Modifier
                                .background(NrlTeal.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                    Text(
                        formatDuration(record.durationSeconds),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = NrlSecondary,
                        maxLines = 1,
                    )
                } else if (record.network != NetworkMode.DMR) {
                    display.secondaryDevice?.let { device ->
                        Text(
                            device,
                            fontSize = 9.sp,
                            color = NrlSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .background(NrlElevated, RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            if (record.network == NetworkMode.FMO) {
                val fmoLine2 = listOfNotNull(
                    formatDate(record.startedAt),
                    display.secondaryDevice,
                    record.qth.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                Text(fmoLine2, fontSize = 10.sp, color = NrlSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text("${record.codec} · ${formatDuration(record.durationSeconds)} · ${formatDate(record.startedAt)}", fontSize = 10.sp, color = NrlSecondary, fontFamily = FontFamily.Monospace)
                val detailLine = if (record.network == NetworkMode.DMR) {
                    listOfNotNull(display.secondaryDevice, record.qth.takeIf { it.isNotBlank() }).joinToString(" · ")
                } else {
                    record.qth
                }
                if (detailLine.isNotBlank()) Text(detailLine, fontSize = 10.sp, color = NrlSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            record.transcript?.takeIf(String::isNotBlank)?.let { Text(it, fontSize = 12.sp, color = NrlSecondary) }
        }
        if (onTranscribe != null && record.hasAudio) TextButton(onClick = { onTranscribe(record) }) { Text(stringResource(R.string.s_ef70d93c3ee7fa69)) }
        if (record.hasAudio) {
            IconButton(onClick = { onPlay(record) }, modifier = Modifier.size(38.dp)) {
                Icon(if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, stringResource(if (isPlaying) R.string.s_4d1e465e4d8011d1 else R.string.s_065ffde11fca43b6), tint = NrlBlue, modifier = Modifier.size(25.dp).background(NrlBlue.copy(alpha = 0.1f), CircleShape))
            }
        }
    }
}

@Composable
fun EmptyHistory(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Rounded.GraphicEq, null, tint = NrlSecondary.copy(alpha = 0.6f), modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.s_12535c3a40243296), color = NrlSecondary, fontSize = 13.sp)
    }
}

@Composable
fun formatDuration(seconds: Double): String = String.format(Locale.US, stringResource(R.string.s_dc55073c74046a4d), seconds)
fun formatDate(timestamp: Long): String = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timestamp))

@Composable
fun NrlBottomNavigation(
    selected: AppTab,
    compact: Boolean = false,
    hasUpdateBadge: Boolean = false,
    onSelected: (AppTab) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = if (compact) 10.dp else 18.dp, vertical = 7.dp),
        shape = RoundedCornerShape(30.dp), color = NrlCard, shadowElevation = 2.dp,
    ) {
        Row(Modifier.height(if (compact) 56.dp else 62.dp).padding(horizontal = if (compact) 4.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppTab.entries.forEach { tab ->
                val tabLabel = if (tab == AppTab.LOCATION) "APRS" else stringResource(tab.labelRes)
                val icon = when (tab) {
                    AppTab.VOICE -> Icons.Rounded.Headphones
                    AppTab.CONNECTIONS -> Icons.Rounded.Language
                    AppTab.LOCATION -> Icons.Rounded.LocationOn
                    AppTab.SETTINGS -> Icons.Rounded.Settings
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(26.dp))
                        .background(if (tab == selected) NrlBlue.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { onSelected(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box {
                        Icon(icon, tabLabel, tint = if (tab == selected) NrlBlue else NrlSecondary, modifier = Modifier.size(if (compact) 21.dp else 23.dp))
                        if (tab == AppTab.SETTINGS && hasUpdateBadge) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .align(Alignment.TopEnd)
                                    .clip(CircleShape)
                                    .background(NrlRed),
                            )
                        }
                    }
                    Text(tabLabel, fontSize = if (compact) 9.sp else 10.sp, maxLines = 1, color = if (tab == selected) NrlBlue else NrlSecondary)
                }
            }
        }
    }
}

@Composable
fun NrlNavigationRail(
    selected: AppTab,
    modifier: Modifier = Modifier,
    hasUpdateBadge: Boolean = false,
    onSelected: (AppTab) -> Unit,
) {
    Box(
        modifier
            .width(76.dp)
            .fillMaxHeight()
            .background(NrlBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxHeight().fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = NrlCard,
            shadowElevation = 2.dp,
        ) {
            Column(
                Modifier.fillMaxHeight().padding(vertical = 12.dp, horizontal = 5.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AppTab.entries.forEach { tab ->
                    val tabLabel = if (tab == AppTab.LOCATION) "APRS" else stringResource(tab.labelRes)
                    val icon = when (tab) {
                        AppTab.VOICE -> Icons.Rounded.Headphones
                        AppTab.CONNECTIONS -> Icons.Rounded.Language
                        AppTab.LOCATION -> Icons.Rounded.LocationOn
                        AppTab.SETTINGS -> Icons.Rounded.Settings
                    }
                    val active = tab == selected
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .height(62.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (active) NrlBlue.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { onSelected(tab) }
                            .padding(horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box {
                            Icon(icon, tabLabel, tint = if (active) NrlBlue else NrlSecondary, modifier = Modifier.size(23.dp))
                            if (tab == AppTab.SETTINGS && hasUpdateBadge) {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(NrlRed),
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            tabLabel,
                            fontSize = 10.sp,
                            maxLines = 1,
                            color = if (active) NrlBlue else NrlSecondary,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ToolbarLabel(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showArrow: Boolean = true,
    alignEnd: Boolean = false,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(NrlCard)
            .border(0.5.dp, NrlBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = NrlSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
            Text(title, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 8.sp, lineHeight = 11.sp, color = NrlSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showArrow) {
            Spacer(Modifier.width(2.dp))
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = NrlSecondary, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
fun SectionHeader(title: String, icon: ImageVector? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(7.dp)) }
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
        trailing()
    }
}
