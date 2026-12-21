package com.example.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.LineNoteEntity
import com.example.reader.ReaderBlock
import com.example.reader.TappedWordContext
import com.example.reader.WordContextExtractor
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.toPalette
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val HOLD_VISUAL_DELAY_MS = 110L
private val WORD_TOKEN_REGEX = Regex("[A-Za-z][A-Za-z'’-]*")

private data class HoldProgressIndicatorState(
    val word: String,
    val progress: Float
)

@OptIn(FlowPreview::class)
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.readerSettings.collectAsStateWithLifecycle()
    val savedWords by viewModel.savedWordsSet.collectAsStateWithLifecycle()
    val notesForBook by viewModel.notesForBook.collectAsStateWithLifecycle()
    val notesByBlockKey by viewModel.notesByBlockKey.collectAsStateWithLifecycle()
    val palette = settings.themeMode.toPalette()
    val fontFamily = remember(settings.selectedFontKey, settings.customFonts) {
        viewModel.fontManager.resolveFontFamily(settings.selectedFontKey)
    }
    val holdDurationMs = settings.holdToDefineMs.toLong()
    val holdLabel = remember(holdDurationMs) {
        if (holdDurationMs % 1000L == 0L) "${holdDurationMs / 1000L}s"
        else String.format("%.1fs", holdDurationMs / 1000f)
    }

    val snackbarHostState = remember { SnackbarHostState() }
    var holdIndicator by remember { mutableStateOf<HoldProgressIndicatorState?>(null) }

    // Scrubber drag preview state
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(state.fontMessage) {
        val msg = state.fontMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFontMessage()
        }
    }

    BackHandler {
        when {
            state.editingNoteTarget != null -> viewModel.dismissLineNoteEditor()
            state.showBookNotesSheet -> viewModel.closeBookNotesSheet()
            state.showContentsSheet -> viewModel.closeContentsSheet()
            state.showAppearanceSheet -> viewModel.setAppearanceSheetVisible(false)
            else -> {
                viewModel.flushPositionNow()
                onBack()
            }
        }
    }

    val parsedBook = state.parsedBook
    val chapters = parsedBook?.chapters.orEmpty()
    val currentChapter = chapters.getOrNull(state.currentChapterIndex)
    val isPdf = state.book?.format.equals("PDF", ignoreCase = true)

    val listState = rememberLazyListState()
    val headerItemsCount = if (currentChapter != null && (state.currentChapterIndex > 0 || (chapters.size > 1 && isPdf))) 1 else 0

    // Dynamically track the most recent heading visible while scrolling
    val activeHeadingSubtitle by remember(currentChapter, headerItemsCount) {
        derivedStateOf {
            val ch = currentChapter ?: return@derivedStateOf ""
            val currentBlock = (listState.firstVisibleItemIndex - headerItemsCount).coerceAtLeast(0)
            var found: String? = null
            for (i in currentBlock.coerceAtMost(ch.blocks.lastIndex) downTo 0) {
                val blk = ch.blocks[i]
                if (blk is ReaderBlock.Heading && blk.plainText.isNotBlank()) {
                    found = blk.plainText.trim()
                    break
                }
            }
            found ?: ch.title
        }
    }

    // Execute explicit jump requests for chapter, TOC item, heading, or saved position
    LaunchedEffect(state.scrollRequest?.requestId, currentChapter?.index) {
        val req = state.scrollRequest ?: return@LaunchedEffect
        val ch = currentChapter ?: return@LaunchedEffect
        if (req.chapterIndex != ch.index) return@LaunchedEffect
        val targetListIndex = (req.blockIndex + headerItemsCount)
            .coerceIn(0, (ch.blocks.size + headerItemsCount - 1).coerceAtLeast(0))
        listState.scrollToItem(targetListIndex, req.scrollOffset.coerceAtLeast(0))
        viewModel.consumeScrollRequest(req.requestId)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        when {
            state.isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = palette.accent)
                        Text(
                            text = "Preparing your book…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted
                        )
                    }
                }
            }

            state.loadError != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Could not open book",
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.text
                        )
                        Text(
                            text = state.loadError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted
                        )
                    }
                }
            }

            isPdf && state.pdfViewMode == PdfViewMode.ORIGINAL -> {
                PdfOriginalViewer(
                    filePath = state.book?.filePath.orEmpty(),
                    pageIndex = state.currentChapterIndex,
                    backgroundColor = palette.background,
                    mutedColor = palette.muted,
                    onSingleTap = { viewModel.toggleChrome() }
                )
            }

            currentChapter != null -> {
                // Save exact reading position as user scrolls
                LaunchedEffect(listState, currentChapter.index, headerItemsCount) {
                    snapshotFlow {
                        listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                    }
                        .distinctUntilChanged()
                        .debounce(350L)
                        .collect { (rawIdx, off) ->
                            val blockIdx = (rawIdx - headerItemsCount).coerceAtLeast(0)
                            viewModel.updateScrollPosition(
                                firstVisibleItemIndex = blockIdx,
                                scrollOffset = off,
                                totalItemsInChapter = currentChapter.blocks.size
                            )
                        }
                }

                DisposableEffect(currentChapter.index, headerItemsCount) {
                    onDispose {
                        val blockIdx = (listState.firstVisibleItemIndex - headerItemsCount).coerceAtLeast(0)
                        viewModel.updateScrollPosition(
                            firstVisibleItemIndex = blockIdx,
                            scrollOffset = listState.firstVisibleItemScrollOffset,
                            totalItemsInChapter = currentChapter.blocks.size
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { viewModel.toggleChrome() })
                        },
                    contentAlignment = Alignment.TopCenter
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 700.dp),
                        contentPadding = PaddingValues(
                            start = settings.horizontalMarginDp.dp,
                            end = settings.horizontalMarginDp.dp,
                            top = 86.dp,
                            bottom = 136.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Top inline navigation strip (Previous chapter or PDF page label)
                        if (state.currentChapterIndex > 0 || (chapters.size > 1 && isPdf)) {
                            item(key = "chapter_top_strip_${currentChapter.index}") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (state.currentChapterIndex > 0) {
                                        val prev = chapters[state.currentChapterIndex - 1]
                                        Surface(
                                            onClick = { viewModel.goToChapter(prev.index, 0) },
                                            shape = RoundedCornerShape(10.dp),
                                            color = palette.surface.copy(alpha = 0.85f),
                                            border = BorderStroke(1.dp, palette.divider),
                                            modifier = Modifier.testTag("inline_prev_chapter_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.NavigateBefore,
                                                    contentDescription = null,
                                                    tint = palette.accent,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = prev.title,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = palette.muted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.widthIn(max = 200.dp)
                                                )
                                            }
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.width(1.dp))
                                    }

                                    if (isPdf && chapters.size > 1) {
                                        Text(
                                            text = "PAGE ${state.currentChapterIndex + 1} / ${chapters.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.muted
                                        )
                                    }
                                }
                            }
                        }

                        itemsIndexed(
                            items = currentChapter.blocks,
                            key = { idx, _ -> "${currentChapter.index}_$idx" }
                        ) { blockIdx, block ->
                            val blockNote = notesByBlockKey[currentChapter.index to blockIdx]
                            ReaderBlockItem(
                                block = block,
                                fontFamily = fontFamily,
                                fontSizeSp = settings.fontSizeSp,
                                lineHeightMultiplier = settings.lineHeightMultiplier,
                                textColor = palette.text,
                                mutedColor = palette.muted,
                                surfaceColor = palette.surface,
                                accentColor = palette.accent,
                                quoteBarColor = palette.quoteBar,
                                dividerColor = palette.divider,
                                savedWords = savedWords,
                                highlightSavedWords = settings.highlightSavedWords,
                                holdDurationMs = holdDurationMs,
                                noteModeEnabled = state.noteModeEnabled,
                                existingNote = blockNote,
                                onTapForNote = { snippet ->
                                    viewModel.openLineNoteEditor(currentChapter.index, blockIdx, snippet)
                                },
                                onWordHeld = { ctx -> viewModel.onWordHeldForLookup(ctx, blockIdx) },
                                onToggleChrome = viewModel::toggleChrome,
                                onHoldProgressChanged = { holdIndicator = it }
                            )
                        }

                        if (state.currentChapterIndex < chapters.lastIndex) {
                            item(key = "next_chapter_cta_${currentChapter.index}") {
                                Spacer(modifier = Modifier.height(14.dp))
                                Surface(
                                    onClick = { viewModel.goToChapter(state.currentChapterIndex + 1, 0) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = palette.surface,
                                    border = BorderStroke(1.dp, palette.divider),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("inline_next_chapter_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (isPdf) "NEXT PAGE" else "NEXT CHAPTER",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.accent
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = chapters[state.currentChapterIndex + 1].title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = palette.text,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            Icons.AutoMirrored.Filled.NavigateNext,
                                            contentDescription = null,
                                            tint = palette.accent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Top Floating Hold-to-Define Progress Pill (never obscured by thumb!)
        AnimatedVisibility(
            visible = holdIndicator != null,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 64.dp, start = 24.dp, end = 24.dp)
        ) {
            holdIndicator?.let { info ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.5.dp, palette.accent.copy(alpha = 0.55f)),
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(min = 210.dp, max = 300.dp)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                progress = { info.progress },
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.5.dp,
                                color = palette.accent,
                                trackColor = palette.divider
                            )
                            Text(
                                text = "Hold to define “${info.word}”",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        LinearProgressIndicator(
                            progress = { info.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = palette.accent,
                            trackColor = palette.divider
                        )
                    }
                }
            }
        }

        // Top Distraction-Free Toolbar
        AnimatedVisibility(
            visible = state.chromeVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = palette.surface.copy(alpha = 0.97f),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                viewModel.flushPositionNow()
                                onBack()
                            },
                            modifier = Modifier.testTag("reader_back_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Library",
                                tint = palette.text
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = parsedBook != null) {
                                    viewModel.openContentsSheet(ContentsTab.CHAPTERS)
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = state.book?.title ?: "Reader",
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (activeHeadingSubtitle.isNotBlank()) {
                                Text(
                                    text = activeHeadingSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (isPdf) {
                            Surface(
                                onClick = { viewModel.togglePdfMode() },
                                shape = RoundedCornerShape(10.dp),
                                color = palette.accent.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .testTag("pdf_mode_toggle")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (state.pdfViewMode == PdfViewMode.REFLOW) {
                                            Icons.Outlined.PictureAsPdf
                                        } else {
                                            Icons.Outlined.Description
                                        },
                                        contentDescription = "Toggle PDF mode",
                                        tint = palette.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (state.pdfViewMode == PdfViewMode.REFLOW) "Original" else "Reflow",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.accent
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { viewModel.toggleNoteMode() },
                            modifier = Modifier.testTag("reader_note_mode_button")
                        ) {
                            Icon(
                                Icons.Outlined.EditNote,
                                contentDescription = if (state.noteModeEnabled) "Exit note mode" else "Add line note",
                                tint = if (state.noteModeEnabled) palette.accent else palette.text
                            )
                        }

                        IconButton(
                            onClick = { viewModel.openBookNotesSheet() },
                            modifier = Modifier.testTag("reader_book_notes_button")
                        ) {
                            Icon(
                                Icons.Outlined.StickyNote2,
                                contentDescription = "Book notes (${notesForBook.size})",
                                tint = if (notesForBook.isNotEmpty()) palette.accent else palette.text
                            )
                        }

                        IconButton(
                            onClick = { viewModel.openContentsSheet(ContentsTab.CHAPTERS) },
                            enabled = parsedBook != null,
                            modifier = Modifier.testTag("reader_contents_button")
                        ) {
                            Icon(
                                Icons.Outlined.FormatListBulleted,
                                contentDescription = "Contents, chapters, and headings",
                                tint = palette.text
                            )
                        }

                        IconButton(
                            onClick = { viewModel.setAppearanceSheetVisible(true) },
                            modifier = Modifier.testTag("reader_appearance_button")
                        ) {
                            Icon(
                                Icons.Outlined.TextFields,
                                contentDescription = "Reader appearance",
                                tint = palette.text
                            )
                        }
                    }
                    HorizontalDivider(color = palette.divider)
                }
            }
        }

        // Bottom Navigation Toolbar with Scrubber Slider + Contents Pill + Prev/Next
        AnimatedVisibility(
            visible = state.chromeVisible && !state.isLoading && state.loadError == null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = palette.surface.copy(alpha = 0.97f),
                shadowElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                    HorizontalDivider(color = palette.divider)

                    if (chapters.size > 1) {
                        val sliderPos = if (isScrubbing) scrubValue else state.currentChapterIndex.toFloat()
                        val previewChapter = chapters.getOrNull(sliderPos.roundToInt().coerceIn(0, chapters.lastIndex))

                        if (isScrubbing && previewChapter != null) {
                            Text(
                                text = "${if (isPdf) "Page" else "Ch"} ${previewChapter.index + 1}: ${previewChapter.title}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .padding(top = 8.dp)
                            )
                        }

                        Slider(
                            value = sliderPos,
                            onValueChange = {
                                isScrubbing = true
                                scrubValue = it
                            },
                            onValueChangeFinished = {
                                val target = scrubValue.roundToInt().coerceIn(0, chapters.lastIndex)
                                isScrubbing = false
                                viewModel.goToChapter(target, 0)
                            },
                            valueRange = 0f..chapters.lastIndex.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.divider
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(34.dp)
                                .testTag("reader_chapter_scrubber")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { viewModel.goToChapter(state.currentChapterIndex - 1, 0) },
                            enabled = state.currentChapterIndex > 0,
                            modifier = Modifier.testTag("reader_prev_chapter")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.NavigateBefore,
                                contentDescription = if (isPdf) "Previous page" else "Previous chapter",
                                tint = if (state.currentChapterIndex > 0) palette.text else palette.muted.copy(alpha = 0.35f)
                            )
                        }

                        Surface(
                            onClick = {
                                val defaultTab = if (chapters.size <= 1 && (parsedBook?.headings?.isNotEmpty() == true)) {
                                    ContentsTab.HEADINGS
                                } else ContentsTab.CHAPTERS
                                viewModel.openContentsSheet(defaultTab)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = palette.background.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, palette.divider),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp)
                                .testTag("reader_bottom_contents_pill")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                val unitLabel = if (isPdf) "Page" else "Ch"
                                Text(
                                    text = "$unitLabel ${state.currentChapterIndex + 1} / ${chapters.size.coerceAtLeast(1)}  ·  ${state.progressPercent}%  ·  Contents",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (state.noteModeEnabled) "Note mode ON — tap a line to annotate" else "Hold any word $holdLabel to define",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = if (state.noteModeEnabled) palette.accent else palette.muted,
                                    maxLines = 1
                                )
                            }
                        }

                        IconButton(
                            onClick = { viewModel.goToChapter(state.currentChapterIndex + 1, 0) },
                            enabled = state.currentChapterIndex < chapters.lastIndex,
                            modifier = Modifier.testTag("reader_next_chapter")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.NavigateNext,
                                contentDescription = if (isPdf) "Next page" else "Next chapter",
                                tint = if (state.currentChapterIndex < chapters.lastIndex) palette.text else palette.muted.copy(alpha = 0.35f)
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 112.dp)
        )
    }

    if (state.showContentsSheet && parsedBook != null) {
        ReaderContentsSheet(
            parsedBook = parsedBook,
            isPdf = isPdf,
            currentChapterIndex = state.currentChapterIndex,
            initialTab = state.contentsInitialTab,
            palette = palette,
            onDismiss = viewModel::closeContentsSheet,
            onJumpToChapter = { chapterIdx, blockIdx ->
                viewModel.goToChapter(chapterIdx, blockIdx)
            }
        )
    }

    if (state.showAppearanceSheet) {
        ReaderAppearanceSheet(
            settings = settings,
            fontManager = viewModel.fontManager,
            onDismiss = { viewModel.setAppearanceSheetVisible(false) },
            onSelectTheme = viewModel::setReaderTheme,
            onFontSizeChange = viewModel::setFontSize,
            onLineHeightChange = viewModel::setLineHeight,
            onMarginChange = viewModel::setHorizontalMargin,
            onHighlightSavedWordsChange = viewModel::setHighlightSavedWords,
            onSelectFont = viewModel::setSelectedFont,
            onImportFont = viewModel::importCustomFont,
            onDeleteCustomFont = viewModel::deleteCustomFont
        )
    }

    if (state.showBookNotesSheet) {
        BookNotesSheet(
            notes = notesForBook,
            isPdf = isPdf,
            onDismiss = viewModel::closeBookNotesSheet,
            onJumpToNote = { note -> viewModel.goToChapter(note.chapterIndex, note.blockIndex) },
            onDeleteNote = viewModel::deleteLineNote
        )
    }

    state.editingNoteTarget?.let { target ->
        LineNoteEditorSheet(
            target = target,
            onDismiss = viewModel::dismissLineNoteEditor,
            onSave = viewModel::saveLineNote,
            onDelete = viewModel::deleteLineNote
        )
    }

    WordLookupBottomSheet(
        state = state.lookupState,
        onDismiss = viewModel::dismissLookupSheet,
        onRedefine = { word, sentence, existingId, chIdx, blkIdx ->
            viewModel.redefineWithGroq(word, sentence, existingId, chIdx, blkIdx)
        },
        onUndoDelete = viewModel::undoSavedWord,
        onRetry = { word, sentence, chIdx, blkIdx ->
            viewModel.redefineWithGroq(word, sentence, null, chIdx, blkIdx)
        },
        onAddNoteOnLine = { chIdx, blkIdx, snippet ->
            viewModel.openLineNoteEditor(chIdx, blkIdx, snippet)
        },
        onOpenSettings = onOpenSettings
    )
}

@Composable
private fun ReaderBlockItem(
    block: ReaderBlock,
    fontFamily: FontFamily,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    textColor: Color,
    mutedColor: Color,
    surfaceColor: Color,
    accentColor: Color,
    quoteBarColor: Color,
    dividerColor: Color,
    savedWords: Set<String>,
    highlightSavedWords: Boolean,
    holdDurationMs: Long,
    noteModeEnabled: Boolean,
    existingNote: LineNoteEntity?,
    onTapForNote: (String) -> Unit,
    onWordHeld: (TappedWordContext) -> Unit,
    onToggleChrome: () -> Unit,
    onHoldProgressChanged: (HoldProgressIndicatorState?) -> Unit
) {
    val blockSnippet = when (block) {
        is ReaderBlock.Heading -> block.plainText
        is ReaderBlock.Paragraph -> block.plainText
        is ReaderBlock.Quote -> block.plainText
        is ReaderBlock.ListItem -> block.plainText
        else -> ""
    }
    val onTapBlock: () -> Unit = if (noteModeEnabled && blockSnippet.isNotBlank()) {
        { onTapForNote(blockSnippet) }
    } else {
        onToggleChrome
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (block) {
            is ReaderBlock.Heading -> {
                val scale = when (block.level) {
                    1 -> 1.55f
                    2 -> 1.28f
                    3 -> 1.12f
                    else -> 1.04f
                }
                val topPad = if (block.level <= 2) 10.dp else 4.dp
                HoldToDefineText(
                    annotated = block.text,
                    plainText = block.plainText,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = (fontSizeSp * scale).sp,
                        lineHeight = (fontSizeSp * scale * 1.28f).sp,
                        fontWeight = FontWeight.Bold,
                        color = textColor
                    ),
                    highlightColor = accentColor.copy(alpha = 0.24f),
                    savedHighlightColor = accentColor.copy(alpha = 0.14f),
                    savedWords = savedWords,
                    highlightSavedWords = highlightSavedWords,
                    holdDurationMs = holdDurationMs,
                    onWordHeld = onWordHeld,
                    onToggleChrome = onTapBlock,
                    onHoldProgressChanged = onHoldProgressChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = topPad)
                )
            }

            is ReaderBlock.Paragraph -> {
                HoldToDefineText(
                    annotated = block.text,
                    plainText = block.plainText,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
                        color = textColor
                    ),
                    highlightColor = accentColor.copy(alpha = 0.24f),
                    savedHighlightColor = accentColor.copy(alpha = 0.14f),
                    savedWords = savedWords,
                    highlightSavedWords = highlightSavedWords,
                    holdDurationMs = holdDurationMs,
                    onWordHeld = onWordHeld,
                    onToggleChrome = onTapBlock,
                    onHoldProgressChanged = onHoldProgressChanged,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is ReaderBlock.Quote -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(surfaceColor.copy(alpha = 0.65f))
                        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(36.dp)
                            .background(quoteBarColor, RoundedCornerShape(2.dp))
                            .align(Alignment.CenterVertically)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    HoldToDefineText(
                        annotated = block.text,
                        plainText = block.plainText,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = (fontSizeSp * 0.96f).sp,
                            lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
                            fontStyle = FontStyle.Italic,
                            color = mutedColor
                        ),
                        highlightColor = accentColor.copy(alpha = 0.24f),
                        savedHighlightColor = accentColor.copy(alpha = 0.14f),
                        savedWords = savedWords,
                        highlightSavedWords = highlightSavedWords,
                        holdDurationMs = holdDurationMs,
                        onWordHeld = onWordHeld,
                        onToggleChrome = onTapBlock,
                        onHoldProgressChanged = onHoldProgressChanged,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            is ReaderBlock.ListItem -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = block.marker,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
                            fontWeight = FontWeight.SemiBold,
                            color = quoteBarColor
                        ),
                        modifier = Modifier.padding(end = 10.dp)
                    )
                    HoldToDefineText(
                        annotated = block.text,
                        plainText = block.plainText,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
                            color = textColor
                        ),
                        highlightColor = accentColor.copy(alpha = 0.24f),
                        savedHighlightColor = accentColor.copy(alpha = 0.14f),
                        savedWords = savedWords,
                        highlightSavedWords = highlightSavedWords,
                        holdDurationMs = holdDurationMs,
                        onWordHeld = onWordHeld,
                        onToggleChrome = onTapBlock,
                        onHoldProgressChanged = onHoldProgressChanged,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            is ReaderBlock.CodeBlock -> {
                Surface(
                    color = surfaceColor,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = block.code,
                        style = TextStyle(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = (fontSizeSp * 0.8f).coerceAtLeast(12f).sp,
                            lineHeight = (fontSizeSp * 1.25f).sp,
                            color = textColor
                        ),
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            ReaderBlock.Divider -> {
                HorizontalDivider(
                    color = dividerColor,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }

        if (existingNote != null) {
            Surface(
                onClick = { onTapForNote(blockSnippet) },
                shape = RoundedCornerShape(10.dp),
                color = accentColor.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.30f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Outlined.StickyNote2,
                        contentDescription = "Saved note",
                        tint = accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = existingNote.noteText,
                        style = MaterialTheme.typography.bodySmall,
                        color = textColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HoldToDefineText(
    annotated: AnnotatedString,
    plainText: String,
    style: TextStyle,
    highlightColor: Color,
    savedHighlightColor: Color,
    savedWords: Set<String>,
    highlightSavedWords: Boolean,
    holdDurationMs: Long,
    onWordHeld: (TappedWordContext) -> Unit,
    onToggleChrome: () -> Unit,
    onHoldProgressChanged: (HoldProgressIndicatorState?) -> Unit,
    modifier: Modifier = Modifier
) {
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var highlightedRange by remember { mutableStateOf<IntRange?>(null) }
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()

    val baseAnnotated = remember(annotated, plainText, savedWords, highlightSavedWords, savedHighlightColor) {
        if (!highlightSavedWords || savedWords.isEmpty() || plainText.isBlank()) {
            annotated
        } else {
            val matches = WORD_TOKEN_REGEX.findAll(plainText)
                .filter { savedWords.contains(it.value.lowercase().trim('\'', '’', '-')) }
                .toList()
            if (matches.isEmpty()) {
                annotated
            } else {
                buildAnnotatedString {
                    append(annotated)
                    matches.forEach { m ->
                        val start = m.range.first.coerceAtLeast(0)
                        val end = (m.range.last + 1).coerceAtMost(annotated.length)
                        if (start < end) {
                            addStyle(
                                SpanStyle(
                                    background = savedHighlightColor,
                                    textDecoration = TextDecoration.Underline
                                ),
                                start,
                                end
                            )
                        }
                    }
                }
            }
        }
    }

    val displayedText = remember(baseAnnotated, highlightedRange, highlightColor) {
        val range = highlightedRange
        if (range == null || range.first < 0 || range.last >= baseAnnotated.length) {
            baseAnnotated
        } else {
            buildAnnotatedString {
                append(baseAnnotated)
                addStyle(
                    SpanStyle(background = highlightColor),
                    range.first,
                    (range.last + 1).coerceAtMost(baseAnnotated.length)
                )
            }
        }
    }

    Text(
        text = displayedText,
        style = style,
        onTextLayout = { layoutResult = it },
        modifier = modifier.pointerInput(plainText, holdDurationMs, onToggleChrome) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val downPos = down.position
                val layout = layoutResult

                // Identify whether press began on a real word
                val wordCtx = if (layout != null && plainText.isNotBlank()) {
                    val line = layout.getLineForVerticalPosition(downPos.y)
                    val lineLeft = layout.getLineLeft(line)
                    val lineRight = layout.getLineRight(line)
                    if (downPos.x in (lineLeft - 6f)..(lineRight + 10f)) {
                        val charOffset = layout.getOffsetForPosition(downPos)
                        WordContextExtractor.extractAtOffset(plainText, charOffset)
                    } else null
                } else null

                var holdTriggered = false
                var movedBeyondSlop = false
                var holdJob: Job? = null
                val visualDelayMs = HOLD_VISUAL_DELAY_MS.coerceAtMost(holdDurationMs / 3L)

                if (wordCtx != null) {
                    holdJob = scope.launch {
                        val startNanos = withFrameNanos { it }
                        while (!movedBeyondSlop && !holdTriggered) {
                            val nowNanos = withFrameNanos { it }
                            val elapsedMs = (nowNanos - startNanos) / 1_000_000L
                            if (elapsedMs >= visualDelayMs) {
                                highlightedRange = wordCtx.startIndex until wordCtx.endIndex
                                val denom = (holdDurationMs - visualDelayMs).coerceAtLeast(1L).toFloat()
                                val frac = ((elapsedMs - visualDelayMs).toFloat() / denom).coerceIn(0f, 1f)
                                onHoldProgressChanged(
                                    HoldProgressIndicatorState(
                                        word = wordCtx.cleanedWord,
                                        progress = frac
                                    )
                                )
                            }
                            if (elapsedMs >= holdDurationMs) {
                                holdTriggered = true
                                highlightedRange = null
                                onHoldProgressChanged(null)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onWordHeld(wordCtx)
                                break
                            }
                        }
                    }
                }

                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            if (holdTriggered) {
                                change?.consume()
                            } else if (!movedBeyondSlop) {
                                onToggleChrome()
                            }
                            break
                        }
                        val dx = change.position.x - downPos.x
                        val dy = change.position.y - downPos.y
                        if (hypot(dx, dy) > viewConfig.touchSlop) {
                            movedBeyondSlop = true
                            holdJob?.cancel()
                            highlightedRange = null
                            onHoldProgressChanged(null)
                        }
                        if (holdTriggered) {
                            change.consume()
                        }
                    }
                } finally {
                    holdJob?.cancel()
                    highlightedRange = null
                    onHoldProgressChanged(null)
                }
            }
        }
    )
}
