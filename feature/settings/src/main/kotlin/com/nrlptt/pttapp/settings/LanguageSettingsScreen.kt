package com.nrlptt.pttapp.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nrlptt.pttapp.feature.settings.R
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSettingsScreen(selected: String, onSelect: (String) -> Unit, onBack: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.s_9f6fee1aba17a565)) },
            navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.s_df53bb702b615c68)) } },
        )
    }) { padding ->
        Column(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf("system", "chinese", "english").forEach { language ->
                FilterChip(selected = selected == language, onClick = { onSelect(language) }, label = {
                    Text(when (language) {
                        "chinese" -> stringResource(R.string.s_7f1f4d0f988c9d0d)
                        "english" -> Locale.ENGLISH.displayLanguage
                        else -> stringResource(R.string.s_217cfe7db1e3d10a)
                    })
                })
            }
        }
    }
}
