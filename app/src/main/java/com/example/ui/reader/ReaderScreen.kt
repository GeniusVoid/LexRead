package com.example.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.OpenWith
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.LineNoteEntity
import com.example.reader.ReaderBlock
import com.example.reader.TappedWordContext
import com.example.reader.WordContextExtractor
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ReaderPalette
import com.example.ui.theme.highlightSwatchColor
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

private data class CachedWordToken(
    val normalized: String,
    val start: Int,
    val end: Int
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
    val blockNotesByKey by viewModel.blockNotesByKey.collectAsStateWithLifecycle()
    val highlightsByBlockKey by viewModel.highlightsByBlockKey.collectAsStateWithLifecycle()
    val palette = settings.themeMode.toPalette()
    val fontFamily = remember(settings.selectedFontKey, settings.customFonts) {
        viewModel.fontManager.resolveFontFamily(settings.selectedFontKey)
    }
    val holdDurationMs = settings.holdToDefineMs.toLong()
    val holdLabel = remember(holdDurationMs) {
        if (holdDurationMs % 1000L == 0L) "${holdDurationMs / 1000L}s"
        else String.format("%.1fs", holdDurationMs / 1000f)
    }

    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    // Isolated MutableState read only inside HoldProgressPill to avoid recomposing ReaderScreen at 60–120fps
    val holdIndicatorState = remember { mutableStateOf<HoldProgressIndicatorState?>(null) }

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

    LaunchedEffect(state.snackbarEvent?.eventId) {
        val ev = state.snackbarEvent ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = ev.message,
            actionLabel = if (ev.canUndoDelete) "Undo" else null,
            duration = if (ev.canUndoDelete) SnackbarDuration.Long else SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed && ev.canUndoDelete) {
            viewModel.undoDeleteNote()
        }
        viewModel.clearSnackbarEvent()
    }

    BackHandler {
        when {
            state.editingNoteTarget != null -> viewModel.dismissLineNoteEditor()
            state.activeSelection != null -> viewModel.clearActiveSelection()
            state.selectedHighlight != null -> viewModel.selectExistingHighlight(null)
            state.showBookNotesSheet -> viewModel.closeBookNotesSheet()
            state.showContentsSheet -> viewModel.closeContentsSheet()
            state.showAppearanceSheet -> viewModel.setAppearanceSheetVisible(false)
            state.annotationMode != AnnotationMode.OFF -> viewModel.setAnnotationMode(AnnotationMode.OFF)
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
    val isPdfOriginal = isPdf && state.pdfViewMode == PdfViewMode.ORIGINAL

    val listState = rememberLazyListState()
    val headerItemsCount = if (currentChapter != null && (state.currentChapterIndex > 0 || (chapters.size > 1 && isPdf))) 1 else 0

    // Pre-index headings in current chapter for O(log H) lookup during scroll
    val chapterHeadingIndex = remember(currentChapter) {
        currentChapter?.blocks.orEmpty().mapIndexedNotNull { idx, blk ->
            if (blk is ReaderBlock.Heading && blk.plainText.isNotBlank()) idx to blk.plainText.trim() else null
        }
    }

    val activeHeadingSubtitle by remember(currentChapter, headerItemsCount, chapterHeadingIndex) {
        derivedStateOf {
            val ch = currentChapter ?: return@derivedStateOf ""
            val currentBlock = (listState.firstVisibleItemIndex - headerItemsCount).coerceAtLeast(0)
            var lo = 0
            var hi = chapterHeadingIndex.lastIndex
            var found: String? = null
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val (hIdx, hText) = chapterHeadingIndex[mid]
                if (hIdx <= currentBlock) {
                    found = hText
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            found ?: ch.title
        }
    }

    // Execute explicit jump requests for chapter, TOC item, heading, note, or saved position
    LaunchedEffect(state.scrollRequest?.requestId, currentChapter?.index) {
        val req = state.scrollRequest ?: return@LaunchedEffect
        val ch = currentChapter ?: return@LaunchedEffect
        if (req.chapterIndex != ch.index) return@LaunchedEffect
        val targetListIndex = (req.blockIndex + headerItemsCount)
            .coerceIn(0, (ch.blocks.size + headerItemsCount - 1).coerceAtLeast(0))
        listState.scrollToItem(targetListIndex, req.scrollOffset.coerceAtLeast(0))
        viewModel.consumeScrollRequest(req.requestId)
    }

    val topListPadding = if (state.annotationMode != AnnotationMode.OFF) 132.dp else 86.dp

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

            isPdfOriginal -> {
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
                            top = topListPadding,
                            bottom = 160.dp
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
                            val key = currentChapter.index to blockIdx
                            val blockNote = blockNotesByKey[key]
                            val blockHighlights = highlightsByBlockKey[key].orEmpty()
                            val blockSelection = state.activeSelection?.takeIf {
                                it.chapterIndex == currentChapter.index && it.blockIndex == blockIdx
                            }
                            ReaderBlockItem(
                                block = block,
                                chapterIndex = currentChapter.index,
                                blockIndex = blockIdx,
                                fontFamily = fontFamily,
                                fontSizeSp = settings.fontSizeSp,
                                lineHeightMultiplier = settings.lineHeightMultiplier,
                                palette = palette,
                                savedWords = savedWords,
                                highlightSavedWords = settings.highlightSavedWords,
                                holdDurationMs = holdDurationMs,
                                annotationMode = state.annotationMode,
                                activeHighlightColor = state.activeHighlightColor,
                                blockNote = blockNote,
                                highlights = blockHighlights,
                                activeSelection = blockSelection,
                                onTapBlockForNote = { snippet ->
                                    viewModel.openLineNoteEditor(currentChapter.index, blockIdx, snippet)
                                },
                                onTapExistingHighlight = { hl ->
                                    viewModel.selectExistingHighlight(hl)
                                },
                                onQuickHighlight = { s, e, plain ->
                                    viewModel.saveQuickHighlight(
                                        chapterIndex = currentChapter.index,
                                        blockIndex = blockIdx,
                                        startOffset = s,
                                        endOffset = e,
                                        plainText = plain,
                                        colorKey = state.activeHighlightColor
                                    )
                                },
                                onCustomSelectStart = { s, e, plain, awaitingSecond ->
                                    viewModel.startCustomSelection(
                                        chapterIndex = currentChapter.index,
                                        blockIndex = blockIdx,
                                        startOffset = s,
                                        endOffset = e,
                                        plainText = plain,
                                        awaitingSecondTap = awaitingSecond
                                    )
                                },
                                onCustomSelectUpdate = { s, e ->
                                    viewModel.updateActiveSelectionRange(s, e, awaitingSecondTap = false)
                                },
                                onEditNote = { note ->
                                    viewModel.openLineNoteEditor(
                                        chapterIndex = note.chapterIndex,
                                        blockIndex = note.blockIndex,
                                        lineSnippet = note.lineSnippet,
                                        startOffset = note.startOffset,
                                        endOffset = note.endOffset,
                                        existingNote = note
                                    )
                                },
                                onWordHeld = { ctx -> viewModel.onWordHeldForLookup(ctx, blockIdx) },
                                onToggleChrome = viewModel::toggleChrome,
                                onHoldProgressChanged = { holdIndicatorState.value = it }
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

        // Top Floating Hold-to-Define Progress Pill (isolated recomposition scope)
        HoldProgressPill(
            stateHolder = holdIndicatorState,
            palette = palette,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 64.dp, start = 24.dp, end = 24.dp)
        )

        // Persistent Annotation Mode Strip (visible even when chrome is hidden!)
        AnimatedVisibility(
            visible = state.annotationMode != AnnotationMode.OFF && !isPdfOriginal,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(
                    top = if (state.chromeVisible) 64.dp else 10.dp,
                    start = 12.dp,
                    end = 12.dp
                )
        ) {
            AnnotationModeBar(
                mode = state.annotationMode,
                activeColor = state.activeHighlightColor,
                palette = palette,
                awaitingSecondTap = state.activeSelection?.awaitingSecondTap == true,
                onSelectMode = viewModel::setAnnotationMode,
                onSelectColor = viewModel::setActiveHighlightColor,
                onDone = { viewModel.setAnnotationMode(AnnotationMode.OFF) }
            )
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

                        if (!isPdfOriginal) {
                            IconButton(
                                onClick = { viewModel.toggleNoteMode() },
                                modifier = Modifier.testTag("reader_note_mode_button")
                            ) {
                                Icon(
                                    Icons.Outlined.BorderColor,
                                    contentDescription = if (state.noteModeEnabled) "Exit highlight & note mode" else "Highlight & note mode",
                                    tint = if (state.noteModeEnabled) palette.accent else palette.text
                                )
                            }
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

        // Floating Selection Action Bar (for active custom highlight selection)
        val activeSel = state.activeSelection
        AnimatedVisibility(
            visible = activeSel != null && !activeSel.awaitingSecondTap,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(
                    bottom = if (state.chromeVisible) 108.dp else 18.dp,
                    start = 12.dp,
                    end = 12.dp
                )
        ) {
            if (activeSel != null) {
                SelectionFloatingBar(
                    palette = palette,
                    activeColor = state.activeHighlightColor,
                    snippet = activeSel.snippet,
                    onHighlightColor = { colorKey -> viewModel.saveHighlightFromSelection(colorKey) },
                    onAddNote = { viewModel.openHighlightNoteFromSelection() },
                    onDefine = {
                        val wordCtx = WordContextExtractor.extractAtOffset(activeSel.plainText, activeSel.startOffset)
                        if (wordCtx != null) {
                            val selectedText = activeSel.snippet
                            val wordCount = selectedText.split(Regex("\\s+")).count { it.isNotBlank() }
                            val ctxToLookup = if (wordCount in 1..3 && selectedText.length <= 42) {
                                wordCtx.copy(
                                    cleanedWord = selectedText,
                                    normalizedWord = selectedText.lowercase(),
                                    startIndex = activeSel.startOffset,
                                    endIndex = activeSel.endOffset
                                )
                            } else wordCtx
                            viewModel.clearActiveSelection()
                            viewModel.onWordHeldForLookup(ctxToLookup, activeSel.blockIndex)
                        }
                    },
                    onCopy = {
                        clipboardManager.setText(AnnotatedString(activeSel.snippet))
                        viewModel.clearActiveSelection()
                    },
                    onDismiss = viewModel::clearActiveSelection
                )
            }
        }

        // Floating Mini-Toolbar for Existing Highlight (tap to recolor, note, extend, copy, delete)
        val selectedHl = state.selectedHighlight
        AnimatedVisibility(
            visible = selectedHl != null && activeSel == null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(
                    bottom = if (state.chromeVisible) 108.dp else 18.dp,
                    start = 12.dp,
                    end = 12.dp
                )
        ) {
            if (selectedHl != null) {
                ExistingHighlightToolbar(
                    highlight = selectedHl,
                    palette = palette,
                    onChangeColor = { colorKey -> viewModel.updateHighlightColor(selectedHl.id, colorKey) },
                    onEditNote = {
                        viewModel.openLineNoteEditor(
                            chapterIndex = selectedHl.chapterIndex,
                            blockIndex = selectedHl.blockIndex,
                            lineSnippet = selectedHl.lineSnippet,
                            startOffset = selectedHl.startOffset,
                            endOffset = selectedHl.endOffset,
                            existingNote = selectedHl
                        )
                    },
                    onExtend = {
                        val plain = viewModel.blockTextAt(selectedHl.chapterIndex, selectedHl.blockIndex)
                        if (plain.isNotBlank()) {
                            viewModel.startCustomSelection(
                                chapterIndex = selectedHl.chapterIndex,
                                blockIndex = selectedHl.blockIndex,
                                startOffset = selectedHl.startOffset,
                                endOffset = selectedHl.endOffset,
                                plainText = plain,
                                awaitingSecondTap = false,
                                editingHighlightId = selectedHl.id
                            )
                        }
                    },
                    onCopy = {
                        val textToCopy = if (selectedHl.hasNoteText) {
                            "“${selectedHl.lineSnippet}”\n\nNote: ${selectedHl.noteText}"
                        } else selectedHl.lineSnippet
                        clipboardManager.setText(AnnotatedString(textToCopy))
                        viewModel.selectExistingHighlight(null)
                    },
                    onDelete = { viewModel.deleteLineNote(selectedHl.id) },
                    onDismiss = { viewModel.selectExistingHighlight(null) }
                )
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
                                    text = when (state.annotationMode) {
                                        AnnotationMode.SENTENCE -> "Tap any sentence to highlight"
                                        AnnotationMode.PARAGRAPH_NOTE -> "Tap any paragraph to add a note"
                                        AnnotationMode.CUSTOM_SELECT -> "Tap start & end word to select"
                                        AnnotationMode.OFF -> "Hold word $holdLabel to define · Tap pen to highlight"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = if (state.noteModeEnabled) palette.accent else palette.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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
                .padding(bottom = if (activeSel != null || selectedHl != null) 172.dp else 112.dp)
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
            bookTitle = state.book?.title ?: "Book",
            notes = notesForBook,
            isPdf = isPdf,
            palette = palette,
            onDismiss = viewModel::closeBookNotesSheet,
            onJumpToNote = { note -> viewModel.goToChapter(note.chapterIndex, note.blockIndex) },
            onEditNote = { note ->
                viewModel.openLineNoteEditor(
                    chapterIndex = note.chapterIndex,
                    blockIndex = note.blockIndex,
                    lineSnippet = note.lineSnippet,
                    startOffset = note.startOffset,
                    endOffset = note.endOffset,
                    existingNote = note
                )
            },
            onDeleteNote = viewModel::deleteLineNote
        )
    }

    state.editingNoteTarget?.let { target ->
        LineNoteEditorSheet(
            target = target,
            palette = palette,
            onDismiss = viewModel::dismissLineNoteEditor,
            onSave = { text, colorKey, tag -> viewModel.saveLineNote(text, colorKey, tag) },
            onRemoveNoteKeepHighlight = viewModel::removeNoteTextKeepHighlight,
            onDelete = viewModel::deleteLineNote
        )
    }

    WordLookupBottomSheet(
        state = state.lookupState,
        palette = palette,
        activeHighlightColor = state.activeHighlightColor,
        onDismiss = viewModel::dismissLookupSheet,
        onRedefine = { word, sentence, existingId, chIdx, blkIdx, wStart, wEnd ->
            viewModel.redefineWithGroq(word, sentence, existingId, chIdx, blkIdx, wStart, wEnd)
        },
        onUndoDelete = viewModel::undoSavedWord,
        onRetry = { word, sentence, chIdx, blkIdx, wStart, wEnd ->
            viewModel.redefineWithGroq(word, sentence, null, chIdx, blkIdx, wStart, wEnd)
        },
        onHighlightSentence = { chIdx, blkIdx, wStart, wEnd, colorKey ->
            viewModel.highlightSentenceForLookupWord(chIdx, blkIdx, wStart, wEnd, colorKey)
        },
        onSelectSpan = { chIdx, blkIdx, wStart, wEnd ->
            viewModel.startSelectSpanFromLookupWord(chIdx, blkIdx, wStart, wEnd)
        },
        onAddNoteOnLine = { chIdx, blkIdx, wStart, wEnd, fallback ->
            viewModel.openNoteForLookupWord(chIdx, blkIdx, wStart, wEnd, fallback)
        },
        onOpenSettings = onOpenSettings
    )
}

@Composable
private fun HoldProgressPill(
    stateHolder: MutableState<HoldProgressIndicatorState?>,
    palette: ReaderPalette,
    modifier: Modifier = Modifier
) {
    val info = stateHolder.value
    AnimatedVisibility(
        visible = info != null,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (info != null) {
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
}

@Composable
private fun AnnotationModeBar(
    mode: AnnotationMode,
    activeColor: String,
    palette: ReaderPalette,
    awaitingSecondTap: Boolean,
    onSelectMode: (AnnotationMode) -> Unit,
    onSelectColor: (String) -> Unit,
    onDone: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface.copy(alpha = 0.98f),
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("annotation_mode_bar")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LineNoteEntity.ALL_COLORS.forEach { key ->
                    val swatch = highlightSwatchColor(key, palette.isDark)
                    val selected = activeColor.equals(key, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(swatch.copy(alpha = if (selected) 1f else 0.6f))
                            .border(
                                width = if (selected) 2.dp else 0.dp,
                                color = if (selected) palette.text else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { onSelectColor(key) }
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                listOf(
                    AnnotationMode.SENTENCE to "Sentence",
                    AnnotationMode.PARAGRAPH_NOTE to "Note",
                    AnnotationMode.CUSTOM_SELECT to "Select"
                ).forEach { (m, label) ->
                    val active = mode == m
                    Surface(
                        onClick = { onSelectMode(m) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (active) palette.accent else palette.background.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, if (active) palette.accent else palette.divider)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (active) (if (palette.isDark) Color(0xFF101010) else Color.White) else palette.text,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                Surface(
                    onClick = onDone,
                    shape = RoundedCornerShape(8.dp),
                    color = palette.divider.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.text,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (awaitingSecondTap) {
                Text(
                    text = "Now tap the ending word in this paragraph (or drag handles)",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = palette.accent
                )
            }
        }
    }
}

@Composable
private fun SelectionFloatingBar(
    palette: ReaderPalette,
    activeColor: String,
    snippet: String,
    onHighlightColor: (String) -> Unit,
    onAddNote: () -> Unit,
    onDefine: () -> Unit,
    onCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surface.copy(alpha = 0.99f),
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
        shadowElevation = 8.dp,
        modifier = Modifier.testTag("selection_floating_bar")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                LineNoteEntity.ALL_COLORS.forEach { key ->
                    val swatch = highlightSwatchColor(key, palette.isDark)
                    val isCurrent = activeColor.equals(key, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(
                                width = if (isCurrent) 2.dp else 0.dp,
                                color = if (isCurrent) palette.text else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { onHighlightColor(key) }
                    )
                }

                IconButton(onClick = onAddNote, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.EditNote, contentDescription = "Add note", tint = palette.accent, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onDefine, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = "Define", tint = palette.text, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCopy, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy", tint = palette.text, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cancel selection", tint = palette.muted, modifier = Modifier.size(18.dp))
                }
            }
            Text(
                text = "“$snippet”",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontStyle = FontStyle.Italic),
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 310.dp)
            )
        }
    }
}

@Composable
private fun ExistingHighlightToolbar(
    highlight: LineNoteEntity,
    palette: ReaderPalette,
    onChangeColor: (String) -> Unit,
    onEditNote: () -> Unit,
    onExtend: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val errorColor = if (palette.isDark) Color(0xFFFF8A80) else Color(0xFFB3261E)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.surface.copy(alpha = 0.99f),
        border = BorderStroke(1.dp, palette.highlightAccentFor(highlight.highlightColor).copy(alpha = 0.6f)),
        shadowElevation = 8.dp,
        modifier = Modifier.testTag("existing_highlight_toolbar")
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LineNoteEntity.ALL_COLORS.forEach { key ->
                val swatch = highlightSwatchColor(key, palette.isDark)
                val active = highlight.highlightColor.equals(key, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(swatch.copy(alpha = if (active) 1f else 0.7f))
                        .border(
                            width = if (active) 2.dp else 0.dp,
                            color = if (active) palette.text else Color.Transparent,
                            shape = CircleShape
                        )
                        .clickable { onChangeColor(key) }
                )
            }
            IconButton(onClick = onEditNote, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.EditNote, contentDescription = "Edit note", tint = palette.accent, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onExtend, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.OpenWith, contentDescription = "Adjust selection", tint = palette.text, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy", tint = palette.text, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete highlight", tint = errorColor, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = "Close", tint = palette.muted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ReaderBlockItem(
    block: ReaderBlock,
    chapterIndex: Int,
    blockIndex: Int,
    fontFamily: FontFamily,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    palette: ReaderPalette,
    savedWords: Set<String>,
    highlightSavedWords: Boolean,
    holdDurationMs: Long,
    annotationMode: AnnotationMode,
    activeHighlightColor: String,
    blockNote: LineNoteEntity?,
    highlights: List<LineNoteEntity>,
    activeSelection: ActiveTextSelection?,
    onTapBlockForNote: (String) -> Unit,
    onTapExistingHighlight: (LineNoteEntity) -> Unit,
    onQuickHighlight: (startOffset: Int, endOffset: Int, plainText: String) -> Unit,
    onCustomSelectStart: (startOffset: Int, endOffset: Int, plainText: String, awaitingSecondTap: Boolean) -> Unit,
    onCustomSelectUpdate: (startOffset: Int, endOffset: Int) -> Unit,
    onEditNote: (LineNoteEntity) -> Unit,
    onWordHeld: (TappedWordContext) -> Unit,
    onToggleChrome: () -> Unit,
    onHoldProgressChanged: (HoldProgressIndicatorState?) -> Unit
) {
    val blockSnippet = when (block) {
        is ReaderBlock.Heading -> block.plainText
        is ReaderBlock.Paragraph -> block.plainText
        is ReaderBlock.Quote -> block.plainText
        is ReaderBlock.ListItem -> block.plainText
        is ReaderBlock.CodeBlock -> block.code
        else -> ""
    }

    val spanNotesWithText = remember(highlights) { highlights.filter { it.hasNoteText } }
    val hasBlockNote = blockNote != null
    val gutterColor = if (hasBlockNote) {
        if (blockNote!!.highlightColor.isNotBlank()) palette.highlightAccentFor(blockNote.highlightColor)
        else palette.accent
    } else Color.Transparent

    val handleOffsetTap: (Int, String) -> Unit = { charOffset, plain ->
        when (annotationMode) {
            AnnotationMode.PARAGRAPH_NOTE -> {
                if (plain.isNotBlank()) onTapBlockForNote(plain)
            }
            AnnotationMode.SENTENCE -> {
                if (charOffset < 0) {
                    onToggleChrome()
                } else {
                    val existingAtTap = highlights.firstOrNull { charOffset in it.startOffset until it.endOffset }
                    if (existingAtTap != null) {
                        onTapExistingHighlight(existingAtTap)
                    } else if (plain.isNotBlank()) {
                        val range = WordContextExtractor.extractSentenceRange(plain, charOffset, (charOffset + 1).coerceAtMost(plain.length))
                        val s = range.first
                        val e = (range.last + 1).coerceAtMost(plain.length)
                        if (s < e) onQuickHighlight(s, e, plain)
                    }
                }
            }
            AnnotationMode.CUSTOM_SELECT -> {
                if (charOffset < 0) {
                    onToggleChrome()
                } else if (plain.isNotBlank()) {
                    val bounds = WordContextExtractor.extractWordBounds(plain, charOffset)
                        ?: (charOffset.coerceIn(0, plain.lastIndex) until (charOffset + 1).coerceAtMost(plain.length))
                    if (activeSelection != null && activeSelection.awaitingSecondTap) {
                        val s = minOf(activeSelection.startOffset, bounds.first)
                        val e = maxOf(activeSelection.endOffset, bounds.last + 1)
                        onCustomSelectUpdate(s, e)
                    } else {
                        onCustomSelectStart(bounds.first, bounds.last + 1, plain, true)
                    }
                }
            }
            AnnotationMode.OFF -> {
                val existingAtTap = if (charOffset >= 0) {
                    highlights.firstOrNull { charOffset in it.startOffset until it.endOffset }
                } else null
                if (existingAtTap != null) {
                    onTapExistingHighlight(existingAtTap)
                } else {
                    onToggleChrome()
                }
            }
        }
    }

    val containerTapModifier = if (annotationMode == AnnotationMode.PARAGRAPH_NOTE && blockSnippet.isNotBlank()) {
        Modifier.clickable { onTapBlockForNote(blockSnippet) }
    } else Modifier

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(containerTapModifier)
        ) {
            if (hasBlockNote) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(28.dp)
                        .align(Alignment.CenterVertically)
                        .background(gutterColor, RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            Box(modifier = Modifier.weight(1f)) {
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
                                color = palette.text
                            ),
                            palette = palette,
                            savedWords = savedWords,
                            highlightSavedWords = highlightSavedWords,
                            userHighlights = highlights,
                            activeSelection = activeSelection,
                            holdDurationMs = holdDurationMs,
                            onWordHeld = onWordHeld,
                            onTapAtOffset = { off -> handleOffsetTap(off, block.plainText) },
                            onUpdateSelection = onCustomSelectUpdate,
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
                                color = palette.text
                            ),
                            palette = palette,
                            savedWords = savedWords,
                            highlightSavedWords = highlightSavedWords,
                            userHighlights = highlights,
                            activeSelection = activeSelection,
                            holdDurationMs = holdDurationMs,
                            onWordHeld = onWordHeld,
                            onTapAtOffset = { off -> handleOffsetTap(off, block.plainText) },
                            onUpdateSelection = onCustomSelectUpdate,
                            onHoldProgressChanged = onHoldProgressChanged,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is ReaderBlock.Quote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.surface.copy(alpha = 0.65f))
                                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(36.dp)
                                    .background(palette.quoteBar, RoundedCornerShape(2.dp))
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
                                    color = palette.muted
                                ),
                                palette = palette,
                                savedWords = savedWords,
                                highlightSavedWords = highlightSavedWords,
                                userHighlights = highlights,
                                activeSelection = activeSelection,
                                holdDurationMs = holdDurationMs,
                                onWordHeld = onWordHeld,
                                onTapAtOffset = { off -> handleOffsetTap(off, block.plainText) },
                                onUpdateSelection = onCustomSelectUpdate,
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
                                    color = palette.quoteBar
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
                                    color = palette.text
                                ),
                                palette = palette,
                                savedWords = savedWords,
                                highlightSavedWords = highlightSavedWords,
                                userHighlights = highlights,
                                activeSelection = activeSelection,
                                holdDurationMs = holdDurationMs,
                                onWordHeld = onWordHeld,
                                onTapAtOffset = { off -> handleOffsetTap(off, block.plainText) },
                                onUpdateSelection = onCustomSelectUpdate,
                                onHoldProgressChanged = onHoldProgressChanged,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is ReaderBlock.CodeBlock -> {
                        Surface(
                            color = palette.surface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (annotationMode == AnnotationMode.PARAGRAPH_NOTE) {
                                        Modifier.clickable { onTapBlockForNote(block.code) }
                                    } else Modifier
                                )
                        ) {
                            Text(
                                text = block.code,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = (fontSizeSp * 0.8f).coerceAtLeast(12f).sp,
                                    lineHeight = (fontSizeSp * 1.25f).sp,
                                    color = palette.text
                                ),
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    ReaderBlock.Divider -> {
                        HorizontalDivider(
                            color = palette.divider,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Compact note pills below block (calm, non-intrusive, 1 line each)
        if (blockNote != null || spanNotesWithText.isNotEmpty()) {
            val allNotePills = buildList {
                if (blockNote != null) add(blockNote)
                addAll(spanNotesWithText)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                allNotePills.forEach { note ->
                    val pillAccent = if (note.highlightColor.isNotBlank()) {
                        palette.highlightAccentFor(note.highlightColor)
                    } else palette.accent
                    Surface(
                        onClick = { onEditNote(note) },
                        shape = RoundedCornerShape(8.dp),
                        color = pillAccent.copy(alpha = 0.09f),
                        border = BorderStroke(1.dp, pillAccent.copy(alpha = 0.28f)),
                        modifier = Modifier.widthIn(max = 520.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(pillAccent)
                            )
                            Text(
                                text = note.noteText,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = palette.text.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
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
    palette: ReaderPalette,
    savedWords: Set<String>,
    highlightSavedWords: Boolean,
    userHighlights: List<LineNoteEntity>,
    activeSelection: ActiveTextSelection?,
    holdDurationMs: Long,
    onWordHeld: (TappedWordContext) -> Unit,
    onTapAtOffset: (Int) -> Unit,
    onUpdateSelection: (startOffset: Int, endOffset: Int) -> Unit,
    onHoldProgressChanged: (HoldProgressIndicatorState?) -> Unit,
    modifier: Modifier = Modifier
) {
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var heldRange by remember { mutableStateOf<IntRange?>(null) }
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // Keep pointerInput stable across parent recompositions & mode changes
    val latestOnTap by rememberUpdatedState(onTapAtOffset)
    val latestOnWordHeld by rememberUpdatedState(onWordHeld)
    val latestOnHoldProgress by rememberUpdatedState(onHoldProgressChanged)
    val latestHoldDuration by rememberUpdatedState(holdDurationMs)
    val latestOnUpdateSelection by rememberUpdatedState(onUpdateSelection)
    val latestSelection by rememberUpdatedState(activeSelection)

    // Pre-tokenize once per block plainText so scrolling/vocab changes never re-run regex
    val cachedTokens = remember(plainText) {
        if (plainText.isBlank()) emptyList()
        else WORD_TOKEN_REGEX.findAll(plainText).map { m ->
            CachedWordToken(
                normalized = m.value.lowercase().trim('\'', '’', '-'),
                start = m.range.first,
                end = m.range.last + 1
            )
        }.toList()
    }

    val savedHighlightBg = palette.accent.copy(alpha = 0.11f)
    val baseAnnotated = remember(annotated, cachedTokens, savedWords, highlightSavedWords, savedHighlightBg, userHighlights, palette) {
        val hasSaved = highlightSavedWords && savedWords.isNotEmpty() && cachedTokens.isNotEmpty()
        val hasUserHl = userHighlights.isNotEmpty()
        if (!hasSaved && !hasUserHl) {
            annotated
        } else {
            buildAnnotatedString {
                append(annotated)
                if (hasSaved) {
                    cachedTokens.forEach { tok ->
                        if (savedWords.contains(tok.normalized)) {
                            val s = tok.start.coerceAtLeast(0)
                            val e = tok.end.coerceAtMost(annotated.length)
                            if (s < e) {
                                addStyle(
                                    SpanStyle(
                                        background = savedHighlightBg,
                                        textDecoration = TextDecoration.Underline
                                    ),
                                    s,
                                    e
                                )
                            }
                        }
                    }
                }
                if (hasUserHl) {
                    userHighlights.forEach { hl ->
                        val s = hl.startOffset.coerceIn(0, annotated.length)
                        val e = hl.endOffset.coerceIn(s, annotated.length)
                        if (s < e) {
                            addStyle(
                                SpanStyle(
                                    background = palette.highlightColorFor(hl.highlightColor)
                                ),
                                s,
                                e
                            )
                        }
                    }
                }
            }
        }
    }

    val activeHighlightColor = palette.accent.copy(alpha = 0.28f)
    val selectionBgColor = palette.accent.copy(alpha = 0.23f)
    val displayedText = remember(baseAnnotated, heldRange, activeSelection, activeHighlightColor, selectionBgColor) {
        val sel = activeSelection
        val range = heldRange
        if (sel == null && range == null) {
            baseAnnotated
        } else {
            buildAnnotatedString {
                append(baseAnnotated)
                if (sel != null) {
                    val s = sel.startOffset.coerceIn(0, baseAnnotated.length)
                    val e = sel.endOffset.coerceIn(s, baseAnnotated.length)
                    if (s < e) {
                        addStyle(SpanStyle(background = selectionBgColor), s, e)
                    }
                }
                if (range != null && range.first >= 0 && range.last < baseAnnotated.length) {
                    addStyle(
                        SpanStyle(background = activeHighlightColor),
                        range.first,
                        (range.last + 1).coerceAtMost(baseAnnotated.length)
                    )
                }
            }
        }
    }

    Box(modifier = modifier) {
        Text(
            text = displayedText,
            style = style,
            onTextLayout = { layoutResult = it },
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(plainText) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        val layout = layoutResult
                        val currentHoldMs = latestHoldDuration

                        val charOffset = if (layout != null && plainText.isNotBlank()) {
                            val line = layout.getLineForVerticalPosition(downPos.y)
                            val lineLeft = layout.getLineLeft(line)
                            val lineRight = layout.getLineRight(line)
                            if (downPos.x in (lineLeft - 8f)..(lineRight + 12f)) {
                                layout.getOffsetForPosition(downPos)
                            } else -1
                        } else -1

                        val wordCtx = if (charOffset >= 0) {
                            WordContextExtractor.extractAtOffset(plainText, charOffset)
                        } else null

                        var holdTriggered = false
                        var movedBeyondSlop = false
                        var holdJob: Job? = null
                        val visualDelayMs = HOLD_VISUAL_DELAY_MS.coerceAtMost(currentHoldMs / 3L)

                        if (wordCtx != null) {
                            holdJob = scope.launch {
                                val startNanos = withFrameNanos { it }
                                while (!movedBeyondSlop && !holdTriggered) {
                                    val nowNanos = withFrameNanos { it }
                                    val elapsedMs = (nowNanos - startNanos) / 1_000_000L
                                    if (elapsedMs >= visualDelayMs) {
                                        heldRange = wordCtx.startIndex until wordCtx.endIndex
                                        val denom = (currentHoldMs - visualDelayMs).coerceAtLeast(1L).toFloat()
                                        val frac = ((elapsedMs - visualDelayMs).toFloat() / denom).coerceIn(0f, 1f)
                                        latestOnHoldProgress(
                                            HoldProgressIndicatorState(
                                                word = wordCtx.cleanedWord,
                                                progress = frac
                                            )
                                        )
                                    }
                                    if (elapsedMs >= currentHoldMs) {
                                        holdTriggered = true
                                        heldRange = null
                                        latestOnHoldProgress(null)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        latestOnWordHeld(wordCtx)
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
                                        latestOnTap(charOffset.coerceAtLeast(0))
                                    }
                                    break
                                }
                                val dx = change.position.x - downPos.x
                                val dy = change.position.y - downPos.y
                                if (hypot(dx, dy) > viewConfig.touchSlop) {
                                    movedBeyondSlop = true
                                    holdJob?.cancel()
                                    heldRange = null
                                    latestOnHoldProgress(null)
                                }
                                if (holdTriggered) {
                                    change.consume()
                                }
                            }
                        } finally {
                            holdJob?.cancel()
                            heldRange = null
                            latestOnHoldProgress(null)
                        }
                    }
                }
        )

        // Draggable Start & End Selection Handles when customizing a highlight span
        val sel = activeSelection
        val layout = layoutResult
        if (sel != null && layout != null && plainText.isNotEmpty() && !sel.awaitingSecondTap) {
            val safeStart = sel.startOffset.coerceIn(0, plainText.lastIndex)
            val safeEndIdx = (sel.endOffset - 1).coerceIn(safeStart, plainText.lastIndex)
            val startBox = layout.getBoundingBox(safeStart)
            val endBox = layout.getBoundingBox(safeEndIdx)
            val handleSizePx = with(density) { 22.dp.toPx() }
            var startDragOrigin by remember(sel.startOffset) { mutableStateOf(Offset.Zero) }
            var endDragOrigin by remember(sel.endOffset) { mutableStateOf(Offset.Zero) }

            // Start handle
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (startBox.left - handleSizePx * 0.65f).roundToInt(),
                            y = (startBox.bottom - handleSizePx * 0.15f).roundToInt()
                        )
                    }
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(palette.accent)
                    .border(2.dp, palette.surface, CircleShape)
                    .pointerInput(plainText, layout) {
                        detectDragGestures(
                            onDragStart = {
                                val current = latestSelection ?: return@detectDragGestures
                                val b = layout.getBoundingBox(current.startOffset.coerceIn(0, plainText.lastIndex))
                                startDragOrigin = Offset(b.left, b.center.y)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                startDragOrigin += dragAmount
                                val current = latestSelection ?: return@detectDragGestures
                                val newOff = layout.getOffsetForPosition(startDragOrigin).coerceIn(0, plainText.lastIndex)
                                val wordStart = WordContextExtractor.extractWordBounds(plainText, newOff)?.first ?: newOff
                                val endOff = current.endOffset
                                if (wordStart < endOff) {
                                    latestOnUpdateSelection(wordStart, endOff)
                                }
                            }
                        )
                    }
            )

            // End handle
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (endBox.right - handleSizePx * 0.35f).roundToInt(),
                            y = (endBox.bottom - handleSizePx * 0.15f).roundToInt()
                        )
                    }
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(palette.accent)
                    .border(2.dp, palette.surface, CircleShape)
                    .pointerInput(plainText, layout) {
                        detectDragGestures(
                            onDragStart = {
                                val current = latestSelection ?: return@detectDragGestures
                                val idx = (current.endOffset - 1).coerceIn(0, plainText.lastIndex)
                                val b = layout.getBoundingBox(idx)
                                endDragOrigin = Offset(b.right, b.center.y)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                endDragOrigin += dragAmount
                                val current = latestSelection ?: return@detectDragGestures
                                val newOff = layout.getOffsetForPosition(endDragOrigin).coerceIn(0, plainText.lastIndex)
                                val wordEnd = WordContextExtractor.extractWordBounds(plainText, newOff)?.let { it.last + 1 }
                                    ?: (newOff + 1).coerceAtMost(plainText.length)
                                val startOff = current.startOffset
                                if (wordEnd > startOff) {
                                    latestOnUpdateSelection(startOff, wordEnd)
                                }
                            }
                        )
                    }
            )
        }
    }
}
