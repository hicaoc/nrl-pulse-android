package com.nrlptt.pttapp.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nrlptt.pttapp.R
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.PttDevice
import com.nrlptt.pttapp.model.PttGroup
import com.nrlptt.pttapp.network.local.NrlLocalDevice
import com.nrlptt.pttapp.ui.components.NrlCard
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlGreen
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlTeal

enum class DeviceListScope { MY_DEVICES, ALL_DEVICES }

@Composable
fun DeviceManagementScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(tab == 0, { tab = 0 }, label = { Text("我的设备") })
            if (state.isAdmin) FilterChip(tab == 1, { tab = 1 }, label = { Text("全部设备") })
            FilterChip(tab == 2, { tab = 2 }, label = { Text("局域网设备") })
        }
        when (tab) {
            0 -> NrlDeviceListScreen(state, DeviceListScope.MY_DEVICES, dispatch)
            1 -> NrlDeviceListScreen(state, DeviceListScope.ALL_DEVICES, dispatch)
            else -> LocalDevicesScreen(state, dispatch)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NrlDeviceListScreen(state: AppUiState, scope: DeviceListScope, dispatch: (AppAction) -> Unit) {
    var query by remember { mutableStateOf("") }
    var filterMode by remember { mutableIntStateOf(0) } // 0: 全部, 1: 在线, 2: 离线
    var editing by remember { mutableStateOf<PttDevice?>(null) }
    var switchingGroup by remember { mutableStateOf<PttDevice?>(null) }
    var atDevice by remember { mutableStateOf<PttDevice?>(null) }
    var deleting by remember { mutableStateOf<PttDevice?>(null) }

    val refreshAction = if (scope == DeviceListScope.MY_DEVICES) AppAction.RefreshMyDevices else AppAction.RefreshAllDevices
    LaunchedEffect(scope) { dispatch(refreshAction) }

    val rawDevices = if (scope == DeviceListScope.MY_DEVICES) state.myDevices else state.allDevices
    val onlineCount = rawDevices.count { it.isOnline }
    val trimmed = query.trim()
    val devices = remember(rawDevices, filterMode, trimmed) {
        rawDevices.filter { dev ->
            val statusOk = when (filterMode) {
                1 -> dev.isOnline
                2 -> !dev.isOnline
                else -> true
            }
            val queryOk = trimmed.isEmpty() ||
                "${dev.callsign}-${dev.ssid}".contains(trimmed, true) ||
                dev.name.contains(trimmed, true) ||
                dev.model.contains(trimmed, true) ||
                dev.qth.contains(trimmed, true)
            statusOk && queryOk
        }.sortedWith(compareByDescending<PttDevice> { it.isOnline }.thenBy { it.callsign }.thenBy { it.ssid })
    }

    PullToRefreshBox(
        isRefreshing = state.isLoadingDevices,
        onRefresh = { dispatch(refreshAction) },
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("搜索呼号、SSID、名称或位置...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, null) }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
                IconButton(onClick = { dispatch(refreshAction) }) {
                    Icon(Icons.Rounded.Refresh, stringResource(R.string.s_3e73fa60b9ec5ecd))
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(filterMode == 0, { filterMode = 0 }, label = { Text("全部 (${rawDevices.size})") })
                FilterChip(filterMode == 1, { filterMode = 1 }, label = { Text("在线 ($onlineCount)") })
                FilterChip(filterMode == 2, { filterMode = 2 }, label = { Text("离线 (${rawDevices.size - onlineCount})") })
            }
            if (state.isLoadingDevices) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
            if (!state.isLoggedIn) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("请先登录 NRL 账号后管理设备", color = NrlSecondary)
                }
            } else if (devices.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (trimmed.isNotEmpty()) "未找到匹配的设备" else "暂无设备", color = NrlSecondary)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(devices.distinctBy { "${it.id}-${it.callsign}-${it.ssid}" }, key = { "${it.id}-${it.callsign}-${it.ssid}" }) { device ->
                        val identity = "${device.callsign}-${device.ssid}"
                        val groupName = state.groups.firstOrNull { it.id == device.groupId }?.name
                        NrlCard {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(9.dp).clip(CircleShape)
                                            .background(if (device.isOnline) NrlGreen else NrlSecondary.copy(alpha = 0.45f)),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(identity, fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = FontFamily.Monospace)
                                            if (device.name.isNotBlank()) {
                                                Text(device.name, fontSize = 13.sp, color = NrlSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        val meta = listOfNotNull(
                                            device.model.takeIf(String::isNotBlank),
                                            device.qth.takeIf(String::isNotBlank),
                                            device.dmrId.takeIf { it.isNotBlank() && it != "0" }?.let { "DMR $it" },
                                        ).joinToString(" · ")
                                        if (meta.isNotBlank()) Text(meta, fontSize = 11.sp, color = NrlSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (device.groupId > 0) {
                                        Text(
                                            groupName?.let { "$it (#${device.groupId})" } ?: "群组 #${device.groupId}",
                                            fontSize = 11.sp,
                                            color = NrlBlue,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(NrlBlue.copy(alpha = 0.1f))
                                                .clickable { switchingGroup = device }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FilterChip(
                                        selected = device.muteReceive,
                                        onClick = {
                                            dispatch(AppAction.SetDeviceMute(device, device.groupId.takeIf { it > 0 } ?: (state.currentGroup?.id ?: 0), true, !device.muteReceive))
                                            dispatch(refreshAction)
                                        },
                                        label = { Text(if (device.muteReceive) "已禁收" else "允许接收", fontSize = 11.sp) },
                                    )
                                    FilterChip(
                                        selected = device.muteTransmit,
                                        onClick = {
                                            dispatch(AppAction.SetDeviceMute(device, device.groupId.takeIf { it > 0 } ?: (state.currentGroup?.id ?: 0), false, !device.muteTransmit))
                                            dispatch(refreshAction)
                                        },
                                        label = { Text(if (device.muteTransmit) "已禁发" else "允许发射", fontSize = 11.sp) },
                                    )
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = { switchingGroup = device }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.SwapHoriz, "切换群组", tint = NrlBlue, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { editing = device }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.Edit, "编辑", tint = NrlTeal, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { atDevice = device }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.Terminal, "AT", tint = NrlOrange, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { deleting = device }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.Delete, "删除", tint = NrlRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                                state.deviceAtReplies[identity]?.takeIf(String::isNotBlank)?.let { reply ->
                                    Text(reply, fontSize = 11.sp, color = NrlSecondary, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { device ->
        DeviceEditDialog(device, { editing = null }) { action ->
            dispatch(action)
            dispatch(refreshAction)
            editing = null
        }
    }
    switchingGroup?.let { device ->
        DeviceGroupSwitchDialog(
            device = device,
            groups = state.groups,
            onDismiss = { switchingGroup = null },
            onSelect = { group ->
                dispatch(AppAction.JoinDeviceToGroup(device, group))
                dispatch(refreshAction)
                switchingGroup = null
            },
        )
    }
    deleting?.let { device ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.s_2f9daa828907b93f)) },
            text = { Text("确定删除设备 ${device.callsign}-${device.ssid}${device.name.takeIf(String::isNotBlank)?.let { " ($it)" }.orEmpty()}？") },
            confirmButton = {
                Button(onClick = {
                    dispatch(AppAction.DeleteDevice(device))
                    dispatch(refreshAction)
                    deleting = null
                }) { Text(stringResource(R.string.s_2f9daa828907b93f)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
        )
    }
    atDevice?.let { device ->
        val id = "${device.callsign}-${device.ssid}"
        AtConsoleDialog(
            title = "$id · AT 指令",
            reply = state.deviceAtReplies[id].orEmpty(),
            history = state.deviceAtHistories[id].orEmpty(),
            ownDevice = state.myDevices.any { it.callsign == device.callsign && it.ssid == device.ssid },
            onDismiss = { atDevice = null },
            onSend = { dispatch(AppAction.SendDeviceAt(device, it)) },
        )
    }
}

@Composable
private fun DeviceGroupSwitchDialog(
    device: PttDevice,
    groups: List<PttGroup>,
    onDismiss: () -> Unit,
    onSelect: (PttGroup) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(groups, query) {
        val sorted = groups.sortedBy { it.id }
        val q = query.trim()
        if (q.isEmpty()) sorted else sorted.filter { it.name.contains(q, true) || it.id.toString().contains(q) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("为 ${device.callsign}-${device.ssid} 切换群组") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索房间名称或编号...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(filtered.distinctBy { it.id }, key = { it.id }) { group ->
                        val isCurrent = group.id == device.groupId
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isCurrent) NrlBlue.copy(alpha = 0.12f) else Color.Transparent)
                                .clickable { onSelect(group) }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Groups, null, tint = groupColor(group), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("${group.name} (#${group.id})", modifier = Modifier.weight(1f), fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal)
                            if (isCurrent) Text("当前", color = NrlBlue, fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}

@Composable
private fun DeviceEditDialog(device: PttDevice, onDismiss: () -> Unit, onSave: (AppAction.UpdateDevice) -> Unit) {
    var name by remember { mutableStateOf(device.name) }
    var qth by remember { mutableStateOf(device.qth) }
    var dmr by remember { mutableStateOf(device.dmrId) }
    var priority by remember { mutableStateOf(device.priority.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑 ${device.callsign}-${device.ssid}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.s_c2b85176ed3ac81e)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(qth, { qth = it }, label = { Text(stringResource(R.string.generic_qth)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(dmr, { dmr = it.filter(Char::isDigit) }, label = { Text("DMR ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(priority, { priority = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.generic_priority)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = { onSave(AppAction.UpdateDevice(device, name, qth, dmr, priority.toIntOrNull() ?: 0)) }) { Text(stringResource(R.string.s_a3030bf8f16dc63c)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}

@Composable
fun LocalDevicesScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var atDevice by remember { mutableStateOf<NrlLocalDevice?>(null) }
    LaunchedEffect(Unit) { dispatch(AppAction.RefreshLocalDevices) }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("局域网 NRL 设备", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text("自动通过 mDNS 发现设备，也可手工添加 IP/端口", fontSize = 11.sp, color = NrlSecondary)
            }
            IconButton(onClick = { dispatch(AppAction.RefreshLocalDevices) }) {
                Icon(Icons.Rounded.Refresh, "重新扫描", tint = NrlBlue)
            }
            IconButton(onClick = { adding = true }) {
                Icon(Icons.Rounded.Add, stringResource(R.string.add_manual_device), tint = NrlBlue)
            }
        }
        if (state.localDevices.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Router, null, tint = NrlSecondary.copy(alpha = 0.5f), modifier = Modifier.size(44.dp))
                    Text("暂未发现局域网设备", color = NrlSecondary, fontWeight = FontWeight.Medium)
                    Text("请确认手机与 NRL 盒子处于同一局域网，或点击右上角 + 手工添加", color = NrlSecondary, fontSize = 12.sp)
                    OutlinedButton(onClick = { adding = true }) { Text("手工添加设备") }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.localDevices.distinctBy { it.id }, key = { it.id }) { device ->
                    NrlCard {
                        Row(
                            Modifier.fillMaxWidth().clickable { atDevice = device }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Router, null, tint = NrlTeal, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(device.displayName, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Text("${device.host}:${device.port} · ${device.version.ifBlank { "NRL" }}", color = NrlSecondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                state.localAtReplies[device.id]?.takeIf(String::isNotBlank)?.let {
                                    Text(it, color = NrlSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Text(
                                device.transport.name,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NrlTeal,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(NrlTeal.copy(alpha = 0.12f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    if (adding) {
        var host by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("80") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.add_manual_device)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(host, { host = it.trim() }, label = { Text(stringResource(R.string.generic_manual_host)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, label = { Text(stringResource(R.string.s_e71ac32b544b0ebf)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(enabled = host.isNotBlank(), onClick = { dispatch(AppAction.AddLocalDevice(host, port.toIntOrNull() ?: 80)); adding = false }) {
                    Text(stringResource(R.string.s_a3030bf8f16dc63c))
                }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
        )
    }
    atDevice?.let { device ->
        AtConsoleDialog(device.displayName, state.localAtReplies[device.id].orEmpty(), emptyList(), true, { atDevice = null }) {
            dispatch(AppAction.SendLocalAt(device, it))
        }
    }
}

@Composable
fun ProfileScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var callsign by remember(state.callsign) { mutableStateOf(state.callsign) }
    var ssid by remember(state.ssid) { mutableStateOf(state.ssid.toString()) }
    var dmr by remember(state.dmrIdentity) { mutableStateOf(state.dmrIdentity) }
    var mdc by remember(state.mdcIdentity) { mutableStateOf(state.mdcIdentity) }
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSection("电台与身份信息") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(callsign, { callsign = it.uppercase() }, label = { Text(stringResource(R.string.s_139323f61009f630)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ssid, { ssid = it.filter(Char::isDigit).take(3) }, label = { Text(stringResource(R.string.generic_ssid)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(dmr, { dmr = it.filter(Char::isDigit).take(8) }, label = { Text("DMR ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(mdc, { mdc = it.uppercase().take(8) }, label = { Text(stringResource(R.string.generic_mdc_id)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(onClick = { dispatch(AppAction.UpdateProfile(callsign, ssid.toIntOrNull() ?: 115, dmr, mdc)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.s_a3030bf8f16dc63c))
                }
            }
        }
        SettingsSection("修改密码") {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(oldPassword, { oldPassword = it }, label = { Text(stringResource(R.string.old_password)) }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(newPassword, { newPassword = it }, label = { Text(stringResource(R.string.new_password)) }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(
                    enabled = newPassword.length >= 6,
                    onClick = { dispatch(AppAction.ChangeProfilePassword(oldPassword, newPassword)); oldPassword = ""; newPassword = "" },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.change_password)) }
            }
        }
        if (state.isLoggedIn) {
            OutlinedButton(onClick = { dispatch(AppAction.Logout) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.s_a33f3804768e68ee), color = NrlRed)
            }
        }
    }
}
