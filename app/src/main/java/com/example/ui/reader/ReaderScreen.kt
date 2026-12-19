package com.example.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.reader.ReaderBlock
import com.example.reader.ReaderChapter
import com.example.reader.TappedWordContext
import com.example.reader.WordContextExtractor
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.toPalette
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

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
    val palette = settings.themeMode.toPalette()
    val fontFamily = remember(settings.selectedFontKey, settings.customFonts) {
        viewModel.fontManager.resolveFontFamily(settings.selectedFontKey)
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.fontMessage) {
        val msg = state.fontMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFontMessage()
        }
    }

    BackHandler {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else {
            onBack()
        }
    }

    val chapters = state.parsedBook?.chapters.orEmpty()
    val currentChapter = chapters.getOrNull(state.currentChapterIndex)
    val isPdf = state.book?.format.equals("PDF", ignoreCase = true)

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = chapters.size > 1,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = palette.surface,
                drawerContentColor = palette.text
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = if (isPdf) "Pages" else "Chapters",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.muted
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = state.book?.title ?: "Contents",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                HorizontalDivider(color = palette.divider)
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 8.dp, horizontal = 10.dp)
                ) {
                    itemsIndexed(chapters, key = { idx, _ -> idx }) { idx, chapter ->
                        NavigationDrawerItem(
                            label = {
                                Text(
                                    text = chapter.title,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            selected = idx == state.currentChapterIndex,
                            onClick = {
                                viewModel.goToChapter(idx)
                                scope.launch { drawerState.close() }
                            },
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = palette.accent.copy(alpha = 0.16f),
                                selectedTextColor = palette.accent,
                                unselectedTextColor = palette.text
                            )
                        )
                    }
                }
            }
        }
    ) {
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
                    val filePath = state.book?.filePath.orEmpty()
                    PdfOriginalViewer(
                        filePath = filePath,
                        pageIndex = state.currentChapterIndex,
                        backgroundColor = palette.background,
                        mutedColor = palette.muted,
                        onSingleTap = { viewModel.toggleChrome() }
                    )
                }

                currentChapter != null -> {
                    val listState = rememberLazyListState(
                        initialFirstVisibleItemIndex = state.initialScrollIndex,
                        initialFirstVisibleItemScrollOffset = state.initialScrollOffset
                    )

                    // Scroll to restored position or top when switching chapters
                    LaunchedEffect(state.currentChapterIndex, state.parsedBook) {
                        if (state.initialScrollIndex == 0 && state.initialScrollOffset == 0) {
                            listState.scrollToItem(0, 0)
                        }
                    }

                    // Persist exact reading position on scroll
                    LaunchedEffect(listState, state.currentChapterIndex) {
                        snapshotFlow {
                            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                        }
                            .distinctUntilChanged()
                            .debounce(350L)
                            .collect { (idx, off) ->
                                viewModel.updateScrollPosition(
                                    firstVisibleItemIndex = idx,
                                    scrollOffset = off,
                                    totalItemsInChapter = currentChapter.blocks.size
                                )
                            }
                    }

                    DisposableEffect(state.currentChapterIndex) {
                        onDispose {
                            viewModel.updateScrollPosition(
                                firstVisibleItemIndex = listState.firstVisibleItemIndex,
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
                                top = 84.dp,
                                bottom = 96.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (chapters.size > 1 && isPdf) {
                                item(key = "pdf_page_label") {
                                    Text(
                                        text = "PAGE ${state.currentChapterIndex + 1} OF ${chapters.size}  •  REFLOW MODE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.muted,
                                        modifier = Modifier.padding(bottom = 4.dp)
                                    )
                                }
                            }

                            itemsIndexed(
                                items = currentChapter.blocks,
                                key = { idx, _ -> "${currentChapter.index}_$idx" }
                            ) { _, block ->
                                ReaderBlockItem(
                                    block = block,
                                    fontFamily = fontFamily,
                                    fontSizeSp = settings.fontSizeSp,
                                    lineHeightMultiplier = settings.lineHeightMultiplier,
                                    textColor = palette.text,
                                    mutedColor = palette.muted,
                                    surfaceColor = palette.surface,
                                    quoteBarColor = palette.quoteBar,
                                    dividerColor = palette.divider,
                                    onWordTapped = viewModel::onWordTapped,
                                    onMarginTapped = viewModel::toggleChrome
                                )
                            }

                            if (state.currentChapterIndex < chapters.lastIndex) {
                                item(key = "next_chapter_cta") {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Surface(
                                        onClick = { viewModel.goToChapter(state.currentChapterIndex + 1) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = palette.surface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("inline_next_chapter_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (isPdf) "NEXT PAGE" else "NEXT CHAPTER",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = palette.muted
                                                )
                                                Text(
                                                    text = chapters[state.currentChapterIndex + 1].title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = palette.text,
                                                    maxLines = 1,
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

            // Top Distraction-Free Toolbar
            AnimatedVisibility(
                visible = state.chromeVisible,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it },
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Surface(
                    color = palette.surface.copy(alpha = 0.96f),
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
                                onClick = onBack,
                                modifier = Modifier.testTag("reader_back_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back to Library",
                                    tint = palette.text
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.book?.title ?: "Reader",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (currentChapter != null && chapters.size > 1) {
                                    Text(
                                        text = currentChapter.title,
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

                            if (chapters.size > 1) {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("reader_chapters_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.FormatListBulleted,
                                        contentDescription = "Chapters",
                                        tint = palette.text
                                    )
                                }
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

            // Bottom Navigation & Progress Toolbar
            AnimatedVisibility(
                visible = state.chromeVisible && !state.isLoading && state.loadError == null,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Surface(
                    color = palette.surface.copy(alpha = 0.96f),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                        HorizontalDivider(color = palette.divider)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(
                                onClick = { viewModel.goToChapter(state.currentChapterIndex - 1) },
                                enabled = state.currentChapterIndex > 0,
                                modifier = Modifier.testTag("reader_prev_chapter")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.NavigateBefore,
                                    contentDescription = if (isPdf) "Previous page" else "Previous chapter",
                                    tint = if (state.currentChapterIndex > 0) palette.text else palette.muted.copy(alpha = 0.35f)
                                )
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                val unitLabel = if (isPdf) "Page" else "Ch"
                                Text(
                                    text = "$unitLabel ${state.currentChapterIndex + 1} / ${chapters.size.coerceAtLeast(1)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.text
                                )
                                Text(
                                    text = "${state.progressPercent}% read • Tap any word to define",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.muted
                                )
                            }

                            IconButton(
                                onClick = { viewModel.goToChapter(state.currentChapterIndex + 1) },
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
                    .padding(bottom = 72.dp)
            )
        }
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
            onSelectFont = viewModel::setSelectedFont,
            onImportFont = viewModel::importCustomFont,
            onDeleteCustomFont = viewModel::deleteCustomFont
        )
    }

    WordLookupBottomSheet(
        state = state.lookupState,
        onDismiss = viewModel::dismissLookupSheet,
        onRedefine = viewModel::redefineWithGroq,
        onUndoDelete = viewModel::undoSavedWord,
        onRetry = { word, sentence -> viewModel.redefineWithGroq(word, sentence, null) },
        onOpenSettings = onOpenSettings
    )
}

@Composable
private fun ReaderBlockItem(
    block: ReaderBlock,
    fontFamily: FontFamily,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    textColor: androidx.compose.ui.graphics.Color,
    mutedColor: androidx.compose.ui.graphics.Color,
    surfaceColor: androidx.compose.ui.graphics.Color,
    quoteBarColor: androidx.compose.ui.graphics.Color,
    dividerColor: androidx.compose.ui.graphics.Color,
    onWordTapped: (TappedWordContext) -> Unit,
    onMarginTapped: () -> Unit
) {
    when (block) {
        is ReaderBlock.Heading -> {
            val scale = when (block.level) {
                1 -> 1.55f
                2 -> 1.28f
                3 -> 1.12f
                else -> 1.04f
            }
            val topPad = if (block.level <= 2) 10.dp else 4.dp
            TappableText(
                annotated = block.text,
                plainText = block.plainText,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = (fontSizeSp * scale).sp,
                    lineHeight = (fontSizeSp * scale * 1.28f).sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor
                ),
                onWordTapped = onWordTapped,
                onMarginTapped = onMarginTapped,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topPad)
            )
        }

        is ReaderBlock.Paragraph -> {
            TappableText(
                annotated = block.text,
                plainText = block.plainText,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
                    color = textColor
                ),
                onWordTapped = onWordTapped,
                onMarginTapped = onMarginTapped,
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
                TappableText(
                    annotated = block.text,
                    plainText = block.plainText,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = (fontSizeSp * 0.96f).sp,
                        lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
                        fontStyle = FontStyle.Italic,
                        color = mutedColor
                    ),
                    onWordTapped = onWordTapped,
                    onMarginTapped = onMarginTapped,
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
                TappableText(
                    annotated = block.text,
                    plainText = block.plainText,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
                        color = textColor
                    ),
                    onWordTapped = onWordTapped,
                    onMarginTapped = onMarginTapped,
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
}

@Composable
private fun TappableText(
    annotated: AnnotatedString,
    plainText: String,
    style: TextStyle,
    onWordTapped: (TappedWordContext) -> Unit,
    onMarginTapped: () -> Unit,
    modifier: Modifier = Modifier
) {
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    Text(
        text = annotated,
        style = style,
        onTextLayout = { layoutResult = it },
        modifier = modifier.pointerInput(plainText) {
            detectTapGestures { offset ->
                val layout = layoutResult
                if (layout == null || plainText.isBlank()) {
                    onMarginTapped()
                    return@detectTapGestures
                }
                val line = layout.getLineForVerticalPosition(offset.y)
                val lineRight = layout.getLineRight(line)
                val lineLeft = layout.getLineLeft(line)
                // If user tapped outside the rendered text line (empty margin), toggle toolbars
                if (offset.x < lineLeft - 6f || offset.x > lineRight + 10f) {
                    onMarginTapped()
                    return@detectTapGestures
                }
                val charOffset = layout.getOffsetForPosition(offset)
                val context = WordContextExtractor.extractAtOffset(plainText, charOffset)
                if (context != null) {
                    onWordTapped(context)
                } else {
                    onMarginTapped()
                }
            }
        }
    )
}
