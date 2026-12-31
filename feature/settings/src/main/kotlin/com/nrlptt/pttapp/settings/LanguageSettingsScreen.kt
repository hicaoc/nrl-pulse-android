package com.nrlptt.pttapp.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nrlptt.pttapp.feature.settings.R

private data class LanguageOption(val code: String, val nativeLabel: String?)

private val SUPPORTED_LANGUAGE_OPTIONS = listOf(
    LanguageOption("system", null),
    LanguageOption("chinese", "简体中文"),
    LanguageOption("zh-Hant", "繁體中文"),
    LanguageOption("english", "English"),
    LanguageOption("ja", "日本語"),
    LanguageOption("ko", "한국어"),
    LanguageOption("de", "Deutsch"),
    LanguageOption("fr", "Français"),
    LanguageOption("es", "Español"),
    LanguageOption("ru", "Русский"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSettingsScreen(selected: String, onSelect: (String) -> Unit, onBack: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.s_9f6fee1aba17a565)) },
            navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.s_df53bb702b615c68)) } },
        )
    }) { padding ->
        LazyColumn(modifier = Modifier.padding(padding)) {
            items(SUPPORTED_LANGUAGE_OPTIONS, key = { it.code }) { option ->
                val isSelected = selected == option.code
                val label = option.nativeLabel ?: stringResource(R.string.s_217cfe7db1e3d10a)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(option.code) }
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(start = 20.dp))
            }
        }
    }
}
