package com.arwen.app.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerticalAlignCenter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arwen.core.player.ReaderSentence
import com.arwen.core.player.SleepTimerOption
import com.arwen.core.tts.ItalianVoice
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobookPlayerScreen(
    onBack: () -> Unit,
    viewModel: AudiobookPlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.playerState.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var showChaptersSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showBookmarkDialog by remember { mutableStateOf(false) }
    var showVoiceMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showSleepMenu by remember { mutableStateOf(false) }

    // Scorrimento automatico sincronizzato alla frase attiva
    LaunchedEffect(state.currentSentenceIndex, state.autoScrollEnabled, state.sentences.size) {
        if (state.autoScrollEnabled && state.currentSentenceIndex in state.sentences.indices) {
            listState.animateScrollToItem(
                index = state.currentSentenceIndex,
                scrollOffset = -120,
            )
        }
    }

    LaunchedEffect(state.errorMessage) {
        val err = state.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Torna alla libreria",
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = state.book?.title ?: "Caricamento...",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = state.currentChapter?.title ?: "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::toggleAutoScroll) {
                        Icon(
                            imageVector = Icons.Rounded.VerticalAlignCenter,
                            contentDescription = "Auto-scorrimento",
                            tint = if (state.autoScrollEnabled) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    IconButton(onClick = { showBookmarksSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Bookmarks,
                            contentDescription = "Segnalibri",
                        )
                    }
                    IconButton(onClick = { showChaptersSheet = true }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                            contentDescription = "Indice capitoli",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            PlayerControlDock(
                isPlaying = state.isPlaying,
                isSynthesizing = state.isSynthesizing,
                chapterProgress = state.chapterProgressFraction,
                sentenceLabel = if (state.sentences.isNotEmpty()) {
                    "Frase ${state.currentSentenceIndex + 1} di ${state.sentences.size}"
                } else {
                    ""
                },
                totalPercent = (state.totalProgression * 100.0).toInt().coerceIn(0, 100),
                canGoPrevChapter = state.currentChapterIndex > 0,
                canGoNextChapter = state.currentChapterIndex < state.flatChapters.lastIndex,
                activeVoice = state.activeVoice,
                speechRate = state.speechRate,
                sleepTimerOption = state.sleepTimerOption,
                sleepTimerRemainingMs = state.sleepTimerRemainingMs,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSeekBack15 = viewModel::seekBackward15s,
                onSeekForward30 = viewModel::seekForward30s,
                onPrevChapter = viewModel::previousChapter,
                onNextChapter = viewModel::nextChapter,
                onOpenVoiceMenu = { showVoiceMenu = true },
                onOpenSpeedMenu = { showSpeedMenu = true },
                onOpenSleepMenu = { showSleepMenu = true },
                onAddBookmark = { showBookmarkDialog = true },
                voiceMenu = {
                    DropdownMenu(
                        expanded = showVoiceMenu,
                        onDismissRequest = { showVoiceMenu = false },
                    ) {
                        ItalianVoice.entries.forEach { voice ->
                            DropdownMenuItem(
                                text = { Text("${voice.displayName} — ${voice.description}") },
                                onClick = {
                                    viewModel.setVoice(voice)
                                    showVoiceMenu = false
                                },
                            )
                        }
                    }
                },
                speedMenu = {
                    DropdownMenu(
                        expanded = showSpeedMenu,
                        onDismissRequest = { showSpeedMenu = false },
                    ) {
                        listOf(0.75f, 0.90f, 1.0f, 1.15f, 1.30f, 1.50f, 1.75f, 2.0f).forEach { speed ->
                            DropdownMenuItem(
                                text = { Text(String.format(Locale.ITALIAN, "%.2fx", speed)) },
                                onClick = {
                                    viewModel.setSpeechRate(speed)
                                    showSpeedMenu = false
                                },
                            )
                        }
                    }
                },
                sleepMenu = {
                    DropdownMenu(
                        expanded = showSleepMenu,
                        onDismissRequest = { showSleepMenu = false },
                    ) {
                        SleepTimerOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    viewModel.setSleepTimer(option)
                                    showSleepMenu = false
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (state.isLoadingBook) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                )
            } else if (state.sentences.isEmpty()) {
                Text(
                    text = "Nessun contenuto testuale rilevato in questa sezione.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = state.sentences,
                        key = { it.index },
                    ) { sentence ->
                        SynchronizedSentenceItem(
                            sentence = sentence,
                            isActive = sentence.index == state.currentSentenceIndex,
                            onTapToRead = { viewModel.playSentence(sentence.index) },
                        )
                    }
                }
            }
        }
    }

    if (showChaptersSheet) {
        ChaptersBottomSheet(
            chapters = state.flatChapters,
            currentChapterIndex = state.currentChapterIndex,
            onSelectChapter = viewModel::selectChapter,
            onDismiss = { showChaptersSheet = false },
        )
    }

    if (showBookmarksSheet) {
        BookmarksBottomSheet(
            bookmarks = bookmarks,
            onSelectBookmark = viewModel::jumpToBookmark,
            onDeleteBookmark = viewModel::deleteBookmark,
            onDismiss = { showBookmarksSheet = false },
        )
    }

    if (showBookmarkDialog) {
        AddBookmarkDialog(
            onConfirm = { note ->
                viewModel.addBookmark(note)
                showBookmarkDialog = false
                coroutineScope.launch {
                    snackbarHostState.showSnackbar("Segnalibro salvato")
                }
            },
            onDismiss = { showBookmarkDialog = false },
        )
    }
}

@Composable
private fun SynchronizedSentenceItem(
    sentence: ReaderSentence,
    isActive: Boolean,
    onTapToRead: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.background
        },
        label = "sentenceHighlight",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .clickable(onClick = onTapToRead)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (isActive) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.secondary),
            )
            Spacer(modifier = Modifier.width(10.dp))
        }

        Text(
            text = sentence.displayText,
            style = if (sentence.isHeading) {
                MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    lineHeight = 30.sp,
                )
            } else {
                MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 18.sp,
                    lineHeight = 28.sp,
                )
            },
            color = if (isActive) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onBackground
            },
        )
    }
}

@Composable
private fun PlayerControlDock(
    isPlaying: Boolean,
    isSynthesizing: Boolean,
    chapterProgress: Float,
    sentenceLabel: String,
    totalPercent: Int,
    canGoPrevChapter: Boolean,
    canGoNextChapter: Boolean,
    activeVoice: ItalianVoice,
    speechRate: Float,
    sleepTimerOption: SleepTimerOption,
    sleepTimerRemainingMs: Long?,
    onTogglePlayPause: () -> Unit,
    onSeekBack15: () -> Unit,
    onSeekForward30: () -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onOpenVoiceMenu: () -> Unit,
    onOpenSpeedMenu: () -> Unit,
    onOpenSleepMenu: () -> Unit,
    onAddBookmark: () -> Unit,
    voiceMenu: @Composable () -> Unit,
    speedMenu: @Composable () -> Unit,
    sleepMenu: @Composable () -> Unit,
) {
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = sentenceLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Libro: $totalPercent%",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { chapterProgress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPrevChapter, enabled = canGoPrevChapter) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Capitolo precedente")
                }
                IconButton(onClick = onSeekBack15) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "-15s")
                        Text("-15s", style = MaterialTheme.typography.labelSmall)
                    }
                }
                FilledIconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(62.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    if (isSynthesizing && !isPlaying) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pausa" else "Riproduci",
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }
                IconButton(onClick = onSeekForward30) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Forward30, contentDescription = "+30s")
                        Text("+30s", style = MaterialTheme.typography.labelSmall)
                    }
                }
                IconButton(onClick = onNextChapter, enabled = canGoNextChapter) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Capitolo successivo")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    FilterChip(
                        selected = true,
                        onClick = onOpenVoiceMenu,
                        label = { Text(activeVoice.displayName) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    voiceMenu()
                }

                Box {
                    FilterChip(
                        selected = speechRate != 1.0f,
                        onClick = onOpenSpeedMenu,
                        label = { Text(String.format(Locale.ITALIAN, "%.2fx", speechRate)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    speedMenu()
                }

                Box {
                    val sleepLabel = when {
                        sleepTimerOption == SleepTimerOption.OFF -> "Sleep"
                        sleepTimerOption == SleepTimerOption.END_OF_CHAPTER -> "Fine cap."
                        sleepTimerRemainingMs != null -> "${(sleepTimerRemainingMs / 60_000L) + 1}m"
                        else -> sleepTimerOption.label
                    }
                    FilterChip(
                        selected = sleepTimerOption != SleepTimerOption.OFF,
                        onClick = onOpenSleepMenu,
                        label = { Text(sleepLabel) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                    sleepMenu()
                }

                FilterChip(
                    selected = false,
                    onClick = onAddBookmark,
                    label = { Text("Segnalibro") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun AddBookmarkDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Aggiungi segnalibro") },
        text = {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Nota opzionale") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(note) }) {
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
