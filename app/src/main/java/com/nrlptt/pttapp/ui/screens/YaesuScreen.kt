package com.nrlptt.pttapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.nrlptt.pttapp.R
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.yaesu.YaesuConnection

private val YaesuBackground = Color(0xFF1A1D21)
private val YaesuPanel = Color(0xFF24292F)
private val YaesuAmber = Color(0xFFFFC200)

@Composable
fun YaesuScreen(state: AppUiState, dispatch: (AppAction) -> Unit) {
    val radio = state.yaesu
    var keypad by remember { mutableStateOf(false) }
    var cat by remember { mutableStateOf("") }
    var tuningSegment by remember { mutableStateOf("MHz") }
    Column(Modifier.fillMaxSize().background(YaesuBackground).padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { dispatch(AppAction.CloseYaesu) }) { Text("‹ ${stringResource(R.string.yaesu_exit)}", color = YaesuAmber) }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.yaesu_radio_model, radio.radioModel), color = YaesuAmber, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.yaesu_gateway, radio.connection.name), color = Color.Gray, fontSize = 11.sp)
            }
            Text(if (radio.isTransmitting) "TX" else "RX", color = if (radio.isTransmitting) Color.Red else YaesuAmber)
        }
        radio.lastError?.let { Text(it, color = Color(0xFFFF7070)) }
        Column(Modifier.fillMaxWidth().background(Color(0xFF101215)).padding(16.dp)) {
            Text(stringResource(R.string.yaesu_vfo_a), color = Color.Gray, fontSize = 11.sp)
            val parts = com.nrlptt.pttapp.yaesu.YaesuTuner.parts(radio.frequencyHz)
            Row(Modifier.clickable { tuningSegment = "MHz" }.pointerInput(radio.frequencyHz, tuningSegment) {
                var accumulated = 0f
                var lastSent = 0L
                detectHorizontalDragGestures(onDragStart = { accumulated = 0f }, onDragEnd = { accumulated = 0f }) { change, dragAmount ->
                    change.consume()
                    accumulated += dragAmount / 20f
                    val now = android.os.SystemClock.uptimeMillis()
                    if (kotlin.math.abs(accumulated) >= 1f && now - lastSent >= 50) {
                        val steps = accumulated.toInt()
                        dispatch(AppAction.YaesuCommand("tune", tuningSegment, (steps * com.nrlptt.pttapp.yaesu.YaesuTuner.acceleration(accumulated * 20)).toString()))
                        accumulated -= steps
                        lastSent = now
                    }
                }
            }.testTag("yaesu-frequency-tuner"), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.yaesu_frequency_mhz, parts.first), color = if (tuningSegment == "MHz") Color.White else YaesuAmber, fontFamily = FontFamily.Monospace, fontSize = 42.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.yaesu_frequency_khz, parts.second), color = if (tuningSegment == "kHz") Color.White else YaesuAmber, fontFamily = FontFamily.Monospace, fontSize = 42.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { tuningSegment = "kHz" })
                Text(stringResource(R.string.yaesu_frequency_hz_part, parts.third), color = if (tuningSegment == "Hz") Color.White else YaesuAmber, fontFamily = FontFamily.Monospace, fontSize = 42.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { tuningSegment = "Hz" })
            }
            Text(stringResource(R.string.yaesu_vfo_details, radio.mode, radio.bandwidthHz, radio.vfoBHz / 1e6, radio.vfoBMode), color = Color.Gray)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("MHz", "kHz", "Hz").forEach { segment ->
                    OutlinedButton(onClick = { dispatch(AppAction.YaesuCommand("tune", segment, "-1")) }) { Text("-$segment") }
                    OutlinedButton(onClick = { dispatch(AppAction.YaesuCommand("tune", segment, "1")) }) { Text("+$segment") }
                }
                TextButton(onClick = { keypad = true }) { Text(stringResource(R.string.yaesu_keypad), color = YaesuAmber) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RadioMeter("S-METER", radio.sMeter / 15f, "S${radio.sMeter}", Modifier.weight(1f))
            RadioMeter("PWR", radio.powerWatt / 100f, "${radio.powerWatt} W", Modifier.weight(1f))
            RadioMeter("SWR", (radio.swr / 5).toFloat(), "%.1f".format(radio.swr), Modifier.weight(1f))
            RadioMeter("ALC", radio.alcPercent / 100f, "${radio.alcPercent}%", Modifier.weight(1f))
        }
        Text(stringResource(R.string.yaesu_mode), color = Color.Gray)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("LSB", "USB", "CW", "AM", "FM", "DATA").forEach { mode ->
                FilterChip(selected = radio.mode == mode, onClick = { dispatch(AppAction.YaesuCommand("mode", mode)) }, label = { Text(mode) })
            }
        }
        Text(stringResource(R.string.yaesu_band), color = Color.Gray)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(1840000L to "160", 3700000L to "80", 7080000L to "40", 14270000L to "20", 21300000L to "15", 28500000L to "10", 50110000L to "6").forEach { (frequency, label) ->
                val isSelected = kotlin.math.abs(radio.frequencyHz - frequency) < 500_000L
                FilterChip(selected = isSelected, onClick = { dispatch(AppAction.YaesuCommand("frequency", frequency.toString())) }, label = { Text(label) })
            }
        }
        Column(Modifier.background(YaesuPanel).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.yaesu_favorites), color = Color.Gray)
            state.yaesuFavorites.forEach { favorite ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { dispatch(AppAction.SelectYaesuFavorite(favorite)) }) {
                        Text("${favorite.label} · ${favorite.frequencyHz / 1000000.0} ${favorite.mode}", color = YaesuAmber)
                    }
                    TextButton(onClick = { dispatch(AppAction.DeleteYaesuFavorite(favorite.id)) }) { Text(stringResource(R.string.s_2f9daa828907b93f), color = Color.Gray) }
                }
            }
            TextButton(onClick = { dispatch(AppAction.AddYaesuFavorite) }) { Text(stringResource(R.string.yaesu_add_favorite), color = YaesuAmber) }
        }
        Column(Modifier.background(YaesuPanel).padding(10.dp)) {
            Text("PWR ${radio.powerWatt.coerceIn(5, 100)} W", color = Color.White)
            Slider(
                value = radio.powerWatt.coerceIn(5, 100).toFloat(),
                onValueChange = { dispatch(AppAction.YaesuCommand("param", "power", it.toInt().toString())) },
                valueRange = 5f..100f,
            )
            RadioSwitch("DNR ${radio.dnrLevel}", radio.dnrOn) { dispatch(AppAction.YaesuCommand("param", "dnr", it.toString())) }
            RadioSwitch("NB", radio.nbOn) { dispatch(AppAction.YaesuCommand("param", "nb", it.toString())) }
            RadioSwitch("COMP ${radio.compLevel}", radio.compOn) { dispatch(AppAction.YaesuCommand("param", "comp", it.toString())) }
            Text(stringResource(R.string.yaesu_dnr_level, radio.dnrLevel), color = Color.White)
            Slider(value = radio.dnrLevel.coerceIn(1, 15).toFloat(), onValueChange = { dispatch(AppAction.YaesuCommand("param", "dnr_level", it.toInt().toString())) }, valueRange = 1f..15f)
            Text(stringResource(R.string.yaesu_comp_level, radio.compLevel), color = Color.White)
            Slider(value = radio.compLevel.coerceIn(0, 100).toFloat(), onValueChange = { dispatch(AppAction.YaesuCommand("param", "comp_level", it.toInt().toString())) }, valueRange = 0f..100f)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("OFF", "FAST", "MID", "SLOW", "AUTO").forEach { agc ->
                    FilterChip(radio.agcMode.equals(agc, true), { dispatch(AppAction.YaesuCommand("param", "agc", agc.lowercase())) }, label = { Text(agc, fontSize = 11.sp) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("IPO", "AMP1", "AMP2").forEach { preamp ->
                    FilterChip(radio.preamp.equals(preamp, true), { dispatch(AppAction.YaesuCommand("param", "preamp", preamp.lowercase())) }, label = { Text(preamp, fontSize = 11.sp) })
                }
            }
        }
        OutlinedTextField(cat, { cat = it }, label = { Text(stringResource(R.string.yaesu_raw_cat)) }, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = { dispatch(AppAction.YaesuCommand("cat", cat)) }) { Text(stringResource(R.string.yaesu_send_cat)) }
        Button(onClick = { dispatch(AppAction.YaesuCommand("ptt", (!radio.isTransmitting).toString())) },
            colors = ButtonDefaults.buttonColors(containerColor = if (radio.isTransmitting) Color.Red else YaesuAmber), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (radio.isTransmitting) R.string.yaesu_ptt_stop else R.string.yaesu_ptt_lock), color = Color.Black)
        }
    }
    if (keypad) {
        var digits by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { keypad = false }, title = { Text(stringResource(R.string.yaesu_frequency_hz)) }, text = {
            Column {
                Text(digits, fontFamily = FontFamily.Monospace, fontSize = 28.sp)
                listOf("123", "456", "789", "0←C").forEach { row ->
                    Row { row.forEach { char -> TextButton(onClick = {
                        when (char) { '←' -> digits = digits.dropLast(1); 'C' -> digits = ""; else -> if (digits.length < 9) digits += char }
                    }) { Text(char.toString(), fontSize = 22.sp) } } }
                }
            }
        }, confirmButton = { Button(onClick = {
            digits.toLongOrNull()?.let { dispatch(AppAction.YaesuCommand("frequency", it.toString())) }; keypad = false
        }) { Text(stringResource(R.string.s_a3030bf8f16dc63c)) } }, dismissButton = { TextButton(onClick = { keypad = false }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) } })
    }
}

@Composable
private fun RadioMeter(label: String, value: Float, text: String, modifier: Modifier) {
    Column(modifier) { Text(label, color = Color.Gray, fontSize = 10.sp); LinearProgressIndicator(progress = { value.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f }); Text(text, color = YaesuAmber) }
}
@Composable
private fun RadioSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(label, color = Color.White, modifier = Modifier.weight(1f)); Switch(checked, onChange) }
}
