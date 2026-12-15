package com.nrlptt.pttapp.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nrlptt.pttapp.R
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.network.api.PttRegistration
import com.nrlptt.pttapp.network.api.PttServerNode
import com.nrlptt.pttapp.network.api.PttUser
import com.nrlptt.pttapp.ui.components.NrlCard
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlGreen
import com.nrlptt.pttapp.ui.theme.NrlOrange
import com.nrlptt.pttapp.ui.theme.NrlPurple
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlTeal
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AdminManagementScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(tab == 0, { tab = 0 }, label = { Text(stringResource(R.string.user_management)) })
            FilterChip(tab == 1, { tab = 1 }, label = { Text(stringResource(R.string.registration_management)) })
            FilterChip(tab == 2, { tab = 2 }, label = { Text(stringResource(R.string.node_management)) })
        }
        when (tab) {
            0 -> AdminUsersScreen(state, dispatch)
            1 -> AdminRegistrationsScreen(state, dispatch)
            else -> AdminNodesScreen(state, dispatch)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminNodesScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<PttServerNode?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<PttServerNode?>(null) }
    LaunchedEffect(Unit) { dispatch(AppAction.RefreshAdmin) }

    val trimmed = query.trim()
    val nodes = remember(state.adminNodes, trimmed) {
        if (trimmed.isEmpty()) state.adminNodes
        else state.adminNodes.filter {
            it.name.contains(trimmed, true) || it.host.contains(trimmed, true) ||
                it.raw.optString("dns_name").contains(trimmed, true) || it.raw.optString("ip_addr").contains(trimmed, true)
        }
    }

    PullToRefreshBox(isRefreshing = state.isLoadingAdmin, onRefresh = { dispatch(AppAction.RefreshAdmin) }, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("搜索节点名称、域名或 IP...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, null) } },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
                IconButton(onClick = { adding = true }) { Icon(Icons.Rounded.Add, "添加节点", tint = NrlBlue) }
                IconButton(onClick = { dispatch(AppAction.RefreshAdmin) }) { Icon(Icons.Rounded.Refresh, "刷新") }
            }
            if (state.isLoadingAdmin) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
            if (nodes.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (trimmed.isNotEmpty()) "未找到匹配的节点" else "暂无互联节点", color = NrlSecondary)
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(nodes.distinctBy { it.id }, key = { it.id }) { node ->
                        val status = node.raw.optInt("status", 1)
                        val enabled = status == 1
                        val dns = node.raw.optString("dns_name").ifBlank { node.host }
                        val ip = node.raw.optString("ip_addr")
                        val udpPort = node.raw.optString("udp_port").ifBlank { node.port.toString() }
                        val note = node.raw.optString("note")
                        NrlCard {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (enabled) NrlGreen else NrlSecondary.copy(alpha = 0.5f)))
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(node.name.ifBlank { "节点 #${node.id}" }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text(
                                            listOf(dns, ip.takeIf { it.isNotBlank() && it != dns }).filterNotNull().joinToString(" / ") + ":$udpPort",
                                            fontSize = 12.sp, color = NrlSecondary, fontFamily = FontFamily.Monospace,
                                        )
                                        if (note.isNotBlank()) Text(note, fontSize = 11.sp, color = NrlSecondary)
                                    }
                                    Text(
                                        if (enabled) "已启用" else "已禁用",
                                        fontSize = 11.sp,
                                        color = if (enabled) NrlGreen else NrlSecondary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background((if (enabled) NrlGreen else NrlSecondary).copy(alpha = 0.12f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { editing = node }) {
                                        Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("编辑")
                                    }
                                    TextButton(onClick = {
                                        dispatch(AppAction.AdminMutate("node_update", node.id, mapOf("status" to if (enabled) "2" else "1")))
                                    }) { Text(if (enabled) "禁用" else "启用") }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = { deleting = node }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.Delete, "删除", tint = NrlRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        NodeEditorDialog(
            node = editing,
            onDismiss = { adding = false; editing = null },
            onSave = { id, fields ->
                dispatch(AppAction.AdminMutate(if (id > 0) "node_update" else "node_create", id, fields))
                adding = false
                editing = null
            },
        )
    }
    deleting?.let { node ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.admin_confirm_delete)) },
            text = { Text("确定删除节点 ${node.name}？") },
            confirmButton = {
                Button(onClick = { dispatch(AppAction.AdminMutate("node_delete", node.id, emptyMap())); deleting = null }) {
                    Text(stringResource(R.string.s_2f9daa828907b93f))
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
        )
    }
}

@Composable
private fun NodeEditorDialog(node: PttServerNode?, onDismiss: () -> Unit, onSave: (Int, Map<String, String>) -> Unit) {
    var name by remember(node?.id) { mutableStateOf(node?.name.orEmpty()) }
    var dnsName by remember(node?.id) { mutableStateOf(node?.raw?.optString("dns_name")?.ifBlank { node.host }.orEmpty()) }
    var ipAddr by remember(node?.id) { mutableStateOf(node?.raw?.optString("ip_addr").orEmpty()) }
    var udpPort by remember(node?.id) { mutableStateOf(node?.raw?.optString("udp_port")?.ifBlank { node.port.toString() } ?: "60050") }
    var serverType by remember(node?.id) { mutableStateOf(node?.raw?.optInt("server_type", 1)?.toString() ?: "1") }
    var enabled by remember(node?.id) { mutableStateOf((node?.raw?.optInt("status", 1) ?: 1) == 1) }
    var note by remember(node?.id) { mutableStateOf(node?.raw?.optString("note").orEmpty()) }
    val valid = name.isNotBlank() && (dnsName.isNotBlank() || ipAddr.isNotBlank()) && (udpPort.toIntOrNull() ?: 0) in 1..65535
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (node == null) "添加节点" else "编辑节点") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("节点名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(dnsName, { dnsName = it.trim() }, label = { Text("域名 (dns_name)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ipAddr, { ipAddr = it.trim() }, label = { Text("IP 地址 (ip_addr)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(udpPort, { udpPort = it.filter(Char::isDigit).take(5) }, label = { Text("UDP 端口") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(serverType, { serverType = it.filter(Char::isDigit).take(2) }, label = { Text("服务器类型 (1=主节点/2=从节点)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("备注") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用节点", modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Button(enabled = valid, onClick = {
                onSave(
                    node?.id ?: 0,
                    mapOf(
                        "name" to name.trim(),
                        "dns_name" to dnsName.trim(),
                        "ip_addr" to ipAddr.trim(),
                        "udp_port" to udpPort.trim(),
                        "server_type" to (serverType.ifBlank { "1" }),
                        "status" to if (enabled) "1" else "2",
                        "note" to note.trim(),
                    ),
                )
            }) { Text(stringResource(R.string.s_a3030bf8f16dc63c)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminUsersScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<PttUser?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<PttUser?>(null) }
    LaunchedEffect(Unit) { dispatch(AppAction.RefreshAdmin) }

    val trimmed = query.trim()
    val users = remember(state.adminUsers, trimmed) {
        if (trimmed.isEmpty()) state.adminUsers
        else state.adminUsers.filter {
            it.callsign.contains(trimmed, true) || it.username.contains(trimmed, true) ||
                it.raw.optString("name").contains(trimmed, true) || it.raw.optString("phone").contains(trimmed, true)
        }
    }

    PullToRefreshBox(isRefreshing = state.isLoadingAdmin, onRefresh = { dispatch(AppAction.RefreshAdmin) }, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("搜索呼号、姓名或手机号...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, null) } },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
                IconButton(onClick = { adding = true }) { Icon(Icons.Rounded.Add, "添加用户", tint = NrlBlue) }
                IconButton(onClick = { dispatch(AppAction.RefreshAdmin) }) { Icon(Icons.Rounded.Refresh, "刷新") }
            }
            if (state.isLoadingAdmin) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
            if (users.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (trimmed.isNotEmpty()) "未找到匹配的用户" else "暂无用户数据", color = NrlSecondary)
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(users.distinctBy { it.id }, key = { it.id }) { user ->
                        val enabled = user.raw.optInt("status", 1) == 1
                        val roleLabel = user.raw.optJSONArray("roles")?.let { arr ->
                            (0 until arr.length()).joinToString(", ") { arr.optString(it) }
                        }?.ifBlank { null } ?: user.raw.optString("role", "user")
                        val phone = user.raw.optString("phone").ifBlank { user.username }
                        val realName = user.raw.optString("name")
                        NrlCard {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (enabled) NrlGreen else NrlSecondary.copy(alpha = 0.5f)))
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(user.callsign.ifBlank { phone }, fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = FontFamily.Monospace)
                                            if (realName.isNotBlank()) Text(realName, fontSize = 13.sp, color = NrlSecondary)
                                        }
                                        Text("$phone · 角色: $roleLabel", fontSize = 12.sp, color = NrlSecondary)
                                    }
                                    Text(
                                        if (enabled) "正常" else "禁用",
                                        fontSize = 11.sp,
                                        color = if (enabled) NrlGreen else NrlRed,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background((if (enabled) NrlGreen else NrlRed).copy(alpha = 0.12f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { editing = user }) {
                                        Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("编辑")
                                    }
                                    TextButton(onClick = {
                                        dispatch(AppAction.AdminMutate("user_update", user.id, mapOf("status" to if (enabled) "0" else "1")))
                                    }) { Text(if (enabled) "禁用" else "启用") }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = { deleting = user }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.Delete, "删除", tint = NrlRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        UserEditorDialog(
            user = editing,
            onDismiss = { adding = false; editing = null },
            onSave = { id, fields ->
                dispatch(AppAction.AdminMutate(if (id > 0) "user_update" else "user_create", id, fields))
                adding = false
                editing = null
            },
        )
    }
    deleting?.let { user ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.admin_confirm_delete)) },
            text = { Text("确定删除用户 ${user.callsign.ifBlank { user.username }}？") },
            confirmButton = {
                Button(onClick = { dispatch(AppAction.AdminMutate("user_delete", user.id, emptyMap())); deleting = null }) {
                    Text(stringResource(R.string.s_2f9daa828907b93f))
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
        )
    }
}

@Composable
private fun UserEditorDialog(user: PttUser?, onDismiss: () -> Unit, onSave: (Int, Map<String, String>) -> Unit) {
    var phone by remember(user?.id) { mutableStateOf(user?.raw?.optString("phone")?.ifBlank { user.username }.orEmpty()) }
    var name by remember(user?.id) { mutableStateOf(user?.raw?.optString("name").orEmpty()) }
    var callsign by remember(user?.id) { mutableStateOf(user?.callsign.orEmpty()) }
    var password by remember(user?.id) { mutableStateOf("") }
    var isAdminRole by remember(user?.id) {
        val rolesStr = user?.raw?.optJSONArray("roles")?.let { arr ->
            (0 until arr.length()).joinToString(",") { arr.optString(it) }
        } ?: user?.raw?.optString("role").orEmpty()
        mutableStateOf(rolesStr.contains("admin", true))
    }
    var enabled by remember(user?.id) { mutableStateOf((user?.raw?.optInt("status", 1) ?: 1) == 1) }
    val valid = phone.isNotBlank() && callsign.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (user == null) "添加用户" else "编辑用户") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(phone, { phone = it.trim() }, label = { Text("手机号 / 账号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(callsign, { callsign = it.uppercase().trim() }, label = { Text("呼号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(name, { name = it }, label = { Text("姓名") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    password,
                    { password = it },
                    label = { Text(if (user == null) "初始密码" else "重置密码（留空不修改）") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("管理员权限", modifier = Modifier.weight(1f))
                    Switch(checked = isAdminRole, onCheckedChange = { isAdminRole = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("账号启用", modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Button(enabled = valid, onClick = {
                val map = linkedMapOf(
                    "phone" to phone.trim(),
                    "name" to name.trim(),
                    "callsign" to callsign.trim().uppercase(),
                    "roles" to if (isAdminRole) "admin,user" else "user",
                    "status" to if (enabled) "1" else "0",
                )
                if (password.isNotBlank()) map["password"] = password
                onSave(user?.id ?: 0, map)
            }) { Text(stringResource(R.string.s_a3030bf8f16dc63c)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminRegistrationsScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    var query by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<PttRegistration?>(null) }
    var preview by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { dispatch(AppAction.RefreshAdmin) }

    val trimmed = query.trim()
    val registrations = remember(state.adminRegistrations, trimmed) {
        if (trimmed.isEmpty()) state.adminRegistrations
        else state.adminRegistrations.filter {
            it.callsign.contains(trimmed, true) || it.username.contains(trimmed, true) ||
                it.raw.optString("name").contains(trimmed, true) || it.raw.optString("phone").contains(trimmed, true)
        }
    }

    PullToRefreshBox(isRefreshing = state.isLoadingAdmin, onRefresh = { dispatch(AppAction.RefreshAdmin) }, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("搜索申请呼号、姓名或手机号...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, null) } },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
                IconButton(onClick = { dispatch(AppAction.RefreshAdmin) }) { Icon(Icons.Rounded.Refresh, "刷新") }
            }
            if (state.isLoadingAdmin) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
            if (registrations.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (trimmed.isNotEmpty()) "未找到匹配的注册申请" else "暂无待审核注册申请", color = NrlSecondary)
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(registrations.distinctBy { it.id }, key = { it.id }) { registration ->
                        var note by remember(registration.id) { mutableStateOf(registration.raw.optString("note")) }
                        val realName = registration.raw.optString("name")
                        val phone = registration.raw.optString("phone").ifBlank { registration.username }
                        val status = registration.raw.optInt("status", 1)
                        NrlCard {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${registration.callsign} ${realName.takeIf(String::isNotBlank)?.let { "· $it" }.orEmpty()}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text(phone, fontSize = 12.sp, color = NrlSecondary)
                                    }
                                    Text(
                                        when (status) {
                                            2 -> "已通过"
                                            3 -> "已拒绝"
                                            else -> "待审核"
                                        },
                                        fontSize = 11.sp,
                                        color = when (status) {
                                            2 -> NrlGreen
                                            3 -> NrlRed
                                            else -> NrlOrange
                                        },
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(NrlPurple.copy(alpha = 0.1f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                                registration.imageKeys().forEach { key ->
                                    val url = resolveAdminImage(registration.raw.optString(key), state.selectedServer.apiUrl)
                                    if (url.isNotBlank()) {
                                        AdminNetworkImage(url, Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 180.dp).clip(RoundedCornerShape(10.dp)).clickable { preview = url })
                                    }
                                }
                                OutlinedTextField(
                                    value = note,
                                    onValueChange = { note = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text(stringResource(R.string.admin_review_note)) },
                                    singleLine = true,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { dispatch(AppAction.AdminMutate("registration_add", registration.id, mapOf("status" to "2", "note" to note))) }) {
                                        Text(stringResource(R.string.generic_approve))
                                    }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = { deleting = registration }) {
                                        Text(stringResource(R.string.s_2f9daa828907b93f), color = NrlRed)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { reg ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.admin_confirm_delete)) },
            text = { Text("确定删除 ${reg.callsign} 的注册申请？") },
            confirmButton = {
                Button(onClick = { dispatch(AppAction.AdminMutate("registration_delete", reg.id, emptyMap())); deleting = null }) {
                    Text(stringResource(R.string.s_2f9daa828907b93f))
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
        )
    }
    preview?.let { url ->
        AlertDialog(
            onDismissRequest = { preview = null },
            text = { AdminNetworkImage(url, Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 640.dp)) },
            confirmButton = { TextButton(onClick = { preview = null }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
        )
    }
}

private fun PttRegistration.imageKeys(): List<String> = raw.keys().asSequence().filter { key ->
    (key.contains("image", true) || key.contains("photo", true) || key.contains("license", true) || key.contains("cert", true) || key.contains("avatar", true)) && raw.optString(key).isNotBlank()
}.toList()

private fun resolveAdminImage(path: String, server: String): String = when {
    path.startsWith("https://") || path.startsWith("http://") -> path
    path.startsWith("/") -> server.trimEnd('/') + path
    else -> ""
}

private fun readAdminImageBytes(input: java.io.InputStream, maximum: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        require(total <= maximum) { "Image too large" }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

@Composable
private fun AdminNetworkImage(url: String, modifier: Modifier) {
    val result = remember(url) { mutableStateOf<Result<ImageBitmap>?>(null) }
    LaunchedEffect(url) {
        result.value = runCatching {
            withContext(Dispatchers.IO) {
                val connection = URL(url).openConnection()
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                val bytes = connection.getInputStream().use { readAdminImageBytes(it, 8 * 1024 * 1024) }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() ?: error("invalid image")
            }
        }
    }
    val bitmap = result.value?.getOrNull()
    when {
        result.value == null -> CircularProgressIndicator()
        bitmap != null -> Image(bitmap, contentDescription = null, modifier = modifier, contentScale = ContentScale.Fit)
        else -> Text("图片加载失败", color = NrlSecondary)
    }
}
