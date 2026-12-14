package com.nrlptt.pttapp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.PttEffectType
import com.nrlptt.pttapp.model.SpectrumStyle
import com.nrlptt.pttapp.ui.components.PttEffect
import com.nrlptt.pttapp.ui.components.PttEffectPicker
import com.nrlptt.pttapp.ui.components.SpeakingSpectrum
import com.nrlptt.pttapp.ui.screens.YaesuScreen
import com.nrlptt.pttapp.ui.theme.NrlTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class VisualAndYaesuInteractionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun allFiveEffectsAndSixSpectrumsRender() {
        compose.setContent {
            NrlTheme {
                Column {
                    PttEffectType.entries.forEach { effect -> PttEffect(effect, 0.5f, Color.Red, active = false, reducedMotion = true, modifier = Modifier.size(30.dp)) }
                    SpectrumStyle.entries.forEach { style -> SpeakingSpectrum(style, Color.Green, 0f, Modifier.size(30.dp), reducedMotion = true) }
                }
            }
        }
        PttEffectType.entries.forEach { compose.onNodeWithTag("ptt-effect-${it.rawValue}").assertExists() }
        SpectrumStyle.entries.forEach { compose.onNodeWithTag("spectrum-${it.rawValue}").assertExists() }
    }

    @Test fun effectPickerDispatchesSelection() {
        val actions = mutableListOf<AppAction>()
        compose.setContent { NrlTheme { PttEffectPicker(AppUiState(), actions::add) { } } }
        compose.onNodeWithTag("select-effect-particle").performClick()
        assertTrue(actions.contains(AppAction.SetPttEffect(PttEffectType.PARTICLE)))
    }

    @Test fun yaesuHorizontalDragTunesSelectedSegment() {
        val actions = mutableListOf<AppAction>()
        compose.setContent { NrlTheme { YaesuScreen(AppUiState(), actions::add) } }
        compose.onNodeWithTag("yaesu-frequency-tuner").performTouchInput { swipeLeft() }
        assertTrue(actions.filterIsInstance<AppAction.YaesuCommand>().any { it.operation == "tune" && it.value == "MHz" && it.secondaryValue.toInt() < 0 })
    }
}
