package com.nrlptt.pttapp.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nrlptt.pttapp.R
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.PttEffectType
import com.nrlptt.pttapp.model.SpectrumStyle
import com.nrlptt.pttapp.ui.theme.NrlGreen
import com.nrlptt.pttapp.ui.theme.NrlRed
import com.nrlptt.pttapp.ui.theme.NrlSecondary

@Composable
fun pttEffectName(effect: PttEffectType): String = stringResource(when (effect) {
    PttEffectType.RIPPLE -> R.string.effect_ripple
    PttEffectType.DOT_MATRIX -> R.string.effect_dot_matrix
    PttEffectType.SPECTRUM -> R.string.effect_spectrum
    PttEffectType.PARTICLE -> R.string.effect_particle
    PttEffectType.GLOW_PULSE -> R.string.effect_glow_pulse
})

@Composable
fun spectrumStyleName(style: SpectrumStyle): String = stringResource(when (style) {
    SpectrumStyle.CLASSIC -> R.string.spectrum_classic
    SpectrumStyle.STANDARD -> R.string.spectrum_standard
    SpectrumStyle.TEXT_TOP -> R.string.spectrum_text_top
    SpectrumStyle.SYMMETRIC -> R.string.spectrum_symmetric
    SpectrumStyle.WIDE_BAR -> R.string.spectrum_wide_bar
    SpectrumStyle.COMPACT -> R.string.spectrum_compact
})

@Composable
fun PttEffectPicker(state: AppUiState, dispatch: (AppAction) -> Unit, onDismiss: () -> Unit) {
    var preview by remember { mutableFloatStateOf(0.5f) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.effect_picker_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PttEffect(state.pttEffect, preview, NrlRed, active = true, modifier = Modifier.size(160.dp).align(Alignment.CenterHorizontally))
                Text(stringResource(R.string.visual_preview_volume, (preview * 100).toInt()), color = NrlSecondary)
                Slider(value = preview, onValueChange = { preview = it })
                PttEffectType.entries.forEach { effect ->
                    Row(Modifier.fillMaxWidth().clickable { dispatch(AppAction.SetPttEffect(effect)) }.padding(vertical = 8.dp)
                        .testTag("select-effect-${effect.rawValue}"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = state.pttEffect == effect, onClick = { dispatch(AppAction.SetPttEffect(effect)) })
                        Text(pttEffectName(effect), modifier = Modifier.weight(1f))
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.visual_done)) } })
}

@Composable
fun SpectrumStylePicker(state: AppUiState, dispatch: (AppAction) -> Unit, onDismiss: () -> Unit) {
    var preview by remember { mutableFloatStateOf(0.5f) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.spectrum_picker_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SpeakingSpectrum(state.spectrumStyle, NrlGreen, preview, Modifier.fillMaxWidth().height(90.dp))
                Text(stringResource(R.string.visual_preview_volume, (preview * 100).toInt()), color = NrlSecondary)
                Slider(value = preview, onValueChange = { preview = it })
                SpectrumStyle.entries.forEach { style ->
                    Row(Modifier.fillMaxWidth().clickable { dispatch(AppAction.SetSpectrumStyle(style)) }.padding(vertical = 8.dp)
                        .testTag("select-spectrum-${style.rawValue}"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = state.spectrumStyle == style, onClick = { dispatch(AppAction.SetSpectrumStyle(style)) })
                        Text(spectrumStyleName(style), modifier = Modifier.weight(1f))
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.visual_done)) } })
}
