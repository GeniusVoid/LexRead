package com.example.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.reader.ParsedBook
import com.example.ui.theme.ReaderPalette

enum class ContentsTab(val label: String) {
    CHAPTERS("Chapters"),
    HEADINGS("Headings"),
    TOC("Outline")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderContentsSheet(
    parsedBook: ParsedBook,
    isPdf: Boolean,
    currentChapterIndex: Int,
    initialTab: ContentsTab,
    palette: ReaderPalette,
    onDismiss: () -> Unit,
    onJumpToChapter: (chapterIndex: Int, blockIndex: Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val availableTabs = remember(parsedBook, isPdf) {
        buildList {
            add(ContentsTab.CHAPTERS)
            if (parsedBook.toc.isNotEmpty()) add(ContentsTab.TOC)
            if (parsedBook.headings.isNotEmpty()) add(ContentsTab.HEADINGS)
        }
    }
    var selectedTab by remember(availableTabs) {
        mutableStateOf(if (initialTab in availableTabs) initialTab else ContentsTab.CHAPTERS)
    }
    var query by remember { mutableStateOf("") }
    var jumpInput by remember { mutableStateOf("") }

    val chapterCount = parsedBook.chapters.size
    val unitPlural = if (isPdf) "Pages" else "Chapters"
    val unitSingular = if (isPdf) "page" else "chapter"

    val performQuickJump = {
        val num = jumpInput.trim().toIntOrNull()
        if (num != null && chapterCount > 0) {
            val targetIdx = (num - 1).coerceIn(0, chapterCount - 1)
            onJumpToChapter(targetIdx, 0)
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .padding(bottom = 18.dp)
        ) {
            // Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Text(
                    text = parsedBook.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = buildString {
                    append("$chapterCount $unitPlural")
                    if (parsedBook.headings.isNotEmpty()) {
                        append("  •  ${parsedBook.headings.size} headings")
                    }
                    if (parsedBook.toc.isNotEmpty()) {
                        append("  •  ${parsedBook.toc.size} outline items")
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Quick Jump Row (super useful for big EPUBs & PDFs)
            if (chapterCount > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = jumpInput,
                        onValueChange = { input -> jumpInput = input.filter { it.isDigit() } },
                        placeholder = { Text("Jump to $unitSingular # (1–$chapterCount)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(onGo = { performQuickJump() }),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("contents_jump_input")
                    )
                    Button(
                        onClick = performQuickJump,
                        enabled = jumpInput.toIntOrNull() != null,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("contents_jump_go_button")
                    ) {
                        Text("Go")
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Tabs
            if (availableTabs.size > 1) {
                val tabIndex = availableTabs.indexOf(selectedTab).coerceAtLeast(0)
                PrimaryTabRow(
                    selectedTabIndex = tabIndex,
                    containerColor = palette.surface,
                    contentColor = palette.accent
                ) {
                    availableTabs.forEach { tab ->
                        val title = if (tab == ContentsTab.CHAPTERS) unitPlural else tab.label
                        Tab(
                            selected = selectedTab == tab,
                            onClick = {
                                selectedTab = tab
                                query = ""
                            },
                            text = {
                                Text(
                                    text = title,
                                    color = if (selectedTab == tab) palette.accent else palette.muted,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        )
                    }
                }
            }

            // Search bar inside sheet for longer lists
            val showSearch = when (selectedTab) {
                ContentsTab.CHAPTERS -> chapterCount > 6
                ContentsTab.TOC -> parsedBook.toc.size > 6
                ContentsTab.HEADINGS -> parsedBook.headings.size > 6
            }
            if (showSearch) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter ${selectedTab.label.lowercase()}…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = palette.muted) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear filter", tint = palette.muted)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag("contents_search_input")
                )
            } else {
                HorizontalDivider(color = palette.divider)
            }

            val q = query.trim().lowercase()

            when (selectedTab) {
                ContentsTab.CHAPTERS -> {
                    val filtered = remember(parsedBook.chapters, q) {
                        if (q.isEmpty()) parsedBook.chapters
                        else parsedBook.chapters.filter {
                            it.title.lowercase().contains(q) || (it.index + 1).toString() == q
                        }
                    }
                    val listState = rememberLazyListState()
                    LaunchedEffect(selectedTab) {
                        if (q.isEmpty() && currentChapterIndex in filtered.indices) {
                            listState.scrollToItem((currentChapterIndex - 1).coerceAtLeast(0))
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { "ch_${it.index}" }) { chapter ->
                            val isCurrent = chapter.index == currentChapterIndex
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onJumpToChapter(chapter.index, 0)
                                        onDismiss()
                                    }
                                    .testTag("toc_chapter_${chapter.index}"),
                                color = if (isCurrent) palette.accent.copy(alpha = 0.14f) else palette.background,
                                shape = RoundedCornerShape(12.dp),
                                border = if (isCurrent) BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)) else null
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isCurrent) palette.accent else palette.surface
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${chapter.index + 1}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (isCurrent) palette.background else palette.muted
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = chapter.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                            color = if (isCurrent) palette.accent else palette.text,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!isPdf && chapter.blocks.size > 1) {
                                            Text(
                                                text = "${chapter.blocks.size} blocks",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.muted
                                            )
                                        }
                                    }
                                    if (isCurrent) {
                                        Text(
                                            text = "CURRENT",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.accent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                ContentsTab.TOC -> {
                    val filtered = remember(parsedBook.toc, q) {
                        if (q.isEmpty()) parsedBook.toc
                        else parsedBook.toc.filter { it.title.lowercase().contains(q) }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(filtered, key = { idx, item -> "toc_${idx}_${item.chapterIndex}_${item.blockIndex}" }) { _, item ->
                            val isCurrent = item.chapterIndex == currentChapterIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isCurrent) palette.accent.copy(alpha = 0.08f) else androidx.compose.ui.graphics.Color.Transparent)
                                    .clickable {
                                        onJumpToChapter(item.chapterIndex, item.blockIndex)
                                        onDismiss()
                                    }
                                    .padding(
                                        start = (12 + item.depth * 16).dp,
                                        end = 12.dp,
                                        top = 12.dp,
                                        bottom = 12.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (item.depth == 0) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (isCurrent) palette.accent else palette.text,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isPdf) "p.${item.chapterIndex + 1}" else "ch.${item.chapterIndex + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.muted
                                )
                            }
                        }
                    }
                }

                ContentsTab.HEADINGS -> {
                    val filtered = remember(parsedBook.headings, q) {
                        if (q.isEmpty()) parsedBook.headings
                        else parsedBook.headings.filter {
                            it.title.lowercase().contains(q) || it.chapterTitle.lowercase().contains(q)
                        }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(filtered, key = { idx, h -> "h_${idx}_${h.chapterIndex}_${h.blockIndex}" }) { _, heading ->
                            val indent = ((heading.level - 1).coerceIn(0, 3) * 14).dp
                            val isCurrentChapter = heading.chapterIndex == currentChapterIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onJumpToChapter(heading.chapterIndex, heading.blockIndex)
                                        onDismiss()
                                    }
                                    .padding(start = 12.dp + indent, end = 12.dp, top = 11.dp, bottom = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    color = if (isCurrentChapter) palette.accent.copy(alpha = 0.16f) else palette.background,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "H${heading.level}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isCurrentChapter) palette.accent else palette.muted,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = heading.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (heading.level <= 2) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = palette.text,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (chapterCount > 1) {
                                        Text(
                                            text = "Ch ${heading.chapterIndex + 1} · ${heading.chapterTitle}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.muted,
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
        }
    }
}
