package com.nrlptt.pttapp.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nrlptt.pttapp.R
import com.nrlptt.pttapp.protocol.at.AtCatalog
import com.nrlptt.pttapp.protocol.at.AtReplyParser
import com.nrlptt.pttapp.protocol.at.AtValueKind
import com.nrlptt.pttapp.ui.theme.NrlSecondary

@Composable
fun AtConsoleDialog(
    title: String,
    reply: String,
    history: List<String>,
    ownDevice: Boolean,
    onDismiss: () -> Unit,
    onSend: (String) -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }
    var command by remember { mutableStateOf("AT+") }
    var value by remember { mutableStateOf("") }
    val values = remember(reply) { AtReplyParser.parse(reply) }
    val commands = remember(values, ownDevice) { AtReplyParser.visibleCommands(values, ownDevice).ifEmpty {
        AtCatalog.all.filter { ownDevice || !AtCatalog.isSensitive(it.id) }
    } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(tab == 0, { tab = 0 }, label = { Text(stringResource(R.string.s_7d8a4c19aa86300d)) })
                    FilterChip(tab == 1, { tab = 1 }, label = { Text(stringResource(R.string.s_fd37f9fa92da7ad7)) })
                }
                if (tab == 0) {
                    LazyColumn(Modifier.height(300.dp)) {
                        items(commands, key = { it.id }) { item ->
                            Column(Modifier.fillMaxWidth().clickable {
                                command = item.id
                                value = values[item.id] ?: item.defaultValue
                                if (item.kind == AtValueKind.ReadOnly || item.defaultValue == "?") onSend("${item.id}=?")
                            }.padding(vertical = 6.dp)) {
                                Text(item.id, fontSize = 13.sp)
                                if (item.summary.isNotBlank()) Text(item.summary, color = NrlSecondary, fontSize = 10.sp)
                                Text(values[item.id] ?: item.defaultValue, color = NrlSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                    OutlinedTextField(command, { command = it.uppercase() }, label = { Text(stringResource(R.string.s_72de49ff8dcef27d)) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value, { value = it }, label = { Text(stringResource(R.string.generic_value)) }, modifier = Modifier.fillMaxWidth())
                } else LazyColumn(Modifier.height(350.dp)) {
                    items(history) { previous ->
                        Text(previous, modifier = Modifier.fillMaxWidth().clickable { onSend(previous) }.padding(8.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val raw = command.trim()
                val outgoing = if ('=' in raw) raw else "$raw=$value"
                onSend(outgoing)
            }, enabled = command.removePrefix("AT+").isNotBlank()) { Text(stringResource(R.string.send_command)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } },
    )
}
