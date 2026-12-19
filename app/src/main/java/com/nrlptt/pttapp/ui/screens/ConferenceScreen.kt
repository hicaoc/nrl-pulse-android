package com.nrlptt.pttapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nrlptt.pttapp.ConferencePresentation
import com.nrlptt.pttapp.NrlApplication
import com.nrlptt.pttapp.R
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.ConferenceTheme
import com.nrlptt.pttapp.ui.components.MessageInput
import com.nrlptt.pttapp.ui.components.PttDock
import com.nrlptt.pttapp.ui.components.SwipeToDeleteItem
import com.nrlptt.pttapp.ui.components.formatDuration
import java.util.Locale
import kotlinx.coroutines.delay

private data class ConferenceColors(val background: Color, val surface: Color, val accent: Color, val secondary: Color)

@Composable
private fun conferenceColors(theme: ConferenceTheme) = when (theme) {
    ConferenceTheme.RADIO -> ConferenceColors(Color(0xFF07101F), Color(0xFF11263B), Color(0xFF66FFD1), Color(0xFF8CA7C7))
    ConferenceTheme.MODERN -> ConferenceColors(Color(0xFF111318), Color(0xFF22262E), Color(0xFF8AB4FF), Color(0xFFAAB1BD))
    ConferenceTheme.MILITARY -> ConferenceColors(Color(0xFF151B12), Color(0xFF293322), Color(0xFFB4D66C), Color(0xFF9DA88E))
    ConferenceTheme.RETRO -> ConferenceColors(Color(0xFF21170C), Color(0xFF392815), Color(0xFFFFC45E), Color(0xFFC5A476))
}

@Composable
fun ConferenceScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    val group = state.currentGroup ?: return
    val colors = conferenceColors(state.conferenceTheme)
    var now by remember(group.id) { mutableLongStateOf(System.currentTimeMillis()) }
    var roomPicker by remember { mutableStateOf(false) }
    var themePicker by remember { mutableStateOf(false) }
    var panel by remember { mutableIntStateOf(0) }
    var floating by remember { mutableStateOf(true) }
    val app = LocalContext.current.applicationContext as? NrlApplication
    var volume by remember { mutableStateOf((app?.systemVolume?.fraction ?: 0.5f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0.5f) }
    LaunchedEffect(group.id) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val elapsed = ((now - (state.roomJoinedAt ?: now)) / 1000).coerceAtLeast(0)
    Column(Modifier.fillMaxSize().background(colors.background).testTag(if (group.isSfu) "sfu-screen" else "conference-screen")) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { dispatch(AppAction.LeaveRoom) }, modifier = Modifier.testTag("conference-leave")) {
                Icon(Icons.Rounded.Close, stringResource(R.string.s_3fd47edce45b3603), tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(group.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text("CH-${group.id} · ${if (group.isSfu) "Opus" else "G.711"} · ${state.connectionStatus}", color = colors.secondary, fontSize = 11.sp)
            }
            Text(String.format(Locale.US, "%02d:%02d", elapsed / 60, elapsed % 60), color = colors.accent, fontFamily = FontFamily.Monospace)
            Box {
                IconButton(onClick = { roomPicker = true }, modifier = Modifier.testTag("conference-room-switch")) {
                    Icon(Icons.Rounded.ArrowDropDown, group.name, tint = Color.White)
                }
                DropdownMenu(expanded = roomPicker, onDismissRequest = { roomPicker = false }) {
                    state.groups.forEach { room ->
                        DropdownMenuItem(text = { Text(room.name) }, onClick = { dispatch(AppAction.JoinGroup(room)); roomPicker = false })
                    }
                }
            }
            Box {
                IconButton(onClick = { themePicker = true }, modifier = Modifier.testTag("conference-theme")) {
                    Icon(Icons.Rounded.Palette, stringResource(R.string.conference_theme), tint = colors.accent)
                }
                DropdownMenu(expanded = themePicker, onDismissRequest = { themePicker = false }) {
                    ConferenceTheme.entries.forEach { theme ->
                        DropdownMenuItem(text = { Text(stringResource(theme.label())) }, modifier = Modifier.testTag("conference-theme-${theme.name}"), onClick = { dispatch(AppAction.SetConferenceTheme(theme)); themePicker = false })
                    }
                }
            }
            IconButton(onClick = { dispatch(AppAction.LoadGroupDetail(group)) }) {
                Icon(Icons.Rounded.Refresh, stringResource(R.string.s_3e73fa60b9ec5ecd), tint = Color.White)
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(if (state.activeSpeaker != null) colors.accent else colors.surface, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(state.activeSpeaker ?: stringResource(R.string.s_d23fb7f3436b6812), color = Color.White, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.s_meter), color = colors.secondary, fontSize = 10.sp)
            Spacer(Modifier.width(8.dp))
            LinearProgressIndicator(progress = { state.audioLevel.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f }, modifier = Modifier.width(100.dp))
        }
        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            FilterChip(selected = panel == 0, onClick = { panel = 0 }, label = { Text(stringResource(R.string.s_9ee45fa930821693), fontSize = 10.sp) })
            FilterChip(selected = panel == 1, onClick = { panel = 1 }, modifier = Modifier.testTag("conference-chat"), label = { Text(stringResource(R.string.s_e574a5a971f13df4), fontSize = 10.sp) })
            FilterChip(selected = panel == 2, onClick = { panel = 2 }, modifier = Modifier.testTag("conference-captions"), label = { Text(stringResource(R.string.s_dcf65d2ffa0be5f1), fontSize = 10.sp) })
            FilterChip(selected = panel == 3, onClick = { panel = 3 }, modifier = Modifier.testTag("conference-records"), label = { Text(stringResource(R.string.s_ef28216629be020b), fontSize = 10.sp) })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (panel) {
                0 -> ConferenceMembers(state, dispatch, colors)
                1 -> {
                    val messages = ConferencePresentation.danmaku(state.currentMessages, now, floating)
                    Column(Modifier.fillMaxSize()) {
                        TextButton(onClick = { floating = !floating }, modifier = Modifier.align(Alignment.End)) {
                            Text(stringResource(if (floating) R.string.floating_messages else R.string.static_messages), color = colors.accent)
                        }
                        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(messages, key = { it.id }) { message ->
                                Surface(color = colors.surface, shape = RoundedCornerShape(12.dp)) {
                                    Column(Modifier.padding(10.dp)) {
                                        Text(message.sender, color = colors.accent, fontSize = 10.sp)
                                        Text(message.text, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
                2 -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(state.liveTranscript.ifBlank { stringResource(R.string.s_6b75162f19b7cb3f) }, color = colors.accent, fontSize = 18.sp)
                }
                3 -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.currentRecords.isEmpty()) item { Text(stringResource(R.string.s_f9aed4d7aed1afbd), color = colors.secondary) }
                    items(state.currentRecords, key = { it.id }) { record ->
                        SwipeToDeleteItem(
                            itemKey = record.id,
                            onDelete = { dispatch(AppAction.DeleteRecord(record.id)) },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Surface(color = colors.surface, shape = RoundedCornerShape(12.dp)) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${record.callsign}-${record.ssid}", color = Color.White)
                                        Text("${record.codec} · ${formatDuration(record.durationSeconds)}", color = colors.secondary, fontSize = 10.sp)
                                    }
                                    if (record.hasAudio) {
                                        IconButton(onClick = { dispatch(if (state.playingRecordId == record.id) AppAction.StopRecordPlayback else AppAction.PlayRecord(record)) }) {
                                            Icon(if (state.playingRecordId == record.id) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, stringResource(R.string.s_065ffde11fca43b6), tint = colors.accent)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (panel == 1) MessageInput(state.draftMessage, { dispatch(AppAction.DraftChanged(it)) }, { dispatch(AppAction.SendText) })
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.volume_short), color = colors.secondary, fontSize = 10.sp)
            Slider(value = volume.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f, onValueChange = {
                volume = it.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
                app?.let { a -> a.systemVolume.volume = (volume * a.systemVolume.maxVolume).toInt() }
            }, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
        PttDock(state, dispatch)
    }
}

@Composable
private fun ConferenceMembers(state: AppUiState, dispatch: (AppAction) -> Unit, colors: ConferenceColors) {
    val identities = (state.speakerLevels.map { it.id } + state.devices.map { "${it.callsign}-${it.ssid}" }).distinct()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp), modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (identities.isEmpty()) item { Text(stringResource(R.string.s_eeb7bcceaae14084), color = colors.secondary, modifier = Modifier.padding(16.dp)) }
        items(identities, key = { it }) { identity ->
            val speaker = state.speakerLevels.firstOrNull { it.id == identity }
            Surface(color = colors.surface, shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(identity, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { dispatch(AppAction.ToggleSpeakerMute(identity)) }, modifier = Modifier.size(32.dp)) {
                            Icon(if (speaker?.muted == true) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, stringResource(if (speaker?.muted == true) R.string.unmute_speaker else R.string.mute_speaker), tint = if (speaker?.muted == true) Color(0xFFFF7C86) else colors.secondary)
                        }
                    }
                    LinearProgressIndicator(progress = { (speaker?.level ?: 0f).takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private fun ConferenceTheme.label() = when (this) {
    ConferenceTheme.RADIO -> R.string.s_58b741cc8da2cd86
    ConferenceTheme.MODERN -> R.string.s_ecc0eca3d2db6372
    ConferenceTheme.MILITARY -> R.string.s_f969e1cf34bf094b
    ConferenceTheme.RETRO -> R.string.s_9ad64055db5cb774
}
