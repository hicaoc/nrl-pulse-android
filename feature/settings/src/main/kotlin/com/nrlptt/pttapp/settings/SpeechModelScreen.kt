package com.nrlptt.pttapp.settings

import com.nrlptt.pttapp.feature.settings.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nrlptt.pttapp.audio.speech.SpeechLanguage
import com.nrlptt.pttapp.audio.speech.SpeechModelCatalog
import com.nrlptt.pttapp.audio.speech.SpeechModelDownloadState
import com.nrlptt.pttapp.audio.speech.SpeechModelManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeechModelScreen(
    manager: SpeechModelManager,
    enabled: Boolean,
    selectedLanguage: String,
    onEnabledChange: (Boolean) -> Unit,
    onLanguageChange: (String) -> Unit,
    onBack: () -> Unit,
) {
    val states = remember { mutableStateMapOf<SpeechLanguage, SpeechModelDownloadState>() }
    val jobs = remember { mutableStateMapOf<SpeechLanguage, Job>() }
    val scope = rememberCoroutineScope()
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.s_dc8edc3dabc4306d)) }, navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.s_df53bb702b615c68)) } })
    }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.s_dcf65d2ffa0be5f1))
                        Text(stringResource(R.string.s_792c91dc6d9eaab7))
                    }
                    Switch(checked = enabled, onCheckedChange = onEnabledChange)
                }
            }
            item {
                Text(stringResource(R.string.s_88fec966ad8cd4ee))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpeechLanguage.entries.forEach { language ->
                        FilterChip(selected = selectedLanguage == language.id, onClick = { onLanguageChange(language.id) }, label = {
                            Text(if (language == SpeechLanguage.ZH_CN) stringResource(R.string.s_7f1f4d0f988c9d0d) else "English (US)")
                        })
                    }
                }
            }
            SpeechLanguage.entries.forEach { language ->
                val model = SpeechModelCatalog.find(language)
                item(key = language) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (language == SpeechLanguage.ZH_CN) stringResource(R.string.s_fe90493ecda8f6f4) else stringResource(R.string.s_48e89bf2b68f9811))
                            Text(stringResource(R.string.s_a4584ae50373af8a, model.version, model.approximateBytes / 1_000_000))
                            val state = states[language] ?: if (manager.isReady(language)) SpeechModelDownloadState.Ready else SpeechModelDownloadState.Missing
                            when (val current = state) {
                                is SpeechModelDownloadState.Downloading -> {
                                    val safeProgress = current.progress.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
                                    LinearProgressIndicator(progress = { safeProgress }, modifier = Modifier.fillMaxWidth())
                                    Text(stringResource(R.string.s_d5c5906ec34f16e0, (safeProgress * 100).toInt()))
                                    OutlinedButton(onClick = { jobs.remove(language)?.cancel() }) { Text(stringResource(R.string.s_2cd0f3be8738a86c)) }
                                }
                                SpeechModelDownloadState.Ready -> {
                                    Text(stringResource(R.string.s_8f9d049dd84228dd))
                                    OutlinedButton(onClick = {
                                        manager.delete(language)
                                        states[language] = SpeechModelDownloadState.Missing
                                    }) { Text(stringResource(R.string.s_e145619dafba34e0)) }
                                }
                                SpeechModelDownloadState.Missing -> Button(onClick = {
                                    jobs[language]?.cancel()
                                    jobs[language] = scope.launch {
                                        try {
                                            manager.download(language) { states[language] = it }
                                        } catch (cancelled: CancellationException) {
                                            states[language] = SpeechModelDownloadState.Missing
                                            throw cancelled
                                        } catch (error: Throwable) {
                                            states[language] = SpeechModelDownloadState.Error(error.message?.ifBlank { null } ?: "模型下载失败")
                                        } finally {
                                            jobs.remove(language)
                                        }
                                    }
                                }) { Text(stringResource(R.string.s_7e37d3fa81209200)) }
                                is SpeechModelDownloadState.Error -> {
                                    Text(current.message)
                                    Button(onClick = { states[language] = SpeechModelDownloadState.Missing }) { Text(stringResource(R.string.s_b8784c8dd5636ff2)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
