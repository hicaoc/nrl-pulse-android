@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nrlptt.pttapp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.DmrConfiguration
import com.nrlptt.pttapp.model.DmrTalkgroup
import com.nrlptt.pttapp.ui.theme.NrlBackground
import com.nrlptt.pttapp.ui.theme.NrlBlue
import com.nrlptt.pttapp.ui.theme.NrlBorder
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary
import com.nrlptt.pttapp.ui.theme.NrlTeal
import com.nrlptt.pttapp.ui.theme.NrlText

@Composable
fun DmrTalkgroupPickerSheet(
    config: DmrConfiguration,
    slot: Int,
    onDismiss: () -> Unit,
    onDispatch: (AppAction) -> Unit,
) {
    val normalizedSlot = if (slot == 1) 1 else 2
    val otherSlot = if (normalizedSlot == 1) 2 else 1
    val currentSlotTg = config.talkgroup(normalizedSlot)
    val otherSlotTg = config.talkgroup(otherSlot)
    val choices = remember(config.favoriteTalkgroups, config.slot1Talkgroup, config.slot2Talkgroup, config.slot1Name, config.slot2Name, normalizedSlot) {
        config.talkgroupChoicesForSlot(normalizedSlot)
    }
    val favoriteIds = remember(config.favoriteTalkgroups) { config.favoriteTalkgroups.map { it.id }.toSet() }

    var query by remember { mutableStateOf("") }
    var draftTg by remember(normalizedSlot, currentSlotTg) { mutableStateOf(currentSlotTg.toString()) }
    var saveToFavorites by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }

    val filteredChoices = remember(choices, query) {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) choices
        else choices.filter { it.id.toString().contains(needle) || it.name.lowercase().contains(needle) }
    }
    val parsedDraft = draftTg.toIntOrNull()
    val isDraftValid = parsedDraft != null && parsedDraft in 1..0xffffff

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = NrlBackground,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "TS$normalizedSlot",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (normalizedSlot == 1) NrlBlue else NrlTeal)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "选择 TS$normalizedSlot Talk Group",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NrlText,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) {
                    Text("关闭", color = NrlBlue, fontWeight = FontWeight.Medium)
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (choices.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "常用 Talk Group（时隙 $normalizedSlot）",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = NrlSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        if (choices.size > 5) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("搜索 TG ID 或名称") },
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                trailingIcon = if (query.isNotEmpty()) {
                                    { IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, null) } }
                                } else null,
                                singleLine = true,
                            )
                        }
                        NrlCard {
                            if (filteredChoices.isEmpty()) {
                                Text(
                                    "没有匹配的常用 TG",
                                    color = NrlSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(16.dp),
                                )
                            } else {
                                Column {
                                    filteredChoices.forEachIndexed { index, tg ->
                                        val isCurrent = currentSlotTg == tg.id
                                        val isOtherSlot = otherSlotTg == tg.id
                                        val isFavorite = tg.id in favoriteIds
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    onDispatch(AppAction.SetDmrTalkgroup(normalizedSlot, tg.id, tg.name))
                                                    onDismiss()
                                                }
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    tg.displayName,
                                                    fontSize = 15.sp,
                                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (isCurrent) NrlBlue else NrlText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (!isFavorite) {
                                                    Text("临时输入", fontSize = 11.sp, color = NrlSecondary)
                                                }
                                            }
                                            if (!isFavorite) {
                                                Row(
                                                    Modifier
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(NrlBlue.copy(alpha = 0.1f))
                                                        .clickable {
                                                            onDispatch(
                                                                AppAction.SetDmrFavorites(
                                                                    config.favoriteTalkgroups + DmrTalkgroup(tg.id, tg.name),
                                                                ),
                                                            )
                                                        }
                                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    Icon(Icons.Rounded.StarOutline, null, tint = NrlBlue, modifier = Modifier.size(13.dp))
                                                    Text("收藏", fontSize = 11.sp, color = NrlBlue, fontWeight = FontWeight.Medium)
                                                }
                                                Spacer(Modifier.width(6.dp))
                                            }
                                            if (isOtherSlot) {
                                                Text(
                                                    "TS$otherSlot",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = if (otherSlot == 1) NrlBlue else NrlTeal,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background((if (otherSlot == 1) NrlBlue else NrlTeal).copy(alpha = 0.12f))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                                Spacer(Modifier.width(6.dp))
                                            }
                                            if (isCurrent) {
                                                Text("当前", fontSize = 12.sp, color = NrlBlue, fontWeight = FontWeight.Medium)
                                                Spacer(Modifier.width(4.dp))
                                                Icon(Icons.Rounded.Check, null, tint = NrlBlue, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        if (index < filteredChoices.lastIndex) {
                                            HorizontalDivider(color = NrlBorder, modifier = Modifier.padding(start = 14.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "手工输入 TS$normalizedSlot Talk Group",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NrlSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    NrlCard {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = draftTg,
                                onValueChange = { draftTg = it.filter(Char::isDigit).take(8) },
                                label = { Text("TG ID") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                isError = draftTg.isNotEmpty() && !isDraftValid,
                                supportingText = if (draftTg.isNotEmpty() && !isDraftValid) {
                                    { Text("TG ID 范围应为 1–16777215") }
                                } else null,
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = NrlText,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { saveToFavorites = !saveToFavorites },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = saveToFavorites, onCheckedChange = { saveToFavorites = it })
                                Text("同时保存到常用 TG 组", fontSize = 13.sp, color = NrlText)
                            }
                            if (saveToFavorites) {
                                OutlinedTextField(
                                    value = draftName,
                                    onValueChange = { draftName = it },
                                    label = { Text("名称（可选）") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Text(
                                "切换将在下一次 PTT 发射时生效；接收过滤立即使用新 TG。",
                                fontSize = 12.sp,
                                color = NrlSecondary,
                            )
                            Button(
                                onClick = {
                                    val id = parsedDraft ?: return@Button
                                    onDispatch(
                                        AppAction.SetDmrTalkgroup(
                                            slot = normalizedSlot,
                                            id = id,
                                            name = if (saveToFavorites) draftName.trim() else "",
                                            saveToFavorites = saveToFavorites,
                                        ),
                                    )
                                    onDismiss()
                                },
                                enabled = isDraftValid,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("应用到 TS$normalizedSlot", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DmrTalkgroupEditorDialog(
    initial: DmrTalkgroup?,
    existingIds: Set<Int>,
    onDismiss: () -> Unit,
    onConfirm: (id: Int, name: String) -> Unit,
) {
    var tgIdText by remember(initial) { mutableStateOf(initial?.id?.toString() ?: "") }
    var tgName by remember(initial) { mutableStateOf(initial?.name ?: "") }
    val parsedId = tgIdText.toIntOrNull()
    val isDuplicate = parsedId != null && parsedId != initial?.id && parsedId in existingIds
    val isOutOfRange = tgIdText.isNotEmpty() && (parsedId == null || parsedId !in 1..0xffffff)
    val canSave = parsedId != null && parsedId in 1..0xffffff && !isDuplicate

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增常用 TG" else "编辑常用 TG") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = tgIdText,
                    onValueChange = { tgIdText = it.filter(Char::isDigit).take(8) },
                    label = { Text("TG ID") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = isOutOfRange || isDuplicate,
                    supportingText = when {
                        isDuplicate -> { { Text("该 TG ID 已存在于常用列表中", color = NrlRed) } }
                        isOutOfRange -> { { Text("TG ID 范围应为 1–16777215", color = NrlRed) } }
                        else -> null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tgName,
                    onValueChange = { tgName = it },
                    label = { Text("名称（可选）") },
                    placeholder = { Text("例如：全国中文") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val id = parsedId ?: return@Button
                    onConfirm(id, tgName.trim())
                },
                enabled = canSave,
            ) {
                Text(if (initial == null) "添加" else "保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
