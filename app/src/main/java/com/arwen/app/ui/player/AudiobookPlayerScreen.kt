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
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.VerticalAlignCenter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.arwen.core.database.preferences.ReaderTheme
import com.arwen.core.player.ReaderSentence
import com.arwen.core.player.SleepTimerOption
import com.arwen.core.tts.ItalianVoice
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private data class ReaderPalette(
    val background: Color,
    val text: Color,
    val activeBg: Color,
    val activeText: Color,
    val accentBar: Color,
)

@Composable
private fun rememberReaderPalette(theme: ReaderTheme): ReaderPalette = when (theme) {
    ReaderTheme.SYSTEM -> ReaderPalette(
        background = MaterialTheme.colorScheme.background,
        text = MaterialTheme.colorScheme.onBackground,
        activeBg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        activeText = MaterialTheme.colorScheme.onSecondaryContainer,
        accentBar = MaterialTheme.colorScheme.secondary,
    )
    ReaderTheme.PAPER -> ReaderPalette(
        background = Color(0xFFFAF6EE),
        text = Color(0xFF1F1B16),
        activeBg = Color(0xFFFFE5CA),
        activeText = Color(0xFF3B1E00),
        accentBar = Color(0xFFB86B21),
    )
    ReaderTheme.SEPIA -> ReaderPalette(
        background = Color(0xFFF1E4CC),
        text = Color(0xFF3E2D1C),
        activeBg = Color(0xFFE0C8A0),
        activeText = Color(0xFF2B1C0E),
        accentBar = Color(0xFF8C5319),
    )
    ReaderTheme.OLED_DARK -> ReaderPalette(
        background = Color(0xFF000000),
        text = Color(0xFFE4DFD5),
        activeBg = Color(0xFF261E14),
        activeText = Color(0xFFF6C78A),
        accentBar = Color(0xFFF2B576),
    )
}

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
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showBookmarkDialog by remember { mutableStateOf(false) }
    var carModeEnabled by remember { mutableStateOf(false) }
    var showVoiceMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showSleepMenu by remember { mutableStateOf(false) }

    val palette = rememberReaderPalette(state.readerTheme)

    LaunchedEffect(state.currentSentenceIndex, state.autoScrollEnabled, state.sentences.size) {
        if (state.autoScrollEnabled && !carModeEnabled && state.currentSentenceIndex in state.sentences.indices) {
            listState.animateScrollToItem(
                index = state.currentSentenceIndex,
                scrollOffset = -120,
            )
        }
    }

    LaunchedEffect(state.errorMessage) {
        val err = state.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err)
        viewModel.dismissErrorMessage()
    }

    LaunchedEffect(state.actionMessage) {
        val msg = state.actionMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissActionMessage()
    }

    if (carModeEnabled) {
        CarModeScreen(
            bookTitle = state.book?.title ?: "",
            chapterTitle = state.currentChapter?.title ?: "",
            coverPath = state.book?.coverPath,
            remainingFormatted = formatRemainingDuration(state.estimatedChapterRemainingMs),
            isPlaying = state.isPlaying,
            isSynthesizing = state.isSynthesizing,
            canGoNextChapter = state.currentChapterIndex < state.flatChapters.lastIndex,
            onTogglePlayPause = viewModel::togglePlayPause,
            onSeekBack15 = viewModel::seekBackward15s,
            onSeekForward30 = viewModel::seekForward30s,
            onNextChapter = viewModel::nextChapter,
            onAddBookmark = {
                viewModel.addBookmark("Modalità Guida")
                coroutineScope.launch { snackbarHostState.showSnackbar("Segnalibro salvato") }
            },
            snackbarHostState = snackbarHostState,
            onExitCarMode = { carModeEnabled = false },
        )
        return
    }

    Scaffold(
        containerColor = palette.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Torna alla libreria",
                            tint = palette.text,
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = state.book?.title ?: "Caricamento...",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = state.currentChapter?.title ?: "",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.text.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { carModeEnabled = true }) {
                        Icon(
                            imageVector = Icons.Rounded.DirectionsCar,
                            contentDescription = "Modalità Guida",
                            tint = palette.text,
                        )
                    }
                    IconButton(onClick = { showAppearanceSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.FormatSize,
                            contentDescription = "Aspetto testo",
                            tint = palette.text,
                        )
                    }
                    IconButton(onClick = viewModel::toggleAutoScroll) {
                        Icon(
                            imageVector = Icons.Rounded.VerticalAlignCenter,
                            contentDescription = "Auto-scorrimento",
                            tint = if (state.autoScrollEnabled) palette.accentBar else palette.text.copy(alpha = 0.5f),
                        )
                    }
                    IconButton(onClick = { showBookmarksSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Bookmarks,
                            contentDescription = "Segnalibri",
                            tint = palette.text,
                        )
                    }
                    IconButton(onClick = { showChaptersSheet = true }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                            contentDescription = "Indice capitoli",
                            tint = palette.text,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.background,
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
                    "Frase ${state.currentSentenceIndex + 1}/${state.sentences.size}"
                } else {
                    ""
                },
                remainingLabel = formatRemainingDuration(state.estimatedChapterRemainingMs),
                totalPercent = (state.totalProgression * 100.0).toInt().coerceIn(0, 100),
                canGoPrevChapter = state.currentChapterIndex > 0,
                canGoNextChapter = state.currentChapterIndex < state.flatChapters.lastIndex,
                activeVoice = state.activeVoice,
                dualVoiceEnabled = state.dualVoiceEnabled,
                speechRate = state.speechRate,
                sleepTimerOption = state.sleepTimerOption,
                sleepTimerRemainingMs = state.sleepTimerRemainingMs,
                pregenerationProgress = state.pregenerationProgress,
                isExportingChapter = state.isExportingChapter,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSeekBack15 = viewModel::seekBackward15s,
                onSeekForward30 = viewModel::seekForward30s,
                onPrevChapter = viewModel::previousChapter,
                onNextChapter = viewModel::nextChapter,
                onOpenVoiceMenu = { showVoiceMenu = true },
                onToggleDualVoice = viewModel::toggleDualVoice,
                onOpenSpeedMenu = { showSpeedMenu = true },
                onOpenSleepMenu = { showSleepMenu = true },
                onTogglePregenerate = {
                    if (state.pregenerationProgress != null) {
                        viewModel.cancelPregeneration()
                    } else {
                        viewModel.pregenerateCurrentChapter()
                    }
                },
                onExportM4a = viewModel::exportCurrentChapterToM4a,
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
                .background(palette.background)
                .padding(innerPadding),
        ) {
            if (state.isLoadingBook) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (state.sentences.isEmpty()) {
                Text(
                    text = "Nessun contenuto testuale rilevato in questa sezione.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.text.copy(alpha = 0.7f),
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
                            dualVoiceEnabled = state.dualVoiceEnabled,
                            palette = palette,
                            fontSizeSp = state.readerFontSizeSp,
                            lineHeightMultiplier = state.readerLineHeightMultiplier,
                            useSerifFont = state.readerUseSerifFont,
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

    if (showAppearanceSheet) {
        ReaderAppearanceBottomSheet(
            currentTheme = state.readerTheme,
            fontSizeSp = state.readerFontSizeSp,
            lineHeightMultiplier = state.readerLineHeightMultiplier,
            useSerifFont = state.readerUseSerifFont,
            onSelectTheme = viewModel::setReaderTheme,
            onChangeFontSize = viewModel::setReaderFontSizeSp,
            onChangeLineHeight = viewModel::setReaderLineHeightMultiplier,
            onToggleSerif = viewModel::toggleReaderSerifFont,
            onDismiss = { showAppearanceSheet = false },
        )
    }

    if (showBookmarkDialog) {
        AddBookmarkDialog(
            onConfirm = { note ->
                viewModel.addBookmark(note)
                showBookmarkDialog = false
                coroutineScope.launch { snackbarHostState.showSnackbar("Segnalibro salvato") }
            },
            onDismiss = { showBookmarkDialog = false },
        )
    }
}

@Composable
private fun SynchronizedSentenceItem(
    sentence: ReaderSentence,
    isActive: Boolean,
    dualVoiceEnabled: Boolean,
    palette: ReaderPalette,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    useSerifFont: Boolean,
    onTapToRead: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (isActive) palette.activeBg else palette.background,
        label = "sentenceHighlight",
    )
    val fontFamily = if (useSerifFont) FontFamily.Serif else FontFamily.SansSerif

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
                    .background(palette.accentBar),
            )
            Spacer(modifier = Modifier.width(10.dp))
        }

        Text(
            text = sentence.displayText,
            style = if (sentence.isHeading) {
                MaterialTheme.typography.titleLarge.copy(
                    fontFamily = fontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = (fontSizeSp + 4f).sp,
                    lineHeight = ((fontSizeSp + 4f) * lineHeightMultiplier).sp,
                )
            } else {
                MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = fontFamily,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
                    fontStyle = if (dualVoiceEnabled && sentence.isDialogue) FontStyle.Italic else FontStyle.Normal,
                )
            },
            color = if (isActive) palette.activeText else palette.text,
        )
    }
}

@Composable
private fun CarModeScreen(
    bookTitle: String,
    chapterTitle: String,
    coverPath: String?,
    remainingFormatted: String,
    isPlaying: Boolean,
    isSynthesizing: Boolean,
    canGoNextChapter: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekBack15: () -> Unit,
    onSeekForward30: () -> Unit,
    onNextChapter: () -> Unit,
    onAddBookmark: () -> Unit,
    snackbarHostState: SnackbarHostState,
    onExitCarMode: () -> Unit,
) {
    val coverFile = remember(coverPath) {
        coverPath?.let { File(it) }?.takeIf { it.isFile }
    }
    Surface(
        color = Color(0xFF0A0D12),
        contentColor = Color(0xFFF5F2EA),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (coverFile != null) {
                AsyncImage(
                    model = coverFile,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.50f,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(24.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = null,
                        tint = Color(0xFFF2B576),
                    )
                    Text(
                        text = "Modalità Guida",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF2B576),
                    )
                }
                IconButton(onClick = onExitCarMode) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Esci da Modalità Guida",
                        tint = Color.White,
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = bookTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = chapterTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFFB8C0CC),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (remainingFormatted.isNotEmpty()) {
                    Text(
                        text = remainingFormatted,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFFF2B576),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = onSeekBack15,
                    modifier = Modifier.size(92.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color(0xFF1F2633),
                        contentColor = Color.White,
                    ),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "-15s", modifier = Modifier.size(34.dp))
                        Text("-15s", fontWeight = FontWeight.Bold)
                    }
                }

                FilledIconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(120.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color(0xFFF2B576),
                        contentColor = Color(0xFF14181F),
                    ),
                ) {
                    if (isSynthesizing && !isPlaying) {
                        CircularProgressIndicator(
                            color = Color(0xFF14181F),
                            modifier = Modifier.size(44.dp),
                            strokeWidth = 4.dp,
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pausa" else "Riproduci",
                            modifier = Modifier.size(64.dp),
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onSeekForward30,
                    modifier = Modifier.size(92.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color(0xFF1F2633),
                        contentColor = Color.White,
                    ),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Forward30, contentDescription = "+30s", modifier = Modifier.size(34.dp))
                        Text("+30s", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onAddBookmark,
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1F2633),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Segnalibro", fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onNextChapter,
                    enabled = canGoNextChapter,
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1F2633),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cap. succ.", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp),
        )
        }
    }
}

@Composable
private fun PlayerControlDock(
    isPlaying: Boolean,
    isSynthesizing: Boolean,
    chapterProgress: Float,
    sentenceLabel: String,
    remainingLabel: String,
    totalPercent: Int,
    canGoPrevChapter: Boolean,
    canGoNextChapter: Boolean,
    activeVoice: ItalianVoice,
    dualVoiceEnabled: Boolean,
    speechRate: Float,
    sleepTimerOption: SleepTimerOption,
    sleepTimerRemainingMs: Long?,
    pregenerationProgress: Float?,
    isExportingChapter: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekBack15: () -> Unit,
    onSeekForward30: () -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onOpenVoiceMenu: () -> Unit,
    onToggleDualVoice: () -> Unit,
    onOpenSpeedMenu: () -> Unit,
    onOpenSleepMenu: () -> Unit,
    onTogglePregenerate: () -> Unit,
    onExportM4a: () -> Unit,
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
                    text = if (remainingLabel.isNotEmpty()) "$sentenceLabel • $remainingLabel" else sentenceLabel,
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

                FilterChip(
                    selected = dualVoiceEnabled,
                    onClick = onToggleDualVoice,
                    label = { Text("Doppia voce") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.TheaterComedy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )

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
                    selected = pregenerationProgress != null,
                    onClick = onTogglePregenerate,
                    label = {
                        Text(
                            if (pregenerationProgress != null) {
                                "Offline ${(pregenerationProgress * 100).toInt()}%"
                            } else {
                                "Prepara offline"
                            },
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.DownloadForOffline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )

                FilterChip(
                    selected = isExportingChapter,
                    onClick = onExportM4a,
                    enabled = !isExportingChapter,
                    label = { Text(if (isExportingChapter) "Esporto..." else "Esporta .m4a") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.IosShare,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )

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

private fun formatRemainingDuration(remainingMs: Long): String {
    if (remainingMs <= 0L) return ""
    val totalMin = ((remainingMs + 59_999L) / 60_000L).toInt()
    return if (totalMin >= 60) {
        val h = totalMin / 60
        val m = totalMin % 60
        "~${h}h ${m}m rimanenti"
    } else {
        "~$totalMin min rimanenti"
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
