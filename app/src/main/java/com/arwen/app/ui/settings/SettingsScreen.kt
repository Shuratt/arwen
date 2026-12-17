package com.arwen.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arwen.core.database.preferences.ReadingPreset
import com.arwen.core.tts.ItalianVoice
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showSavePresetDialog by remember { mutableStateOf(false) }

    val allPresets = remember(prefs.customPresets) {
        ReadingPreset.BUILT_IN_PRESETS + prefs.customPresets
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Impostazioni di lettura",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Indietro",
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            viewModel.resetToDefault()
                            scope.launch {
                                snackbarHostState.showSnackbar("Parametri ripristinati al preset Fluido")
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Ripristina")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SettingsSectionCard(title = "Preset di lettura") {
                    Text(
                        text = "Scegli un profilo rapido oppure salva i tuoi parametri attuali come nuovo preset.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        allPresets.forEach { preset ->
                            val selected = prefs.activePresetId == preset.id
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.applyPreset(preset) },
                                label = { Text(preset.name) },
                                trailingIcon = if (!preset.isBuiltIn) {
                                    {
                                        IconButton(
                                            onClick = { viewModel.deleteCustomPreset(preset.id) },
                                            modifier = Modifier.size(18.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Elimina preset ${preset.name}",
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = { showSavePresetDialog = true },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Salva preset attuale")
                    }
                }
            }

            item {
                SettingsSectionCard(title = "Voce e velocità") {
                    Text(
                        text = "Voce narrante",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ItalianVoice.entries.forEach { voice ->
                            FilterChip(
                                selected = prefs.voiceId == voice.id,
                                onClick = { viewModel.setVoice(voice) },
                                label = { Text(voice.displayName) },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Doppia voce per i dialoghi",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Alterna automaticamente voce narrante e battute tra virgolette",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = prefs.dualVoiceEnabled,
                            onCheckedChange = viewModel::setDualVoiceEnabled,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    var sliderSpeechRate by remember(prefs.speechRate) { mutableStateOf(prefs.speechRate) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Velocità di lettura",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = String.format(Locale.ROOT, "%.2fx", sliderSpeechRate),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Slider(
                        value = sliderSpeechRate,
                        onValueChange = { raw ->
                            sliderSpeechRate = ((raw * 20f).roundToLong() / 20f).coerceIn(0.75f, 2.0f)
                        },
                        onValueChangeFinished = {
                            viewModel.setSpeechRate(sliderSpeechRate)
                        },
                        valueRange = 0.75f..2.0f,
                    )
                }
            }

            item {
                SettingsSectionCard(title = "Riproduzione audio") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Modalità Streaming PCM",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Invia i campioni audio in un flusso continuo eliminando i micro-stacchi tra i blocchi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = prefs.pcmStreamingEnabled,
                            onCheckedChange = viewModel::setPcmStreamingEnabled,
                        )
                    }
                }
            }

            item {
                SettingsSectionCard(title = "Pause di punteggiatura e paragrafi") {
                    Text(
                        text = "Regola la durata delle pause (in millisecondi) dopo ogni segno di punteggiatura e tra un paragrafo e l'altro.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))

                    PauseSliderItem(
                        label = "Virgola, punto e virgola, due punti (, ; :)",
                        valueMs = prefs.pauseClauseMs,
                        maxMs = 600L,
                        stepMs = 20L,
                        onChange = { viewModel.updatePauseSettings(clauseMs = it) },
                    )
                    PauseSliderItem(
                        label = "Punto fermo (.)",
                        valueMs = prefs.pauseSentenceMs,
                        maxMs = 800L,
                        stepMs = 20L,
                        onChange = { viewModel.updatePauseSettings(sentenceMs = it) },
                    )
                    PauseSliderItem(
                        label = "Esclamativo e interrogativo (! ?)",
                        valueMs = prefs.pauseExclamationQuestionMs,
                        maxMs = 1000L,
                        stepMs = 20L,
                        onChange = { viewModel.updatePauseSettings(exclamationQuestionMs = it) },
                    )
                    PauseSliderItem(
                        label = "Cambio battuta nei dialoghi",
                        valueMs = prefs.pauseDialogueTurnMs,
                        maxMs = 1000L,
                        stepMs = 20L,
                        onChange = { viewModel.updatePauseSettings(dialogueTurnMs = it) },
                    )
                    PauseSliderItem(
                        label = "Puntini di sospensione (...)",
                        valueMs = prefs.pauseEllipsisMs,
                        maxMs = 1200L,
                        stepMs = 20L,
                        onChange = { viewModel.updatePauseSettings(ellipsisMs = it) },
                    )
                    PauseSliderItem(
                        label = "Fine paragrafo",
                        valueMs = prefs.pauseParagraphMs,
                        maxMs = 1200L,
                        stepMs = 20L,
                        onChange = { viewModel.updatePauseSettings(paragraphMs = it) },
                    )
                    PauseSliderItem(
                        label = "Titolo capitolo",
                        valueMs = prefs.pauseChapterTitleMs,
                        maxMs = 1800L,
                        stepMs = 50L,
                        onChange = { viewModel.updatePauseSettings(chapterTitleMs = it) },
                    )
                }
            }
        }
    }

    if (showSavePresetDialog) {
        SavePresetDialog(
            onDismiss = { showSavePresetDialog = false },
            onSave = { name ->
                viewModel.saveCustomPreset(name)
                showSavePresetDialog = false
                scope.launch {
                    snackbarHostState.showSnackbar("Preset \"$name\" salvato")
                }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun PauseSliderItem(
    label: String,
    valueMs: Long,
    maxMs: Long,
    stepMs: Long,
    onChange: (Long) -> Unit,
) {
    var localValueMs by remember(valueMs) { mutableStateOf(valueMs) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${localValueMs} ms",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Slider(
            value = localValueMs.toFloat(),
            onValueChange = { raw ->
                localValueMs = (((raw / stepMs).roundToLong()) * stepMs).coerceIn(0L, maxMs)
            },
            onValueChangeFinished = {
                onChange(localValueMs)
            },
            valueRange = 0f..maxMs.toFloat(),
        )
    }
}

@Composable
private fun SavePresetDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var presetName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
        title = { Text("Nuovo preset di lettura") },
        text = {
            OutlinedTextField(
                value = presetName,
                onValueChange = { presetName = it },
                label = { Text("Nome del preset") },
                placeholder = { Text("Es. Lettura serale") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(presetName.trim()) },
                enabled = presetName.trim().isNotEmpty(),
            ) {
                Text("Salva")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla")
            }
        },
    )
}
