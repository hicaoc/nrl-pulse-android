package com.nrlptt.pttapp.ui.screens

import com.nrlptt.pttapp.R
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nrlptt.pttapp.audio.TailToneRecorder
import com.nrlptt.pttapp.audio.ToneGenerator
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.NetworkMode
import com.nrlptt.pttapp.model.TailToneClip
import com.nrlptt.pttapp.model.TailToneKind
import com.nrlptt.pttapp.ui.components.NrlCard
import com.nrlptt.pttapp.ui.theme.NrlBackground
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlTeal
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TailToneScreen(state: AppUiState, dispatch: (AppAction) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val recorder = remember { TailToneRecorder() }
    var recording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableDoubleStateOf(0.0) }
    var editing by remember { mutableStateOf<TailToneClip?>(null) }
    var deleting by remember { mutableStateOf<TailToneClip?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val recordedToneName = stringResource(R.string.s_75510661a9c04e9f)
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { dispatch(AppAction.ImportTailTone(it.toString())) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && !state.isTransmitting) {
            recording = recorder.start()
        }
    }
    DisposableEffect(Unit) { onDispose { if (recorder.isRecording) recorder.stop() } }
    LaunchedEffect(recording) {
        if (recording) {
            val started = System.currentTimeMillis()
            while (recording) {
                recordingSeconds = (System.currentTimeMillis() - started) / 1000.0
                if (recordingSeconds >= 15.0) {
                    dispatch(AppAction.SaveRecordedTailTone(recorder.stop(), recordedToneName)); recording = false; break
                }
                delay(100)
            }
        } else recordingSeconds = 0.0
    }
    Column(Modifier.fillMaxSize().background(NrlBackground)) {
        CenterAlignedTopAppBar(
            title = { Text(stringResource(R.string.s_4dfcf7d18945c910), fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.s_df53bb702b615c68)) } },
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = NrlBackground),
        )
        LazyColumn(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                NrlCard {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.MusicNote, null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.s_b3ff660591d87848), fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(stringResource(R.string.s_103f49552b680521, state.tailTones.size), color = NrlSecondary)
                        }
                        Text(stringResource(R.string.s_f2df2da1e372d4da), color = NrlSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            ToneAddButton(stringResource(R.string.s_ef3955a59aa4279a), Modifier.weight(1f)) { editing = TailToneClip("", "", TailToneKind.MDC, "1234") }
                            ToneAddButton(stringResource(R.string.s_890800d28bbc2e89), Modifier.weight(1f)) { editing = TailToneClip("", "", TailToneKind.DTMF, "123") }
                            ToneAddButton(stringResource(R.string.s_b97400a3f67556dc), Modifier.weight(1f)) { editing = TailToneClip("", "", TailToneKind.CW, "CQ") }
                        }
                        Spacer(Modifier.height(9.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Button(
                                onClick = {
                                    if (recording) {
                                        dispatch(AppAction.SaveRecordedTailTone(recorder.stop(), recordedToneName)); recording = false
                                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                        recording = recorder.start()
                                    } else {
                                        runCatching { permission.launch(Manifest.permission.RECORD_AUDIO) }
                                    }
                                },
                                modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = NrlOrange),
                                enabled = recording || !state.isTransmitting,
                            ) {
                                Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic, null)
                                Text(if (recording) String.format(Locale.US, stringResource(R.string.s_e24b02bdfc96bdf3), recordingSeconds) else recordedToneName)
                            }
                            Button(onClick = { runCatching { importer.launch("audio/*") } }, modifier = Modifier.weight(1f), enabled = !recording && !state.isTransmitting, colors = ButtonDefaults.buttonColors(containerColor = com.nrlptt.pttapp.ui.theme.NrlElevated, contentColor = NrlBlue)) {
                                Icon(Icons.Rounded.FileUpload, null); Text(stringResource(R.string.s_6edf570aa51b0a9e))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        state.tailTones.forEach { clip ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(clip.name, fontSize = 17.sp)
                                    Text(toneSubtitle(clip), color = NrlSecondary, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 2)
                                }
                                IconButton(onClick = { dispatch(AppAction.PlayTailTone(clip)) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.s_7f0a0fda741c6220), tint = NrlBlue) }
                                Box {
                                    IconButton(onClick = { menuFor = clip.id }) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.s_adaae172779b2f3c)) }
                                    DropdownMenu(expanded = menuFor == clip.id, onDismissRequest = { menuFor = null }) {
                                        DropdownMenuItem(text = { Text(if (clip.kind == TailToneKind.AUDIO) stringResource(R.string.s_724476c4dd66de67) else stringResource(R.string.s_051836569928a9f9)) }, onClick = { editing = clip; menuFor = null })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.s_eaea465bae5064a8, clip.name)) }, onClick = { dispatch(AppAction.ShareTailTone(clip)); menuFor = null })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.s_2f9daa828907b93f), color = Color.Red) }, onClick = { deleting = clip; menuFor = null })
                                    }
                                }
                            }
                        }
                    }
                }
            }
            items(NetworkMode.entries) { network ->
                val selection = state.tailToneSelections[network] ?: com.nrlptt.pttapp.model.TailToneSelectionState()
                var picker by remember { mutableStateOf(false) }
                val selectedName = state.tailTones.firstOrNull { it.id == selection.selectedClipId }?.name ?: stringResource(R.string.s_5de6bdbea41feeb8)
                NrlCard {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (network == NetworkMode.NRL) Icons.Rounded.Headphones else Icons.Rounded.Radio, null,
                                tint = when (network) { NetworkMode.NRL -> NrlBlue; NetworkMode.DMR -> NrlOrange; NetworkMode.FMO -> NrlTeal })
                            Spacer(Modifier.width(10.dp))
                            Text(network.label, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Switch(checked = selection.enabled, onCheckedChange = { dispatch(AppAction.SetTailToneEnabled(network, it)) })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.s_198fa11ff56997b2), color = NrlSecondary, modifier = Modifier.weight(1f))
                            Box {
                                Row(Modifier.clickable { picker = true }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(selectedName, color = NrlBlue); Icon(Icons.Rounded.ArrowDropDown, null, tint = NrlBlue)
                                }
                                DropdownMenu(expanded = picker, onDismissRequest = { picker = false }) {
                                    state.tailTones.forEach { clip ->
                                        DropdownMenuItem(text = { Text(clip.name) }, onClick = { dispatch(AppAction.SelectTailTone(network, clip.id)); picker = false })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { clip ->
        ToneEditorDialog(clip, { editing = null }, state.mdcIdentity.takeIf { clip.id == "mdc-1234" && it.matches(Regex("[0-9A-Fa-f]{4}")) }) { updated ->
            runCatching {
                if (updated.kind == TailToneKind.AUDIO) {
                    clip.copy(name = updated.name)
                } else {
                    val generated = when (updated.kind) {
                        TailToneKind.MDC -> TailToneClip.mdc(updated.value, updated.name)
                        TailToneKind.DTMF -> TailToneClip.dtmf(updated.name, updated.value)
                        TailToneKind.CW -> TailToneClip.cw(updated.name, updated.value, updated.wordsPerMinute, updated.frequencyHz)
                        TailToneKind.AUDIO -> error("Unreachable")
                    }
                    if (clip.id.isNotEmpty()) generated.copy(id = clip.id) else generated
                }
            }.onSuccess { dispatch(AppAction.AddTailTone(it)); editing = null }
        }
    }
    deleting?.let { clip ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.s_d3ab8c074a5db2ac)) },
            text = { Text(stringResource(R.string.s_fbc8d3c729b8ebc3, clip.name)) },
            confirmButton = { TextButton(onClick = { dispatch(AppAction.DeleteTailTone(clip.id)); deleting = null }) { Text(stringResource(R.string.s_2f9daa828907b93f), color = Color.Red) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
        )
    }
}

@Composable
private fun ToneAddButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier, colors = ButtonDefaults.buttonColors(containerColor = com.nrlptt.pttapp.ui.theme.NrlElevated, contentColor = NrlBlue), contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) {
        Icon(Icons.Rounded.AddCircle, null, modifier = Modifier.size(16.dp)); Text(label, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun toneSubtitle(clip: TailToneClip): String {
    val duration = stringResource(R.string.s_dc55073c74046a4d, clip.durationSeconds)
    return when (clip.kind) {
        TailToneKind.MDC, TailToneKind.DTMF -> "${clip.value} · $duration"
        TailToneKind.CW -> "${clip.value} · ${clip.wordsPerMinute} WPM · ${clip.frequencyHz} Hz · $duration"
        TailToneKind.AUDIO -> "PCM 16kHz · $duration"
    }
}

@Composable
private fun ToneEditorDialog(initial: TailToneClip, onDismiss: () -> Unit, loginMdcId: String? = null, onSave: (TailToneClip) -> Unit) {
    var name by remember(initial.id, initial.kind) { mutableStateOf(initial.name) }
    var value by remember(initial.id, initial.kind) { mutableStateOf(initial.value) }
    var wpm by remember(initial.id, initial.kind) { mutableStateOf(initial.wordsPerMinute.toFloat().coerceIn(5f, 30f)) }
    var frequency by remember(initial.id, initial.kind) { mutableStateOf(initial.frequencyHz.toFloat().coerceIn(400f, 1200f)) }
    val builtIn = TailToneClip.builtins().any { it.id == initial.id }
    val valid = when (initial.kind) {
        TailToneKind.MDC -> value.matches(Regex("[0-9A-F]{4}"))
        TailToneKind.DTMF -> value.isNotBlank() && value.all { it in "0123456789ABCD*#" }
        TailToneKind.CW -> value.isNotBlank() && value.all { it == ' ' || ToneGenerator.pattern(it) != null }
        TailToneKind.AUDIO -> name.isNotBlank()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (initial.kind) { TailToneKind.MDC -> "MDC1200"; TailToneKind.DTMF -> "DTMF"; TailToneKind.CW -> stringResource(R.string.s_b4e1842b17012155); TailToneKind.AUDIO -> stringResource(R.string.s_10277c8b3fba638f) }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!builtIn) OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.s_5ac095de6f61731d)) }, singleLine = true)
                if (initial.kind != TailToneKind.AUDIO) {
                    OutlinedTextField(
                        value = value, onValueChange = {
                            value = when (initial.kind) {
                                TailToneKind.MDC -> it.uppercase().filter { char -> char in "0123456789ABCDEF" }.take(4)
                                TailToneKind.DTMF -> it.uppercase().filter { char -> char in "0123456789ABCD*#" }.take(32)
                                else -> it.uppercase().take(60)
                            }
                        },
                        label = { Text(when (initial.kind) { TailToneKind.MDC -> stringResource(R.string.s_212ab39e8914b93a); TailToneKind.DTMF -> stringResource(R.string.s_5547551f7dd8cfdc); else -> stringResource(R.string.s_48b068373f334e9b) }) },
                    )
                }
                if (initial.kind == TailToneKind.CW) {
                    Text(value.take(24).map { ToneGenerator.pattern(it) ?: if (it == ' ') "␣" else "?" }.joinToString("  "), color = NrlOrange, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.s_884089a683b936a4, wpm.toInt()))
                    Slider(value = wpm, onValueChange = { wpm = it }, valueRange = 5f..30f)
                    Text(stringResource(R.string.s_b37aff82b10f4e3d, frequency.toInt()))
                    Slider(value = frequency, onValueChange = { frequency = it }, valueRange = 400f..1200f)
                }
                if (loginMdcId != null) TextButton(onClick = { onSave(TailToneClip.mdc(loginMdcId, initial.name).copy(id = initial.id)) }) {
                    Text(stringResource(R.string.s_9fb32c0cbdc4f506))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val generatedName = name.ifBlank { when (initial.kind) { TailToneKind.MDC -> "MDC1200"; TailToneKind.DTMF -> "DTMF"; else -> "CW" } }
                onSave(initial.copy(name = generatedName, value = value, wordsPerMinute = wpm.toInt(), frequencyHz = frequency.toInt()))
            }, enabled = valid) { Text(stringResource(R.string.s_a3030bf8f16dc63c)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}
