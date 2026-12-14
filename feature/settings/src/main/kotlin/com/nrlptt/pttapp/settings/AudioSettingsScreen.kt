package com.nrlptt.pttapp.settings

import com.nrlptt.pttapp.feature.settings.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nrlptt.pttapp.audio.AudioOutputRoute
import com.nrlptt.pttapp.audio.AudioPlaybackSettings
import com.nrlptt.pttapp.audio.AudioRouteController
import com.nrlptt.pttapp.audio.AudioSource
import com.nrlptt.pttapp.audio.BluetoothAudioMode
import com.nrlptt.pttapp.audio.SystemVolumeController
import com.nrlptt.pttapp.audio.UnifiedAudioMixer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioSettingsScreen(
    mixer: UnifiedAudioMixer,
    routes: AudioRouteController,
    volume: SystemVolumeController,
    settings: AudioPlaybackSettings,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    var revision by remember { mutableIntStateOf(0) }
    var systemVolume by remember { mutableFloatStateOf(volume.fraction) }
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.s_7dfb427ea5ffd229)) }, navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.s_df53bb702b615c68)) } }) },
    ) { padding ->
        val revisionValue = revision
        remember(revisionValue) { routes.selectedRoute }
        LazyColumn(
            modifier = Modifier.padding(padding).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.s_191930a7367c43f3), modifier = Modifier.weight(1f))
                    Text("${(systemVolume * 100).toInt()}%")
                }
                Slider(value = systemVolume, onValueChange = {
                    systemVolume = it
                    volume.volume = (it * volume.maxVolume).toInt()
                })
            }
            item {
                Text(stringResource(R.string.s_20bf402e4f5473cf), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.s_e4f79903767acc4c, routes.currentProtocol()))
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AudioOutputRoute.AUTOMATIC to stringResource(R.string.s_7eb336e42cb5076b),
                        AudioOutputRoute.RECEIVER to stringResource(R.string.s_191e5a44704c3464),
                        AudioOutputRoute.SPEAKER to stringResource(R.string.s_9decbf71e41ef0f5),
                        AudioOutputRoute.BLUETOOTH_HFP to stringResource(R.string.s_2f3e745103d1f655),
                        AudioOutputRoute.BLUETOOTH_A2DP to stringResource(R.string.s_b0ca5f9591312c27),
                    ).forEach { (route, name) ->
                        FilterChip(
                            selected = routes.selectedRoute.type == route,
                            onClick = { routes.select(route); revision++ },
                            label = { Text(name) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            item {
                Text(stringResource(R.string.s_14dfd9f9e3391d51), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BluetoothAudioMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.bluetoothMode() == mode,
                            onClick = { settings.setBluetoothMode(mode); revision++ },
                            label = { Text(if (mode == BluetoothAudioMode.HFP) stringResource(R.string.s_4fc33334f6b82402) else stringResource(R.string.s_c11cb435a0b3c24e)) },
                        )
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.s_56538f9fbd987705), modifier = Modifier.weight(1f))
                    Switch(checked = settings.isKeepAliveEnabled(), onCheckedChange = {
                        settings.setKeepAliveEnabled(it)
                        revision++
                    })
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.s_55a89f84e8408c21), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        AudioSource.entries.forEach { mixer.setGain(1f, it) }
                        revision++
                    }) { Text(stringResource(R.string.s_0737939907dc3437)) }
                }
            }
            AudioSource.entries.forEach { source ->
                item(key = source) {
                    val gain = mixer.gain(source)
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                when (source) {
                                    AudioSource.NRL -> "NRL"
                                    AudioSource.DMR -> "DMR"
                                    AudioSource.FMO -> "FMO"
                                    AudioSource.RECORD -> stringResource(R.string.s_8cec32705d612378)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Text("${(gain * 100).toInt()}%")
                            Switch(checked = !mixer.isMuted(source), onCheckedChange = {
                                mixer.setMuted(!it, source)
                                revision++
                            })
                        }
                        Slider(
                            value = gain,
                            onValueChange = { mixer.setGain(it, source); revision++ },
                            valueRange = 0.1f..2f,
                        )
                    }
                }
            }
            item {
                Text(stringResource(R.string.s_277baf810536dbd7), style = MaterialTheme.typography.titleMedium)
                Column {
                    routes.availableRoutes().forEach { route -> Text("${route.name} · ${route.type}") }
                }
            }
        }
    }
}
