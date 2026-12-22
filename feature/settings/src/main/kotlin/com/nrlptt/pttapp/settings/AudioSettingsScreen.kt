package com.nrlptt.pttapp.settings

import com.nrlptt.pttapp.feature.settings.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    microphoneVolume: Float = 1f,
    onMicrophoneVolumeChange: (Float) -> Unit = {},
    onBack: () -> Unit = {},
) {
    var revision by remember { mutableIntStateOf(0) }
    var systemVolume by remember { mutableFloatStateOf(volume.fraction) }
    var micVolume by remember { mutableFloatStateOf(microphoneVolume.coerceIn(0f, 2f)) }

    LaunchedEffect(microphoneVolume) {
        micVolume = microphoneVolume.coerceIn(0f, 2f)
    }

    LaunchedEffect(Unit) {
        routes.refresh()
        systemVolume = volume.fraction
        revision++
    }
    DisposableEffect(routes) {
        val handle = routes.registerDeviceCallback {
            routes.refresh()
            systemVolume = volume.fraction
            revision++
        }
        onDispose { handle.close() }
    }

    val colors = MaterialTheme.colorScheme
    // Read revision so state updates trigger recomposition
    val rev = revision
    val availableDevices = remember(rev) { routes.availableRoutes() }
    val selectedMode = remember(rev) { routes.selectedMode }
    val activeRoute = remember(rev) { routes.activeRoute }
    val currentBluetoothMode = remember(rev) { settings.bluetoothMode() }
    val connectedBtModes = remember(rev) { routes.connectedBluetoothModes() }

    Scaffold(
        modifier = modifier,
        containerColor = colors.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.s_7dfb427ea5ffd229), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.s_df53bb702b615c68))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = colors.background),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Current output route status card (matches iOS currentRouteCard)
            item {
                AudioSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(colors.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = routeIcon(activeRoute.type),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = routes.activeDisplayName(),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = routes.activeBadge(),
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                routes.refresh()
                                systemVolume = volume.fraction
                                revision++
                            },
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = colors.primary)
                        }
                    }
                }
            }

            // 2. Output mode segmented selector (matches iOS routeSelectionCard: 自动 / 听筒 / 扬声器)
            item {
                AudioSectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "输出方式",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        SegmentedSelector(
                            options = listOf(
                                AudioOutputRoute.AUTOMATIC to stringResource(R.string.s_7eb336e42cb5076b),
                                AudioOutputRoute.RECEIVER to stringResource(R.string.s_191e5a44704c3464),
                                AudioOutputRoute.SPEAKER to stringResource(R.string.s_9decbf71e41ef0f5),
                            ),
                            selected = selectedMode,
                            onSelect = { mode ->
                                routes.select(mode)
                                systemVolume = volume.fraction
                                revision++
                            },
                        )
                        Text(
                            text = "自动模式优先使用已连接的蓝牙或有线耳机；未连接外设时默认使用扬声器，避免声音过小或无声。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }

            // 3. Bluetooth protocol card (Android supports AUTO / HFP / A2DP / LE Audio / Hearing Aid)
            item {
                AudioSectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.BluetoothAudio, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = stringResource(R.string.s_14dfd9f9e3391d51),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = routes.currentProtocol(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (connectedBtModes.isNotEmpty()) colors.primary else colors.onSurfaceVariant,
                            )
                        }
                        val btProtocols = buildList {
                            add(BluetoothAudioMode.AUTO to "自动")
                            add(BluetoothAudioMode.HFP to "HFP")
                            add(BluetoothAudioMode.A2DP to "A2DP")
                            add(BluetoothAudioMode.BLE_AUDIO to "LE Audio")
                            if (BluetoothAudioMode.HEARING_AID in connectedBtModes || currentBluetoothMode == BluetoothAudioMode.HEARING_AID) {
                                add(BluetoothAudioMode.HEARING_AID to "助听器")
                            }
                        }
                        BluetoothProtocolSelector(
                            options = btProtocols,
                            selected = currentBluetoothMode,
                            connectedModes = connectedBtModes,
                            onSelect = { mode ->
                                routes.applyBluetoothMode(mode)
                                systemVolume = volume.fraction
                                revision++
                            },
                        )
                        Text(
                            text = when (currentBluetoothMode) {
                                BluetoothAudioMode.AUTO -> "自动优先选择 LE Audio → HFP → A2DP，兼顾蓝牙麦克风与音质。"
                                BluetoothAudioMode.HFP -> "HFP (SCO) 通话协议：支持蓝牙耳机麦克风双向对讲。"
                                BluetoothAudioMode.A2DP -> "A2DP 媒体协议：高音质纯音频输出（使用手机麦克风发射）。"
                                BluetoothAudioMode.BLE_AUDIO -> "LE Audio (LC3) 新一代低功耗蓝牙音频：低延迟、高音质且支持双向语音。"
                                BluetoothAudioMode.HEARING_AID -> "ASHA / LE 蓝牙助听器协议：直接路由至已配对助听器。"
                            },
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }

            // 4. System volume & microphone volume card (matches iOS volumeCard)
            item {
                val micTint = Color(0xFFFF9500)
                AudioSectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.s_191930a7367c43f3),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${(systemVolume * 100).toInt()}%",
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            Slider(
                                value = systemVolume,
                                onValueChange = {
                                    systemVolume = it
                                    volume.volume = (it * volume.maxVolume).toInt()
                                },
                            )
                        }
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Mic, null, tint = micTint, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.microphone_volume),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${(micVolume * 100).toInt()}%",
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = colors.onSurfaceVariant,
                                )
                                if (kotlin.math.abs(micVolume - 1f) >= 0.01f) {
                                    TextButton(
                                        onClick = {
                                            micVolume = 1f
                                            onMicrophoneVolumeChange(1f)
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    ) {
                                        Text("100%", fontSize = 12.sp)
                                    }
                                }
                            }
                            Slider(
                                value = micVolume,
                                onValueChange = {
                                    micVolume = it
                                    onMicrophoneVolumeChange(it)
                                },
                                valueRange = 0f..2f,
                                colors = SliderDefaults.colors(
                                    thumbColor = micTint,
                                    activeTrackColor = micTint,
                                ),
                            )
                            Text(
                                text = stringResource(R.string.microphone_volume_hint),
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 5. Background silent keep-alive card (matches iOS backgroundKeepAliveCard)
            item {
                AudioSectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.s_56538f9fbd987705),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = settings.isKeepAliveEnabled(),
                                onCheckedChange = {
                                    settings.setKeepAliveEnabled(it)
                                    revision++
                                },
                            )
                        }
                        Text(
                            text = "开启后持续维持音频链路与后台静音保活；关闭后无语音 10 秒自动释放音频/蓝牙通道，有语音时再自动重新打开。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }

            // 6. Audio mixer card (matches iOS mixerCard)
            item {
                AudioSectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Tune, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.s_55a89f84e8408c21),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    AudioSource.entries.forEach {
                                        mixer.setGain(1f, it)
                                        mixer.setMuted(false, it)
                                    }
                                    revision++
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(stringResource(R.string.s_0737939907dc3437), fontSize = 12.sp)
                            }
                        }
                        Text(
                            text = "可调范围 10%–200%，100% 为原始音量；设置会自动保存。",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                        )
                        AudioSource.entries.forEachIndexed { index, source ->
                            if (index > 0) HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                            val gain = mixer.gain(source)
                            val muted = mixer.isMuted(source)
                            val (label, icon, tint) = when (source) {
                                AudioSource.NRL -> Triple("NRL", Icons.Rounded.GraphicEq, Color(0xFF0A84FF))
                                AudioSource.DMR -> Triple("DMR", Icons.Rounded.Radio, Color(0xFFAF52DE))
                                AudioSource.FMO -> Triple("FMO", Icons.Rounded.SettingsInputAntenna, Color(0xFF30B0C7))
                                AudioSource.RECORD -> Triple(stringResource(R.string.s_8cec32705d612378), Icons.Rounded.PlayCircle, Color(0xFFE91E63))
                            }
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(icon, null, tint = if (muted) colors.onSurfaceVariant else tint, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = label,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (muted) colors.onSurfaceVariant else colors.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = if (muted) "静音" else "${(gain * 100).toInt()}%",
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = colors.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = !muted,
                                        onCheckedChange = {
                                            mixer.setMuted(!it, source)
                                            revision++
                                        },
                                    )
                                }
                                Slider(
                                    value = gain,
                                    enabled = !muted,
                                    onValueChange = {
                                        mixer.setGain(it, source)
                                        revision++
                                    },
                                    valueRange = 0.1f..2f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = tint,
                                        activeTrackColor = tint,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            // 7. Detected output devices card (tap to switch directly)
            item {
                AudioSectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.s_277baf810536dbd7),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        if (availableDevices.isEmpty()) {
                            Text("未检测到可用输出设备", fontSize = 12.sp, color = colors.onSurfaceVariant)
                        } else {
                            availableDevices.forEachIndexed { idx, device ->
                                if (idx > 0) HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                                val isActive = activeRoute.type == device.type && (activeRoute.deviceId == null || activeRoute.deviceId == device.deviceId)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            val id = device.deviceId
                                            if (id != null) routes.selectDevice(id) else routes.select(device.type)
                                            systemVolume = volume.fraction
                                            revision++
                                        }
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = routeIcon(device.type),
                                        contentDescription = null,
                                        tint = if (isActive) colors.primary else colors.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = device.name,
                                            fontSize = 14.sp,
                                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = routeSubtitle(device.type),
                                            fontSize = 11.sp,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    if (isActive) {
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = "当前使用",
                                            tint = colors.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun AudioSectionCard(content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.6f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
    ) {
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun <T> SegmentedSelector(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceVariant)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) colors.surface else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BluetoothProtocolSelector(
    options: List<Pair<BluetoothAudioMode, String>>,
    selected: BluetoothAudioMode,
    connectedModes: Set<BluetoothAudioMode>,
    onSelect: (BluetoothAudioMode) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceVariant)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (mode, label) ->
            val isSelected = mode == selected
            val isConnected = mode in connectedModes
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) colors.surface else Color.Transparent)
                    .clickable { onSelect(mode) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isConnected) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF34C759)),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun routeIcon(type: AudioOutputRoute): ImageVector = when (type) {
    AudioOutputRoute.SPEAKER -> Icons.AutoMirrored.Rounded.VolumeUp
    AudioOutputRoute.RECEIVER -> Icons.Rounded.Hearing
    AudioOutputRoute.WIRED_HEADSET -> Icons.Rounded.Headphones
    AudioOutputRoute.BLUETOOTH_HFP,
    AudioOutputRoute.BLUETOOTH_A2DP,
    AudioOutputRoute.BLUETOOTH_BLE_AUDIO,
    AudioOutputRoute.BLUETOOTH_HEARING_AID -> Icons.Rounded.BluetoothAudio
    AudioOutputRoute.AUTOMATIC -> Icons.AutoMirrored.Rounded.VolumeUp
}

private fun routeSubtitle(type: AudioOutputRoute): String = when (type) {
    AudioOutputRoute.SPEAKER -> "内置扬声器"
    AudioOutputRoute.RECEIVER -> "内置听筒"
    AudioOutputRoute.WIRED_HEADSET -> "有线 / USB 音频设备"
    AudioOutputRoute.BLUETOOTH_HFP -> "蓝牙免提通话协议 (HFP / SCO)"
    AudioOutputRoute.BLUETOOTH_A2DP -> "蓝牙高质量媒体协议 (A2DP)"
    AudioOutputRoute.BLUETOOTH_BLE_AUDIO -> "低功耗蓝牙音频 (LE Audio / LC3)"
    AudioOutputRoute.BLUETOOTH_HEARING_AID -> "蓝牙助听器协议 (ASHA)"
    AudioOutputRoute.AUTOMATIC -> "系统自动路由"
}
