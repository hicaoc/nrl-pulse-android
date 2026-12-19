@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nrlptt.pttapp.ui.screens

import com.nrlptt.pttapp.R
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.CallHistory
import com.nrlptt.pttapp.model.CallRecord
import com.nrlptt.pttapp.model.ChatMessage
import com.nrlptt.pttapp.model.FmoServer
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.VoiceStyle
import com.nrlptt.pttapp.model.displayName
import com.nrlptt.pttapp.ui.AdaptiveLayoutPolicy
import com.nrlptt.pttapp.ui.FoldPosture
import com.nrlptt.pttapp.ui.components.DmrTalkgroupPickerSheet
import com.nrlptt.pttapp.ui.components.EmptyHistory
import com.nrlptt.pttapp.ui.components.HistoryRow
import com.nrlptt.pttapp.ui.components.MessageInput
import com.nrlptt.pttapp.ui.components.MiniHistoryCard
import com.nrlptt.pttapp.ui.components.NrlCard
import com.nrlptt.pttapp.ui.components.PttDock
import com.nrlptt.pttapp.ui.components.PttEffect
import com.nrlptt.pttapp.ui.components.SectionHeader
import com.nrlptt.pttapp.ui.components.StatusChip
import com.nrlptt.pttapp.ui.components.SwipeToDeleteItem
import com.nrlptt.pttapp.ui.components.formatDate
import com.nrlptt.pttapp.ui.components.formatDuration
import com.nrlptt.pttapp.ui.theme.NrlBackground
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlBorder
import com.nrlptt.pttapp.ui.theme.NrlCard
import com.nrlptt.pttapp.ui.theme.NrlElevated
import com.nrlptt.pttapp.ui.theme.NrlGreen
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlPurple
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlSky
import com.nrlptt.pttapp.ui.theme.NrlTeal
import com.nrlptt.pttapp.ui.theme.NrlText

@Composable
fun VoiceScreen(
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    foldingBounds: android.graphics.Rect? = null,
    layoutPolicy: AdaptiveLayoutPolicy? = null,
) {
    val density = LocalDensity.current.density
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val policy = layoutPolicy ?: AdaptiveLayoutPolicy.forPosture(
            widthDp = maxWidth.value.toInt(),
            heightDp = maxHeight.value.toInt(),
            posture = FoldPosture.fromBounds(foldingBounds),
            density = density,
        )
        when (state.selectedNetwork) {
            NetworkMode.NRL -> if (state.currentGroup?.isConference == true || state.currentGroup?.isSfu == true) {
                ConferenceScreen(state, dispatch)
            } else {
                NrlVoiceScreen(state, dispatch, policy)
            }
            NetworkMode.DMR -> DmrVoiceScreen(state, dispatch, policy)
            NetworkMode.FMO -> FmoVoiceScreen(state, dispatch, policy)
        }
    }
}

@Composable
private fun FoldableVoiceLayout(
    state: AppUiState,
    policy: AdaptiveLayoutPolicy,
    primaryContent: @Composable (Modifier) -> Unit,
    compactFooter: @Composable () -> Unit = {},
    consoleSummary: @Composable () -> Unit = {},
    pttDock: @Composable (buttonHeightDp: Int) -> Unit,
) {
    when {
        policy.twoPane -> {
            Row(Modifier.fillMaxSize()) {
                val leftModifier = if (policy.hasVerticalSplitBounds) {
                    Modifier.width(policy.firstPaneWidthDp.dp).fillMaxHeight()
                } else {
                    Modifier.weight(1.04f).fillMaxHeight()
                }
                val rightModifier = if (policy.hasVerticalSplitBounds) {
                    Modifier.width(policy.secondPaneWidthDp.dp).fillMaxHeight()
                } else {
                    Modifier.weight(0.96f).widthIn(min = 290.dp, max = 440.dp).fillMaxHeight()
                }
                Column(leftModifier) {
                    primaryContent(Modifier.weight(1f))
                    compactFooter()
                }
                Spacer(Modifier.width(policy.hingeGapDp.dp))
                Column(
                    rightModifier.padding(end = 12.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!policy.compactHeight) {
                        NrlCard(Modifier.weight(1f).fillMaxWidth()) {
                            Column(
                                Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                RadioStatusRing(state, Modifier.size(172.dp))
                                Spacer(Modifier.height(12.dp))
                                consoleSummary()
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Box(Modifier.clip(RoundedCornerShape(20.dp))) {
                        pttDock(if (policy.compactHeight) 80 else 96)
                    }
                }
            }
        }
        policy.tabletop -> {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(policy.topPaneHeightDp.dp)) {
                    primaryContent(Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(policy.hingeGapDp.dp))
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    compactFooter()
                    pttDock(92)
                }
            }
        }
        else -> {
            Column(Modifier.fillMaxSize()) {
                primaryContent(Modifier.weight(1f))
                compactFooter()
                pttDock(80)
            }
        }
    }
}

@Composable
private fun NrlVoiceScreen(state: AppUiState, dispatch: (AppAction) -> Unit, policy: AdaptiveLayoutPolicy) {
    var selectedIds by remember(state.selectedServer.id, state.currentGroup?.id) { mutableStateOf(setOf<String>()) }
    var reporting by remember(state.selectedServer.id) { mutableStateOf<CallRecord?>(null) }
    val toggleSelection: (String) -> Unit = { id ->
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }
    Column(Modifier.fillMaxSize()) {
        if (selectedIds.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().background(NrlCard).padding(horizontal = 14.dp).testTag("selection-bar"), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.s_6fdb0c993d9cb1b0, selectedIds.size), modifier = Modifier.weight(1f))
                TextButton(onClick = { dispatch(AppAction.DeleteRecords(selectedIds)); selectedIds = emptySet() }, modifier = Modifier.testTag("selection-delete")) { Text(stringResource(R.string.s_2f9daa828907b93f)) }
                TextButton(onClick = { selectedIds = emptySet() }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) }
            }
        }
        FoldableVoiceLayout(
            state = state,
            policy = policy,
            primaryContent = { contentModifier ->
                if (state.voiceStyle == VoiceStyle.CLASSIC) {
                    ClassicVoiceList(state, dispatch, selectedIds, toggleSelection, { reporting = it }, contentModifier)
                } else {
                    RadioHistory(state, dispatch, contentModifier.padding(horizontal = 12.dp).testTag("nrl-history"), selectedIds, toggleSelection, { reporting = it })
                }
            },
            compactFooter = {
                OnlineMemberPanel(state)
                MessageInput(state.draftMessage, { dispatch(AppAction.DraftChanged(it)) }, { dispatch(AppAction.SendText) })
            },
            consoleSummary = {
                val roomTitle = state.currentGroup?.name ?: state.selectedServer.displayName(stringResource(R.string.s_cbf02cab259fbc00))
                Text(roomTitle, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = NrlText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${state.txCodec.label} · ${stringResource(R.string.s_77700035939e111b, state.currentGroup?.onlineCount ?: state.devices.count { it.isOnline })}",
                    fontSize = 11.sp,
                    color = NrlSecondary,
                    maxLines = 1,
                )
            },
            pttDock = { btnHeight ->
                PttDock(state, dispatch, buttonHeightDp = btnHeight)
            },
        )
    }
    reporting?.let { record ->
        ReportRecordDialog(record, onDismiss = { reporting = null }) { reason, details ->
            dispatch(AppAction.ReportRecord(record, reason, details))
            reporting = null
        }
    }
}

@Composable
private fun ReportRecordDialog(record: CallRecord, onDismiss: () -> Unit, onSubmit: (String, String) -> Unit) {
    val reasons = listOf(
        stringResource(R.string.s_764ec976414e1e82), stringResource(R.string.s_5e7e09ddb2a83a60),
        stringResource(R.string.s_fc7af55822a6aaae), stringResource(R.string.s_1b60ce4bf9e0563c),
        stringResource(R.string.s_d2909f1647e7c891),
    )
    var reason by remember(record.id) { mutableStateOf("") }
    var details by remember(record.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.s_3ce63f8907532843)) },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                Text("${record.callsign}-${record.ssid}", fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.s_bb11e99ca79fdaa2), color = NrlSecondary, modifier = Modifier.padding(vertical = 8.dp))
                reasons.forEach { item ->
                    Row(Modifier.fillMaxWidth().clickable { reason = item }.testTag("report-reason-${reasons.indexOf(item)}"), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(selected = reason == item, onClick = { reason = item })
                        Text(item)
                    }
                }
                OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text(stringResource(R.string.s_0152806e68441f4a)) }, modifier = Modifier.fillMaxWidth().testTag("report-details"))
            }
        },
        confirmButton = { Button(onClick = { onSubmit(reason, details) }, enabled = reason.isNotBlank(), modifier = Modifier.testTag("report-submit")) { Text(stringResource(R.string.s_08a85f4ab4bab9ca)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}

@Composable
private fun OnlineMemberPanel(state: AppUiState) {
    val online = state.devices.filter { it.isOnline }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.s_9ee45fa930821693), color = NrlSecondary, fontSize = 10.sp)
        Spacer(Modifier.width(8.dp))
        if (online.isEmpty()) Text(stringResource(R.string.s_eeb7bcceaae14084), color = NrlSecondary, fontSize = 10.sp)
        online.forEach { device ->
            StatusChip("${device.callsign}-${device.ssid}", true)
            Spacer(Modifier.width(10.dp))
        }
    }
}

@Composable
private fun RadioStatusRing(state: AppUiState, modifier: Modifier = Modifier) {
    val color = when {
        state.isTransmitting -> NrlRed
        state.activeSpeaker != null -> NrlGreen
        else -> NrlSky
    }
    val ringFill = NrlCard
    val sweep by animateFloatAsState(if (state.isTransmitting || state.activeSpeaker != null) 300f else 235f, label = "ring")
    Box(modifier, contentAlignment = Alignment.Center) {
        PttEffect(state.pttEffect, if (state.isTransmitting || state.activeSpeaker != null) state.audioLevel else 0.15f,
            color, active = true, modifier = Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 2.dp.toPx()
            drawCircle(color.copy(alpha = 0.45f), radius = size.minDimension / 2 - stroke, style = Stroke(stroke))
            drawArc(color.copy(alpha = 0.16f), -90f, sweep, false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
            if (state.isTransmitting && state.activeSpeaker != null) drawArc(NrlPurple, -90f, 360f, false, style = Stroke(3.dp.toPx()))
            drawCircle(ringFill, radius = size.minDimension * 0.38f)
            drawCircle(color.copy(alpha = 0.08f), radius = size.minDimension * 0.46f)
        }
        Column(Modifier.padding(horizontal = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (state.isTransmitting) Icons.Rounded.Mic else Icons.Rounded.Headphones, null, tint = color, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                when { state.isTransmitting -> stringResource(R.string.s_cfd5ab87d11c7950); state.activeSpeaker != null -> stringResource(R.string.s_5f8b6cd3635a8855); else -> stringResource(R.string.s_d23fb7f3436b6812) },
                color = NrlSecondary,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RadioHistory(
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    modifier: Modifier = Modifier,
    selectedIds: Set<String>,
    onToggleSelect: (String) -> Unit,
    onReport: (CallRecord) -> Unit,
) {
    val historyItems = CallHistory.combine(state.currentRecords, state.currentMessages)
    if (historyItems.isEmpty()) {
        Column(modifier.fillMaxWidth()) {
            if (state.liveTranscript.isNotBlank()) NrlCard { Text(state.liveTranscript, modifier = Modifier.padding(12.dp)) }
            NrlCard { EmptyHistory(Modifier.fillMaxHeight().heightIn(min = 100.dp)) }
        }
    } else {
        val ordered = historyItems.sortedByDescending { it.timestamp }
        val listState = rememberLazyListState()
        LaunchedEffect(ordered.size) { listState.animateScrollToItem(0) }
        LazyColumn(modifier.fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(7.dp), reverseLayout = true) {
            if (state.liveTranscript.isNotBlank()) item(key = "live-caption") {
                NrlCard { Text(state.liveTranscript, modifier = Modifier.padding(12.dp)) }
            }
            items(ordered, key = { it.id }) { item ->
                item.voice?.let { record ->
                    var showMenu by remember(record.id) { mutableStateOf(false) }
                    val cardModifier = if (record.id in selectedIds) Modifier.border(2.dp, NrlBlue, RoundedCornerShape(14.dp)) else Modifier
                    SwipeToDeleteItem(
                        itemKey = record.id,
                        enabled = selectedIds.isEmpty(),
                        onDelete = { dispatch(AppAction.DeleteRecord(record.id)) },
                    ) {
                        NrlCard(cardModifier.combinedClickable(
                            onClick = { if (selectedIds.isNotEmpty()) onToggleSelect(record.id) },
                            onLongClick = {
                                if (selectedIds.isNotEmpty()) onToggleSelect(record.id)
                                else showMenu = true
                            },
                        )) {
                            HistoryRow(
                                record,
                                { dispatch(if (state.playingRecordId == record.id) AppAction.StopRecordPlayback else AppAction.PlayRecord(record)) },
                                onTranscribe = null,
                                isPlaying = state.playingRecordId == record.id,
                                selectionMode = selectedIds.isNotEmpty(), isSelected = record.id in selectedIds,
                                onToggleSelect = {
                                    if (selectedIds.isNotEmpty()) onToggleSelect(record.id)
                                    else showMenu = true
                                },
                            )
                        }
                    }
                    if (showMenu) {
                        RecordContextMenuDialog(
                            record = record,
                            state = state,
                            dispatch = dispatch,
                            onMultiSelect = { onToggleSelect(record.id); showMenu = false },
                            onReport = { onReport(record); showMenu = false },
                            onDismiss = { showMenu = false },
                        )
                    }
                }
                item.message?.let { message ->
                    val cardModifier = if (message.id in selectedIds) Modifier.border(2.dp, NrlBlue, RoundedCornerShape(14.dp)) else Modifier
                    SwipeToDeleteItem(
                        itemKey = message.id,
                        enabled = selectedIds.isEmpty(),
                        onDelete = { dispatch(AppAction.DeleteRecord(message.id)) },
                    ) {
                        NrlCard(cardModifier.combinedClickable(
                            onClick = { if (selectedIds.isNotEmpty()) onToggleSelect(message.id) },
                            onLongClick = { onToggleSelect(message.id) },
                        )) {
                            Column(Modifier.padding(12.dp)) {
                                Text(message.sender, fontSize = 11.sp, color = NrlSecondary)
                                Text(message.text, fontSize = 15.sp, modifier = Modifier.padding(top = 3.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicVoiceList(
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    selectedIds: Set<String>,
    onToggleSelect: (String) -> Unit,
    onReport: (CallRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = CallHistory.combine(state.currentRecords, state.currentMessages)
    val listState = rememberLazyListState()
    LaunchedEffect(items.size) { if (items.isNotEmpty()) listState.animateScrollToItem(items.lastIndex) }
    if (items.isEmpty()) {
        EmptyHistory(modifier)
    } else {
        LazyColumn(modifier.fillMaxWidth().padding(horizontal = 12.dp), state = listState, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { it.id }) { item ->
                item.voice?.let { record ->
                    var showMenu by remember(record.id) { mutableStateOf(false) }
                    SwipeToDeleteItem(
                        itemKey = record.id,
                        enabled = selectedIds.isEmpty(),
                        onDelete = { dispatch(AppAction.DeleteRecord(record.id)) },
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Box(Modifier.fillMaxWidth().background(NrlBackground)) {
                            ClassicVoiceBubble(
                                record = record,
                                onPlay = { dispatch(if (state.playingRecordId == record.id) AppAction.StopRecordPlayback else AppAction.PlayRecord(record)) },
                                isPlaying = state.playingRecordId == record.id,
                                selectionMode = selectedIds.isNotEmpty(), isSelected = record.id in selectedIds,
                                onToggleSelect = { onToggleSelect(record.id) },
                                onLongPress = {
                                    if (selectedIds.isNotEmpty()) onToggleSelect(record.id)
                                    else showMenu = true
                                },
                            )
                        }
                    }
                    if (showMenu) {
                        RecordContextMenuDialog(
                            record = record,
                            state = state,
                            dispatch = dispatch,
                            onMultiSelect = { onToggleSelect(record.id); showMenu = false },
                            onReport = { onReport(record); showMenu = false },
                            onDismiss = { showMenu = false },
                        )
                    }
                }
                item.message?.let { message ->
                    SwipeToDeleteItem(
                        itemKey = message.id,
                        enabled = selectedIds.isEmpty(),
                        onDelete = { dispatch(AppAction.DeleteRecord(message.id)) },
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Box(Modifier.fillMaxWidth().background(NrlBackground)) {
                            ClassicTextBubble(message, selectedIds.isNotEmpty(), message.id in selectedIds) { onToggleSelect(message.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicVoiceBubble(
    record: CallRecord,
    onPlay: () -> Unit,
    isPlaying: Boolean = false,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit = onToggleSelect,
) {
    if (!record.hasAudio) {
        val accentColor = if (record.isSelf) NrlOrange else NrlGreen
        val cardBg = when {
            isSelected -> NrlBlue.copy(alpha = 0.14f)
            record.isSelf -> NrlBlue.copy(alpha = 0.08f)
            else -> NrlCard
        }
        val borderColor = if (isSelected) NrlBlue else NrlBorder
        val directionLabel = if (record.isSelf) "发射" else "接收"
        val deviceInfo = record.deviceName.takeIf { it.isNotBlank() } ?: record.deviceModel.takeIf { it.isNotBlank() }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (record.isSelf) Alignment.End else Alignment.Start) {
            Column(
                Modifier
                    .widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .testTag("record-bubble-${record.id}")
                    .background(cardBg)
                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClick = { if (selectionMode) onToggleSelect() },
                        onLongClick = onLongPress,
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        directionLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(accentColor.copy(alpha = 0.14f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                    Text(
                        if (record.isSelf) "${stringResource(R.string.s_b70bb4acc0484cf0)} (${record.callsign}-${record.ssid})" else "${record.callsign}-${record.ssid}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NrlText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    deviceInfo?.let { dev ->
                        Text(
                            dev,
                            fontSize = 10.sp,
                            color = NrlSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(NrlElevated)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    "${formatDuration(record.durationSeconds)} · ${record.codec} · ${formatDate(record.startedAt)}",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = NrlSecondary,
                )
                if (record.qth.isNotBlank()) {
                    Text(record.qth, fontSize = 11.sp, color = NrlSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                record.transcript?.takeIf(String::isNotBlank)?.let {
                    Text(it, fontSize = 12.sp, color = NrlText, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (record.isSelf) Alignment.End else Alignment.Start) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!record.isSelf) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(NrlGreen), contentAlignment = Alignment.Center) {
                    Text(record.callsign.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
            }
            Column(horizontalAlignment = if (record.isSelf) Alignment.End else Alignment.Start) {
                Text("${if (record.isSelf) stringResource(R.string.s_b70bb4acc0484cf0) else "${record.callsign}-${record.ssid}"} ${formatDate(record.startedAt)}", fontSize = 10.sp, color = NrlSecondary)
                if (record.qth.isNotBlank()) Text(record.qth, fontSize = 10.sp, color = NrlSecondary)
                Row(
                    Modifier.padding(top = 4.dp).clip(RoundedCornerShape(18.dp)).testTag("record-bubble-${record.id}")
                        .background(if (isSelected) NrlBlue else if (record.isSelf) NrlPurple else if (record.codec.contains("711")) NrlGreen else NrlPurple)
                        .combinedClickable(onClick = { if (selectionMode) onToggleSelect() else onPlay() }, onLongClick = onLongPress)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.GraphicEq, stringResource(if (isPlaying) R.string.s_4d1e465e4d8011d1 else R.string.s_065ffde11fca43b6), tint = Color.White)
                    Spacer(Modifier.width(24.dp))
                    Text("${record.codec}  ${formatDuration(record.durationSeconds)}", color = Color.White, fontSize = 12.sp)
                }
            }
        }
        record.transcript?.takeIf(String::isNotBlank)?.let {
            Text(it, fontSize = 12.sp, color = NrlSecondary, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun RecordContextMenuDialog(
    record: CallRecord,
    state: AppUiState,
    dispatch: (AppAction) -> Unit,
    onMultiSelect: () -> Unit,
    onReport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val blocked = state.blockedCallsigns.any { it.equals(record.callsign, true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${record.callsign}-${record.ssid}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (record.hasAudio) {
                    TextButton(
                        onClick = { dispatch(AppAction.TranscribeRecord(record)); onDismiss() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.s_ef70d93c3ee7fa69), modifier = Modifier.fillMaxWidth()) }
                }
                TextButton(
                    onClick = onMultiSelect,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("多选", modifier = Modifier.fillMaxWidth()) }
                if (!record.isSelf) {
                    TextButton(
                        onClick = {
                            dispatch(if (blocked) AppAction.UnblockUser(record.callsign) else AppAction.BlockUser(record.callsign))
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(if (blocked) R.string.s_e2c889593d3758ce else R.string.s_5e2a947290d10e89),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    TextButton(
                        onClick = onReport,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.s_d2433b5adc7ea5c1), modifier = Modifier.fillMaxWidth()) }
                }
                TextButton(
                    onClick = { dispatch(AppAction.DeleteRecord(record.id)); onDismiss() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.s_2f9daa828907b93f), color = NrlRed, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}

@Composable
private fun ClassicTextBubble(message: ChatMessage, selectionMode: Boolean = false, isSelected: Boolean = false, onToggleSelect: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (message.isSelf) Alignment.End else Alignment.Start) {
        Text("${message.sender} · ${formatDate(message.timestamp)}", fontSize = 10.sp, color = NrlSecondary)
        Text(
            message.text, color = if (message.isSelf) Color.White else com.nrlptt.pttapp.ui.theme.NrlText,
            modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(16.dp))
                .background(if (isSelected) NrlPurple else if (message.isSelf) NrlBlue else com.nrlptt.pttapp.ui.theme.NrlCard)
                .combinedClickable(onClick = { if (selectionMode) onToggleSelect() }, onLongClick = onToggleSelect)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun DmrVoiceScreen(state: AppUiState, dispatch: (AppAction) -> Unit, policy: AdaptiveLayoutPolicy) {
    var editingSlot by remember { mutableStateOf<Int?>(null) }
    FoldableVoiceLayout(
        state = state,
        policy = policy,
        primaryContent = { contentModifier ->
            if (policy.compactHeight) {
                Column(contentModifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                    DmrConnectionCard(state, dispatch) { editingSlot = it }
                    Spacer(Modifier.height(12.dp))
                    MiniHistoryCard(
                        state.currentRecords,
                        { dispatch(if (state.playingRecordId == it.id) AppAction.StopRecordPlayback else AppAction.PlayRecord(it)) },
                        playingRecordId = state.playingRecordId,
                        dmrTalkgroups = state.dmr.favoriteTalkgroups,
                        onDelete = { dispatch(AppAction.DeleteRecord(it.id)) },
                        fillAvailableHeight = false,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            } else {
                Column(contentModifier.padding(horizontal = 12.dp)) {
                    DmrConnectionCard(state, dispatch) { editingSlot = it }
                    Spacer(Modifier.height(10.dp))
                    MiniHistoryCard(
                        state.currentRecords,
                        { dispatch(if (state.playingRecordId == it.id) AppAction.StopRecordPlayback else AppAction.PlayRecord(it)) },
                        modifier = Modifier.weight(1f),
                        playingRecordId = state.playingRecordId,
                        dmrTalkgroups = state.dmr.favoriteTalkgroups,
                        onDelete = { dispatch(AppAction.DeleteRecord(it.id)) },
                        fillAvailableHeight = true,
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        },
        consoleSummary = {
            Text(
                "TS${state.dmr.slot} · ${state.dmr.currentTalkgroupInfo.displayName}",
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                fontSize = 15.sp,
                color = NrlText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "CC ${state.dmr.colorCode} · ${if (state.dmr.dualSlotMonitor) stringResource(R.string.s_83f890f760a93301) else stringResource(R.string.s_0927e1ca19f14c53)}",
                fontSize = 11.sp,
                color = NrlSecondary,
            )
        },
        pttDock = { btnHeight ->
            PttDock(state, dispatch, buttonHeightDp = btnHeight)
        },
    )
    editingSlot?.let { slot ->
        DmrTalkgroupPickerSheet(
            config = state.dmr,
            slot = slot,
            onDismiss = { editingSlot = null },
            onDispatch = dispatch,
        )
    }
}

@Composable
private fun DmrConnectionCard(state: AppUiState, dispatch: (AppAction) -> Unit, onEditSlot: (Int) -> Unit) {
    NrlCard {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.s_ca2357b406e0b5eb), Icons.Rounded.Public) {
                StatusChip(if (state.connectionStatus.name == "CONNECTED") stringResource(R.string.s_5be0323e8adcaeae) else if (state.connectionStatus.name == "CONNECTING") stringResource(R.string.s_a898478be1813b95) else stringResource(R.string.s_3d52574ce1500561), state.connectionStatus.name == "CONNECTED")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.s_773ace2256c9fa66), color = NrlSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                val monitorTint = if (state.dmr.dualSlotMonitor) NrlTeal else NrlSecondary
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(monitorTint.copy(alpha = 0.12f))
                        .clickable { dispatch(AppAction.ToggleDmrDualSlot) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.Hearing, null, tint = monitorTint, modifier = Modifier.size(14.dp))
                    Text(if (state.dmr.dualSlotMonitor) stringResource(R.string.s_83f890f760a93301) else stringResource(R.string.s_0927e1ca19f14c53), color = monitorTint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                SlotCard(state, 1, Modifier.weight(1f), { dispatch(AppAction.SetDmrSlot(1)) }) { onEditSlot(1) }
                SlotCard(state, 2, Modifier.weight(1f), { dispatch(AppAction.SetDmrSlot(2)) }) { onEditSlot(2) }
            }
            InfoLine(state.dmr.serverAddress, state.dmr.networkName)
        }
    }
}

@Composable
private fun SlotCard(state: AppUiState, slot: Int, modifier: Modifier, onSelect: () -> Unit, onEdit: () -> Unit) {
    val selected = state.dmr.slot == slot
    val isTxHere = state.isTransmitting && selected
    val isMonitored = selected || state.dmr.dualSlotMonitor
    val tgInfo = state.dmr.talkgroupInfo(slot)
    val accent = when {
        isTxHere -> NrlRed
        selected -> NrlBlue
        isMonitored -> NrlTeal
        else -> NrlSecondary
    }
    val statusBadge = when {
        isTxHere -> "TX"
        selected -> stringResource(R.string.s_227979c080a51f82)
        isMonitored -> stringResource(R.string.s_9ebb02616cb06318)
        else -> "待机"
    }
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected || isTxHere) accent.copy(alpha = 0.10f) else NrlBackground)
            .border(if (selected || isTxHere) 1.5.dp else 0.dp, if (selected || isTxHere) accent.copy(alpha = 0.75f) else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "TS$slot",
                color = if (selected || isTxHere) Color.White else accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected || isTxHere) accent else accent.copy(alpha = 0.15f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(statusBadge, color = accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(com.nrlptt.pttapp.ui.theme.NrlCard.copy(alpha = 0.9f))
                    .clickable(onClick = onEdit),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.SwapHoriz, stringResource(R.string.s_5327a1d452efc5ed), tint = NrlSecondary, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            tgInfo.displayName,
            color = if (isMonitored) NrlText else NrlSecondary,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            fontSize = 17.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun InfoLine(start: String, end: String) {
    Row {
        Text(start, color = NrlSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), maxLines = 1)
        Text(end, color = NrlSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun FmoVoiceScreen(state: AppUiState, dispatch: (AppAction) -> Unit, policy: AdaptiveLayoutPolicy) {
    var showServers by remember { mutableStateOf(false) }
    var showQsoDialog by remember { mutableStateOf(false) }
    var qsoPeer by remember { mutableStateOf("") }
    var qsoUid by remember { mutableStateOf("") }
    var qsoGrid by remember { mutableStateOf("") }
    val defaultQsoComment = stringResource(R.string.default_qso_comment)
    var qsoComment by remember { mutableStateOf(defaultQsoComment) }
    var qsoFrequency by remember { mutableStateOf("") }
    FoldableVoiceLayout(
        state = state,
        policy = policy,
        primaryContent = { contentModifier ->
            val serverCard: @Composable () -> Unit = {
                val serverTitle = state.fmoServer.name.ifBlank { state.fmoServer.callsign }
                val addressAndCallsign = buildString {
                    append("${state.fmoServer.host}:${state.fmoServer.port}")
                    if (state.fmoServer.callsign.isNotBlank()) {
                        append(" · ")
                        append(state.fmoServer.callsign)
                    }
                }
                NrlCard(Modifier.clickable { showServers = true }) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Router, null, tint = NrlBlue, modifier = Modifier.size(18.dp))
                            Text(
                                serverTitle,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NrlText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            StatusChip(
                                if (state.connectionStatus == com.nrlptt.pttapp.model.ConnectionStatus.CONNECTED) stringResource(R.string.s_5be0323e8adcaeae)
                                else if (state.connectionStatus == com.nrlptt.pttapp.model.ConnectionStatus.CONNECTING) stringResource(R.string.s_a898478be1813b95)
                                else stringResource(R.string.s_3d52574ce1500561),
                                state.connectionStatus == com.nrlptt.pttapp.model.ConnectionStatus.CONNECTED,
                            )
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                addressAndCallsign,
                                color = NrlSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                stringResource(R.string.s_4c9ba40ec70bcb0a, state.fmoServer.online),
                                color = NrlSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            val pendingQsoBanner: @Composable () -> Unit = {
                state.fmoPendingQso?.let { pending ->
                    Spacer(Modifier.height(8.dp))
                    NrlCard(Modifier.clickable {
                        qsoPeer = pending.peer
                        qsoUid = pending.peerUid.toString()
                        showQsoDialog = true
                    }) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${pending.peer} · ${pending.comment}", color = NrlOrange, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.fmo_qso_send), color = NrlBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            if (policy.compactHeight) {
                Column(contentModifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                    serverCard()
                    pendingQsoBanner()
                    Spacer(Modifier.height(10.dp))
                    MiniHistoryCard(
                        state.currentRecords,
                        { dispatch(if (state.playingRecordId == it.id) AppAction.StopRecordPlayback else AppAction.PlayRecord(it)) },
                        playingRecordId = state.playingRecordId,
                        onDelete = { dispatch(AppAction.DeleteRecord(it.id)) },
                        fillAvailableHeight = false,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            } else {
                Column(contentModifier.padding(horizontal = 12.dp)) {
                    serverCard()
                    pendingQsoBanner()
                    Spacer(Modifier.height(10.dp))
                    MiniHistoryCard(
                        state.currentRecords,
                        { dispatch(if (state.playingRecordId == it.id) AppAction.StopRecordPlayback else AppAction.PlayRecord(it)) },
                        modifier = Modifier.weight(1f),
                        playingRecordId = state.playingRecordId,
                        onDelete = { dispatch(AppAction.DeleteRecord(it.id)) },
                        fillAvailableHeight = true,
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        },
        consoleSummary = {
            Text(state.fmoServer.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = NrlText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.s_b6e42a4882f6f1c2, state.fmoServer.callsign, state.fmoServer.online),
                fontSize = 11.sp,
                color = NrlSecondary,
                maxLines = 1,
            )
        },
        pttDock = { btnHeight ->
            PttDock(
                state = state,
                dispatch = dispatch,
                onFmoQsoClick = {
                    val pending = state.fmoPendingQso
                    if (pending != null) {
                        qsoPeer = pending.peer
                        qsoUid = pending.peerUid.toString()
                    } else if (!state.activeSpeaker.isNullOrBlank()) {
                        qsoPeer = state.activeSpeaker
                        state.fmoActiveSpeakerUid?.takeIf { it > 0L }?.let { qsoUid = it.toString() }
                        state.fmoActiveSpeakerUser?.frequencyMHz?.takeIf { it > 0.0 }?.let {
                            qsoFrequency = String.format(java.util.Locale.US, "%.4f", it)
                        }
                    }
                    showQsoDialog = true
                },
                onFmoServerPickerClick = { showServers = true },
                buttonHeightDp = btnHeight,
            )
        },
    )
    if (showQsoDialog) {
        AlertDialog(
            onDismissRequest = { showQsoDialog = false },
            title = { Text(stringResource(R.string.fmo_qso_title), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(qsoPeer, { qsoPeer = it.uppercase() }, label = { Text(stringResource(R.string.fmo_qso_peer)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(qsoUid, { qsoUid = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.fmo_qso_uid)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(qsoGrid, { qsoGrid = it }, label = { Text(stringResource(R.string.fmo_qso_grid)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(qsoComment, { qsoComment = it }, label = { Text(stringResource(R.string.fmo_qso_comment)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(qsoFrequency, { qsoFrequency = it }, label = { Text(stringResource(R.string.fmo_qso_frequency)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    state.fmoQsoRecords.take(3).forEach { record ->
                        Text("${record.peer} · ${record.status.name}", color = NrlSecondary, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val uid = qsoUid.toLongOrNull() ?: return@Button
                        dispatch(AppAction.SendFmoQso(qsoPeer, uid, qsoGrid, qsoComment, ((qsoFrequency.toDoubleOrNull() ?: 0.0) * 1_000_000).toLong()))
                        showQsoDialog = false
                    },
                    enabled = qsoPeer.isNotBlank() && (qsoUid.toLongOrNull() ?: 0) > 0,
                ) { Text(stringResource(R.string.fmo_qso_send)) }
            },
            dismissButton = {
                TextButton(onClick = { showQsoDialog = false }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) }
            },
        )
    }
    if (showServers) {
        val connectableServers = remember(state.fmoServers, state.fmoServerProbeStates) {
            state.fmoServers
                .filter { state.fmoServerProbeStates[it.id]?.kind == "connectable" }
                .sortedWith(
                    compareByDescending<com.nrlptt.pttapp.model.FmoServer> { it.favorite }
                        .thenByDescending { it.online }
                        .thenBy { it.name },
                )
        }
        AlertDialog(
            onDismissRequest = { showServers = false }, title = { Text(stringResource(R.string.s_e2ce8b1170c649d9)) },
            text = {
                if (connectableServers.isEmpty()) {
                    Text("暂无已验证可连接的服务器，请在“连接”页等待证书自动验证", color = NrlSecondary, fontSize = 13.sp)
                } else {
                    LazyColumn {
                        items(connectableServers, key = { it.id }) { server ->
                            Row(Modifier.fillMaxWidth().clickable { dispatch(AppAction.SelectFmoServer(server)); showServers = false }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(server.name, fontWeight = FontWeight.SemiBold)
                                    Text("${server.callsign} · ${server.host}:${server.port}", color = NrlSecondary, fontSize = 12.sp)
                                    Text("当前证书可连接", color = NrlGreen, fontSize = 10.sp, maxLines = 1)
                                }
                                Text(stringResource(R.string.s_4c9ba40ec70bcb0a, server.online), color = NrlSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showServers = false }) { Text(stringResource(R.string.s_3fd47edce45b3603)) } },
        )
    }
}
