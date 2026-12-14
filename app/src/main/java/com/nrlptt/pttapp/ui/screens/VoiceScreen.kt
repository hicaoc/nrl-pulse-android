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
import com.nrlptt.pttapp.ui.AdaptiveLayoutPolicy
import com.nrlptt.pttapp.ui.components.EmptyHistory
import com.nrlptt.pttapp.ui.components.HistoryRow
import com.nrlptt.pttapp.ui.components.MessageInput
import com.nrlptt.pttapp.ui.components.MiniHistoryCard
import com.nrlptt.pttapp.ui.components.NrlCard
import com.nrlptt.pttapp.ui.components.PttDock
import com.nrlptt.pttapp.ui.components.PttEffect
import com.nrlptt.pttapp.ui.components.SectionHeader
import com.nrlptt.pttapp.ui.components.StatusChip
import com.nrlptt.pttapp.ui.components.formatDate
import com.nrlptt.pttapp.ui.components.formatDuration
import com.nrlptt.pttapp.ui.theme.NrlBackground
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlCard
import com.nrlptt.pttapp.ui.theme.NrlGreen
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlPurple
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlSky
import com.nrlptt.pttapp.ui.theme.NrlTeal

@Composable
fun VoiceScreen(state: AppUiState, dispatch: (AppAction) -> Unit, foldingBounds: android.graphics.Rect? = null) {
    when (state.selectedNetwork) {
        NetworkMode.NRL -> if (state.currentGroup?.isConference == true || state.currentGroup?.isSfu == true) ConferenceScreen(state, dispatch) else NrlVoiceScreen(state, dispatch, foldingBounds)
        NetworkMode.DMR -> DmrVoiceScreen(state, dispatch)
        NetworkMode.FMO -> FmoVoiceScreen(state, dispatch)
    }
}

@Composable
private fun NrlVoiceScreen(state: AppUiState, dispatch: (AppAction) -> Unit, foldingBounds: android.graphics.Rect?) {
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
        if (state.voiceStyle == VoiceStyle.CLASSIC) {
            ClassicVoice(state, dispatch, selectedIds, toggleSelection, { reporting = it }, Modifier.weight(1f))
        } else Column(Modifier.fillMaxSize()) {
            RadioHistory(state, dispatch, Modifier.weight(1f).padding(horizontal = 12.dp).testTag("nrl-history"), selectedIds, toggleSelection, { reporting = it })
            OnlineMemberPanel(state)
            MessageInput(state.draftMessage, { dispatch(AppAction.DraftChanged(it)) }, { dispatch(AppAction.SendText) })
            PttDock(state, dispatch)
        }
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
    val sweep by animateFloatAsState(if (state.isTransmitting || state.activeSpeaker != null) 300f else 235f, label = "ring")
    Box(modifier, contentAlignment = Alignment.Center) {
        PttEffect(state.pttEffect, if (state.isTransmitting || state.activeSpeaker != null) state.audioLevel else 0.15f,
            color, active = true, modifier = Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 2.dp.toPx()
            drawCircle(color.copy(alpha = 0.45f), radius = size.minDimension / 2 - stroke, style = Stroke(stroke))
            drawArc(color.copy(alpha = 0.16f), -90f, sweep, false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
            if (state.isTransmitting && state.activeSpeaker != null) drawArc(NrlPurple, -90f, 360f, false, style = Stroke(3.dp.toPx()))
            drawCircle(Color.White, radius = size.minDimension * 0.38f)
            drawCircle(color.copy(alpha = 0.05f), radius = size.minDimension * 0.46f)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (state.isTransmitting) Icons.Rounded.Mic else Icons.Rounded.Headphones, null, tint = color, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                when { state.isTransmitting -> stringResource(R.string.s_cfd5ab87d11c7950); state.activeSpeaker != null -> stringResource(R.string.s_5f8b6cd3635a8855); else -> stringResource(R.string.s_d23fb7f3436b6812) },
                color = NrlSecondary, fontSize = 11.sp,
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

@Composable
private fun ClassicVoice(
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
    Column(modifier.fillMaxSize()) {
        if (items.isEmpty()) {
            EmptyHistory(Modifier.weight(1f))
        } else {
            LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = listState, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(items, key = { it.id }) { item ->
                    item.voice?.let { record ->
                        var showMenu by remember(record.id) { mutableStateOf(false) }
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
                        ClassicTextBubble(message, selectedIds.isNotEmpty(), message.id in selectedIds) { onToggleSelect(message.id) }
                    }
                }
            }
        }
        MessageInput(state.draftMessage, { dispatch(AppAction.DraftChanged(it)) }, { dispatch(AppAction.SendText) })
        OnlineMemberPanel(state)
        PttDock(state, dispatch)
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
                TextButton(
                    onClick = { dispatch(AppAction.TranscribeRecord(record)); onDismiss() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.s_ef70d93c3ee7fa69), modifier = Modifier.fillMaxWidth()) }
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
private fun DmrVoiceScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var editingSlot by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            BoxWithConstraints {
                if (maxWidth >= 600.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) { DmrConnectionCard(state, dispatch) { editingSlot = it } }
                        Column(Modifier.weight(1f)) {
                            MiniHistoryCard(
                                state.currentRecords,
                                { dispatch(if (state.playingRecordId == it.id) AppAction.StopRecordPlayback else AppAction.PlayRecord(it)) },
                                playingRecordId = state.playingRecordId,
                            )
                        }
                    }
                } else {
                    Column {
                        DmrConnectionCard(state, dispatch) { editingSlot = it }
                        Spacer(Modifier.height(12.dp))
                        MiniHistoryCard(
                            state.currentRecords,
                            { dispatch(if (state.playingRecordId == it.id) AppAction.StopRecordPlayback else AppAction.PlayRecord(it)) },
                            playingRecordId = state.playingRecordId,
                        )
                    }
                }
            }
        }
        PttDock(state, dispatch)
    }
    editingSlot?.let { slot ->
        TalkgroupDialog(state, slot, { editingSlot = null }) { id, name ->
            dispatch(AppAction.SetDmrTalkgroup(slot, id, name)); editingSlot = null
        }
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
                Row(Modifier.clip(RoundedCornerShape(10.dp)).background(NrlTeal.copy(alpha = 0.1f)).clickable { dispatch(AppAction.ToggleDmrDualSlot) }.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Icon(Icons.Rounded.Hearing, null, tint = NrlTeal, modifier = Modifier.size(14.dp))
                    Text(if (state.dmr.dualSlotMonitor) stringResource(R.string.s_83f890f760a93301) else stringResource(R.string.s_0927e1ca19f14c53), color = NrlTeal, fontSize = 10.sp)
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
    val id = if (slot == 1) state.dmr.slot1Talkgroup else state.dmr.slot2Talkgroup
    val name = if (slot == 1) state.dmr.slot1Name else state.dmr.slot2Name
    val color = if (selected) NrlBlue else NrlTeal
    Column(
        modifier.clip(RoundedCornerShape(11.dp)).background(if (selected) NrlBlue.copy(alpha = 0.09f) else NrlBackground)
            .border(if (selected) 1.5.dp else 0.dp, color, RoundedCornerShape(11.dp))
            .clickable(onClick = onSelect).padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("TS$slot", color = if (selected) Color.White else color, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (selected) color else color.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 2.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (selected) stringResource(R.string.s_227979c080a51f82) else stringResource(R.string.s_9ebb02616cb06318), color = color, fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Rounded.SwapHoriz, stringResource(R.string.s_5327a1d452efc5ed), tint = NrlSecondary, modifier = Modifier.size(20.dp).clickable(onClick = onEdit))
        }
        Spacer(Modifier.height(7.dp))
        Text("$name（TG$id）", fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun TalkgroupDialog(state: AppUiState, slot: Int, onDismiss: () -> Unit, onSave: (Int, String) -> Unit) {
    var id by remember { mutableStateOf((if (slot == 1) state.dmr.slot1Talkgroup else state.dmr.slot2Talkgroup).toString()) }
    var name by remember { mutableStateOf(if (slot == 1) state.dmr.slot1Name else state.dmr.slot2Name) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(stringResource(R.string.s_4a254480a02cb258, slot)) },
        text = {
            Column {
                if (state.dmr.favoriteTalkgroups.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.dmr.favoriteTalkgroups.forEach { tg ->
                            androidx.compose.material3.FilterChip(
                                selected = id == tg.id.toString(),
                                onClick = {
                                    id = tg.id.toString()
                                    name = tg.name.ifBlank { "TG ${tg.id}" }
                                },
                                label = { Text("${tg.name.ifBlank { "TG" }} (${tg.id})") },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(value = id, onValueChange = { id = it.filter(Char::isDigit).take(8) }, label = { Text(stringResource(R.string.s_1b0e28cffab36d02)) }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.s_c2b85176ed3ac81e)) }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = { id.toIntOrNull()?.takeIf { it > 0 }?.let { onSave(it, name) } }) { Text(stringResource(R.string.s_a3030bf8f16dc63c)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}

@Composable
private fun FmoVoiceScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var showServers by remember { mutableStateOf(false) }
    var qsoPeer by remember { mutableStateOf("") }
    var qsoUid by remember { mutableStateOf("") }
    var qsoGrid by remember { mutableStateOf("") }
    val defaultQsoComment = stringResource(R.string.default_qso_comment)
    var qsoComment by remember { mutableStateOf(defaultQsoComment) }
    var qsoFrequency by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            NrlCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(stringResource(R.string.s_2388cbc6a486af9f), Icons.Rounded.Router) {
                        StatusChip(if (state.connectionStatus == com.nrlptt.pttapp.model.ConnectionStatus.CONNECTED) stringResource(R.string.s_5be0323e8adcaeae) else if (state.connectionStatus == com.nrlptt.pttapp.model.ConnectionStatus.CONNECTING) stringResource(R.string.s_a898478be1813b95) else stringResource(R.string.s_3d52574ce1500561), state.connectionStatus == com.nrlptt.pttapp.model.ConnectionStatus.CONNECTED)
                    }
                    Column(Modifier.fillMaxWidth().clickable { showServers = true }) {
                        Text(state.fmoServer.name, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                        Text("${state.fmoServer.host}:${state.fmoServer.port}", color = NrlSecondary, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                        Row {
                            Text(state.fmoServer.callsign, color = NrlSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            Text(stringResource(R.string.s_4c9ba40ec70bcb0a, state.fmoServer.online), color = NrlSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            MiniHistoryCard(
                state.currentRecords,
                { dispatch(if (state.playingRecordId == it.id) AppAction.StopRecordPlayback else AppAction.PlayRecord(it)) },
                playingRecordId = state.playingRecordId,
            )
            Spacer(Modifier.height(12.dp))
            NrlCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(stringResource(R.string.fmo_qso_title), Icons.Rounded.History)
                    state.fmoPendingQso?.let { pending ->
                        Text("${pending.peer} · ${pending.comment}", color = NrlOrange)
                        TextButton(onClick = {
                            dispatch(AppAction.SendFmoQso(pending.peer, pending.peerUid.toLong(), qsoGrid, qsoComment,
                                ((qsoFrequency.toDoubleOrNull() ?: 0.0) * 1_000_000).toLong()))
                        }) { Text(stringResource(R.string.fmo_qso_send)) }
                    }
                    OutlinedTextField(qsoPeer, { qsoPeer = it.uppercase() }, label = { Text(stringResource(R.string.fmo_qso_peer)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(qsoUid, { qsoUid = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.fmo_qso_uid)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(qsoGrid, { qsoGrid = it }, label = { Text(stringResource(R.string.fmo_qso_grid)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(qsoComment, { qsoComment = it }, label = { Text(stringResource(R.string.fmo_qso_comment)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(qsoFrequency, { qsoFrequency = it }, label = { Text(stringResource(R.string.fmo_qso_frequency)) }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        dispatch(AppAction.SendFmoQso(qsoPeer, qsoUid.toLong(), qsoGrid, qsoComment,
                            ((qsoFrequency.toDoubleOrNull() ?: 0.0) * 1_000_000).toLong()))
                    }, enabled = qsoPeer.isNotBlank() && (qsoUid.toLongOrNull() ?: 0) > 0) { Text(stringResource(R.string.fmo_qso_send)) }
                    state.fmoQsoRecords.take(3).forEach { record -> Text("${record.peer} · ${record.status.name}", color = NrlSecondary, fontSize = 11.sp) }
                }
            }
        }
        PttDock(
            state = state,
            dispatch = dispatch,
            onFmoQsoClick = {
                state.fmoPendingQso?.let { pending ->
                    qsoPeer = pending.peer
                    qsoUid = pending.peerUid.toString()
                }
            },
            onFmoServerPickerClick = { showServers = true },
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
