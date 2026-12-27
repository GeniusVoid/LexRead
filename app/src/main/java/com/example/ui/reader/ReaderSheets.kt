package com.example.ui.reader

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.FormatColorText
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.LineNoteEntity
import com.example.data.local.ReaderSettings
import com.example.data.local.ReaderThemeMode
import com.example.reader.FontManager
import com.example.reader.NoteExporter
import com.example.ui.theme.LiterataFamily
import com.example.ui.theme.ReaderPalette
import com.example.ui.theme.SageSaved
import com.example.ui.theme.SageSavedContainer
import com.example.ui.theme.highlightSwatchColor
import com.example.ui.theme.toPalette
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class NotesFilter {
    ALL,
    NOTES,
    HIGHLIGHTS
}

@Composable
private fun HighlightColorDotRow(
    selectedColor: String,
    isDark: Boolean,
    onSelect: (String) -> Unit,
    dotSizeDp: Int = 28
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineNoteEntity.ALL_COLORS.forEach { colorKey ->
            val swatch = highlightSwatchColor(colorKey, isDark)
            val isSelected = selectedColor.equals(colorKey, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(dotSizeDp.dp)
                    .clip(CircleShape)
                    .background(swatch.copy(alpha = if (isSelected) 0.95f else 0.72f))
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) {
                            if (isDark) Color.White else Color(0xFF1A1A1A)
                        } else Color.Transparent,
                        shape = CircleShape
                    )
                    .clickable { onSelect(colorKey) }
                    .testTag("highlight_color_${colorKey.lowercase()}")
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordLookupBottomSheet(
    state: LookupSheetState,
    palette: ReaderPalette,
    activeHighlightColor: String,
    onDismiss: () -> Unit,
    onRedefine: (word: String, sentence: String, existingId: Long?, chapterIndex: Int, blockIndex: Int, wordStart: Int, wordEnd: Int) -> Unit,
    onUndoDelete: (Long) -> Unit,
    onRetry: (word: String, sentence: String, chapterIndex: Int, blockIndex: Int, wordStart: Int, wordEnd: Int) -> Unit,
    onHighlightSentence: (chapterIndex: Int, blockIndex: Int, wordStart: Int, wordEnd: Int, colorKey: String) -> Unit,
    onSelectSpan: (chapterIndex: Int, blockIndex: Int, wordStart: Int, wordEnd: Int) -> Unit,
    onAddNoteOnLine: (chapterIndex: Int, blockIndex: Int, wordStart: Int, wordEnd: Int, fallbackSentence: String) -> Unit,
    onOpenSettings: () -> Unit
) {
    if (state is LookupSheetState.Hidden) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val errorColor = if (palette.isDark) Color(0xFFFF8A80) else Color(0xFFB3261E)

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (state) {
                is LookupSheetState.Loading -> {
                    Text(
                        text = state.word,
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.text
                    )
                    Text(
                        text = "“${state.sentence}”",
                        style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                        color = palette.muted
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.4.dp,
                            color = palette.accent
                        )
                        Text(
                            text = "Defining word & context nuance with Groq…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted
                        )
                    }
                }

                is LookupSheetState.Ready -> {
                    val entry = state.entry
                    val displaySentence = state.currentSentence.ifBlank { entry.sourceSentence }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = entry.word,
                                style = MaterialTheme.typography.displaySmall.copy(fontSize = 28.sp),
                                color = palette.text
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = palette.accent.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = entry.partOfSpeech,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.accent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                state.usedBackupKeyNumber?.let { keyNum ->
                                    Surface(
                                        color = palette.quoteBar.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.Key,
                                                contentDescription = null,
                                                tint = palette.quoteBar,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = "Backup Key #$keyNum",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.quoteBar
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Surface(
                            color = if (state.justSaved) SageSavedContainer else palette.background.copy(alpha = 0.8f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.divider)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BookmarkAdded,
                                    contentDescription = null,
                                    tint = if (state.justSaved) SageSaved else palette.muted,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (state.justSaved) "Saved" else "Cached",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (state.justSaved) SageSaved else palette.muted
                                )
                            }
                        }
                    }

                    // Dual Meaning Cards: Word Meaning + Context Meaning
                    if (entry.generalMeaning.isNotBlank() && entry.generalMeaning != entry.englishMeaning) {
                        Surface(
                            color = palette.background.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "WORD MEANING (GENERAL)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.muted
                                )
                                Text(
                                    text = entry.generalMeaning,
                                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                    color = palette.text
                                )
                            }
                        }
                    }

                    Surface(
                        color = palette.accent.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "IN THIS CONTEXT",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accent
                            )
                            Text(
                                text = entry.englishMeaning,
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.5.sp, lineHeight = 24.sp),
                                color = palette.text
                            )
                        }
                    }

                    if (entry.contextNote.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "NUANCE NOTE",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.muted
                            )
                            Text(
                                text = entry.contextNote,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.muted
                            )
                        }
                    }

                    if (entry.hindiMeaning.isNotBlank()) {
                        Surface(
                            color = palette.quoteBar.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "HINDI MEANING",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.quoteBar
                                )
                                Text(
                                    text = entry.hindiMeaning,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = palette.text
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = palette.divider)

                    Text(
                        text = "“$displaySentence”",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = LiterataFamily,
                            fontStyle = FontStyle.Italic,
                            lineHeight = 19.sp
                        ),
                        color = palette.muted
                    )

                    // 1-Tap Highlight / Note / Select bridge right from word lookup
                    Surface(
                        color = palette.background.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.divider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.BorderColor,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Highlight sentence",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.text
                                    )
                                }
                                HighlightColorDotRow(
                                    selectedColor = activeHighlightColor,
                                    isDark = palette.isDark,
                                    dotSizeDp = 24,
                                    onSelect = { colorKey ->
                                        onDismiss()
                                        onHighlightSentence(
                                            state.chapterIndex,
                                            state.blockIndex,
                                            state.wordStart,
                                            state.wordEnd,
                                            colorKey
                                        )
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onAddNoteOnLine(
                                            state.chapterIndex,
                                            state.blockIndex,
                                            state.wordStart,
                                            state.wordEnd,
                                            displaySentence
                                        )
                                    },
                                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("lookup_add_line_note_button")
                                ) {
                                    Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(17.dp), tint = palette.accent)
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Add Note", color = palette.accent, maxLines = 1)
                                }

                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onSelectSpan(
                                            state.chapterIndex,
                                            state.blockIndex,
                                            state.wordStart,
                                            state.wordEnd
                                        )
                                    },
                                    border = BorderStroke(1.dp, palette.divider),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("lookup_select_span_button")
                                ) {
                                    Icon(Icons.Outlined.FormatColorText, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.text)
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("Select Span", color = palette.text, maxLines = 1)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                onRedefine(
                                    entry.word,
                                    displaySentence,
                                    entry.id,
                                    state.chapterIndex,
                                    state.blockIndex,
                                    state.wordStart,
                                    state.wordEnd
                                )
                            },
                            enabled = !state.isRedefining,
                            border = BorderStroke(1.dp, palette.divider),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("redefine_groq_button")
                        ) {
                            if (state.isRedefining) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                            } else {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.accent)
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (state.isRedefining) "Refreshing…" else "Re-define with Groq", color = palette.text)
                        }

                        TextButton(
                            onClick = { onUndoDelete(entry.id) },
                            modifier = Modifier.testTag("undo_saved_word_button")
                        ) {
                            Icon(
                                if (state.justSaved) Icons.Outlined.Undo else Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = errorColor
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (state.justSaved) "Undo" else "Delete",
                                color = errorColor
                            )
                        }
                    }
                }

                is LookupSheetState.Error -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = errorColor
                        )
                        Text(
                            text = state.word,
                            style = MaterialTheme.typography.headlineMedium,
                            color = palette.text
                        )
                    }

                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onAddNoteOnLine(
                                    state.chapterIndex,
                                    state.blockIndex,
                                    state.wordStart,
                                    state.wordEnd,
                                    state.sentence
                                )
                            },
                            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("lookup_error_add_note_button")
                        ) {
                            Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(17.dp), tint = palette.accent)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Add Note", color = palette.accent)
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onHighlightSentence(
                                    state.chapterIndex,
                                    state.blockIndex,
                                    state.wordStart,
                                    state.wordEnd,
                                    activeHighlightColor
                                )
                            },
                            border = BorderStroke(1.dp, palette.divider),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.BorderColor, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.text)
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Highlight", color = palette.text)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (state.isMissingKey) {
                            Button(
                                onClick = {
                                    onDismiss()
                                    onOpenSettings()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("lookup_open_settings_button")
                            ) {
                                Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Settings")
                            }
                        } else {
                            Button(
                                onClick = {
                                    onRetry(
                                        state.word,
                                        state.sentence,
                                        state.chapterIndex,
                                        state.blockIndex,
                                        state.wordStart,
                                        state.wordEnd
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("lookup_retry_button")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                        OutlinedButton(onClick = onDismiss, border = BorderStroke(1.dp, palette.divider)) {
                            Text("Close", color = palette.text)
                        }
                    }
                }

                LookupSheetState.Hidden -> Unit
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LineNoteEditorSheet(
    target: LineNoteTarget,
    palette: ReaderPalette,
    onDismiss: () -> Unit,
    onSave: (noteText: String, colorKey: String, customTag: String) -> Unit,
    onRemoveNoteKeepHighlight: (Long) -> Unit,
    onDelete: (Long) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var noteText by remember(target) { mutableStateOf(target.existingNote?.noteText.orEmpty()) }
    var selectedColor by remember(target) {
        mutableStateOf(target.highlightColor.ifBlank { LineNoteEntity.COLOR_AMBER })
    }
    var selectedTag by remember(target) { mutableStateOf(target.customTag) }
    val focusRequester = remember { FocusRequester() }
    val isSpan = target.startOffset >= 0 && target.endOffset > target.startOffset
    val errorColor = if (palette.isDark) Color(0xFFFF8A80) else Color(0xFFB3261E)

    LaunchedEffect(target) {
        delay(150L)
        runCatching { focusRequester.requestFocus() }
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    if (isSpan) Icons.Outlined.BorderColor else Icons.Outlined.StickyNote2,
                    contentDescription = null,
                    tint = palette.highlightAccentFor(selectedColor)
                )
                Text(
                    text = when {
                        target.existingNote == null && isSpan -> "Highlight & Note"
                        target.existingNote == null -> "Add Paragraph Note"
                        isSpan -> "Edit Highlight Note"
                        else -> "Edit Paragraph Note"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.text
                )
            }

            if (target.lineSnippet.isNotBlank()) {
                Surface(
                    color = palette.highlightColorFor(selectedColor),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "“${target.lineSnippet}”",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = LiterataFamily,
                            fontStyle = FontStyle.Italic,
                            lineHeight = 19.sp
                        ),
                        color = palette.text,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(11.dp)
                    )
                }
            }

            // Color swatch selector with semantic label
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = LineNoteEntity.colorLabel(selectedColor),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.highlightAccentFor(selectedColor)
                )
                HighlightColorDotRow(
                    selectedColor = selectedColor,
                    isDark = palette.isDark,
                    onSelect = { selectedColor = it }
                )
            }

            // Quick tag chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LineNoteEntity.QUICK_TAGS.forEach { tag ->
                    val active = selectedTag.equals(tag, ignoreCase = true)
                    Surface(
                        onClick = { selectedTag = if (active) "" else tag },
                        shape = RoundedCornerShape(8.dp),
                        color = if (active) palette.accent.copy(alpha = 0.18f) else palette.background.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, if (active) palette.accent else palette.divider)
                    ) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) palette.accent else palette.muted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text(if (isSpan) "Note (optional for highlight-only)" else "Your exclusive note for this passage") },
                minLines = 3,
                maxLines = 6,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.divider,
                    focusedTextColor = palette.text,
                    unfocusedTextColor = palette.text,
                    cursorColor = palette.accent,
                    focusedLabelColor = palette.accent,
                    unfocusedLabelColor = palette.muted
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .testTag("line_note_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val existing = target.existingNote
                if (existing != null) {
                    TextButton(
                        onClick = { onDelete(existing.id) },
                        modifier = Modifier.testTag("delete_line_note_button")
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = errorColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Delete", color = errorColor)
                    }
                    if (isSpan && existing.hasNoteText) {
                        TextButton(onClick = { onRemoveNoteKeepHighlight(existing.id) }) {
                            Text("Clear note", color = palette.muted)
                        }
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onDismiss, border = BorderStroke(1.dp, palette.divider)) {
                    Text("Cancel", color = palette.text)
                }
                Button(
                    onClick = { onSave(noteText, selectedColor, selectedTag) },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    modifier = Modifier.testTag("save_line_note_button")
                ) {
                    Text(if (noteText.isBlank() && isSpan) "Save Highlight" else "Save")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookNotesSheet(
    bookTitle: String,
    notes: List<LineNoteEntity>,
    isPdf: Boolean,
    palette: ReaderPalette,
    onDismiss: () -> Unit,
    onJumpToNote: (LineNoteEntity) -> Unit,
    onEditNote: (LineNoteEntity) -> Unit,
    onDeleteNote: (Long) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(NotesFilter.ALL) }
    var colorFilter by remember { mutableStateOf<String?>(null) }
    val errorColor = if (palette.isDark) Color(0xFFFF8A80) else Color(0xFFB3261E)

    val filteredNotes = remember(notes, searchQuery, activeFilter, colorFilter) {
        val q = searchQuery.trim().lowercase()
        notes.filter { n ->
            val typeMatch = when (activeFilter) {
                NotesFilter.ALL -> true
                NotesFilter.NOTES -> n.hasNoteText
                NotesFilter.HIGHLIGHTS -> n.isSpanHighlight || n.hasHighlightColor
            }
            val colorMatch = colorFilter == null || n.highlightColor.equals(colorFilter, ignoreCase = true)
            val textMatch = q.isEmpty() ||
                n.noteText.lowercase().contains(q) ||
                n.lineSnippet.lowercase().contains(q) ||
                n.customTag.lowercase().contains(q)
            typeMatch && colorMatch && textMatch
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
                .heightIn(max = 580.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.StickyNote2,
                        contentDescription = null,
                        tint = palette.accent
                    )
                    Text(
                        text = "Notes & Highlights (${notes.size})",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.text
                    )
                }

                if (notes.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            val md = NoteExporter.toMarkdown(bookTitle, filteredNotes, isPdf = isPdf)
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Notes — $bookTitle")
                                putExtra(Intent.EXTRA_TEXT, md)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Export Notes as Markdown"))
                        },
                        modifier = Modifier.testTag("export_notes_markdown_button")
                    ) {
                        Icon(
                            Icons.Outlined.Share,
                            contentDescription = "Export Markdown",
                            tint = palette.accent
                        )
                    }
                }
            }

            if (notes.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search highlights, notes, or #tags…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = palette.muted, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear", tint = palette.muted, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.divider,
                        focusedTextColor = palette.text,
                        unfocusedTextColor = palette.text,
                        cursorColor = palette.accent
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        NotesFilter.ALL to "All",
                        NotesFilter.HIGHLIGHTS to "Highlights",
                        NotesFilter.NOTES to "With Note"
                    ).forEach { (filter, label) ->
                        val active = activeFilter == filter
                        Surface(
                            onClick = { activeFilter = filter },
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) palette.accent.copy(alpha = 0.18f) else palette.background.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, if (active) palette.accent else palette.divider)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) palette.accent else palette.muted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    LineNoteEntity.ALL_COLORS.forEach { key ->
                        val swatch = highlightSwatchColor(key, palette.isDark)
                        val active = colorFilter == key
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(swatch.copy(alpha = if (active) 1f else 0.6f))
                                .border(
                                    width = if (active) 2.dp else 0.dp,
                                    color = if (active) palette.text else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { colorFilter = if (active) null else key }
                        )
                    }
                }
            }

            if (filteredNotes.isEmpty()) {
                Text(
                    text = if (notes.isEmpty()) {
                        "No highlights or notes yet. Tap the pen icon in the top bar for Sentence, Paragraph, or Custom highlighting — or hold any word to look it up and highlight its sentence in one tap."
                    } else {
                        "No matching notes or highlights."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(items = filteredNotes, key = { it.id }) { note ->
                        val accentBar = if (note.highlightColor.isNotBlank()) {
                            palette.highlightAccentFor(note.highlightColor)
                        } else palette.accent

                        Surface(
                            onClick = {
                                onDismiss()
                                onJumpToNote(note)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = palette.background.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, palette.divider),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(accentBar)
                                        )
                                        Text(
                                            text = "${if (isPdf) "Page" else "Ch"} ${note.chapterIndex + 1}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = accentBar
                                        )
                                        if (note.customTag.isNotBlank()) {
                                            Text(
                                                text = "#${note.customTag}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.muted
                                            )
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                onDismiss()
                                                onEditNote(note)
                                            },
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.Edit,
                                                contentDescription = "Edit note",
                                                tint = palette.accent,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteNote(note.id) },
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = "Delete note",
                                                tint = errorColor,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                }
                                if (note.lineSnippet.isNotBlank()) {
                                    Surface(
                                        color = if (note.highlightColor.isNotBlank()) {
                                            palette.highlightColorFor(note.highlightColor)
                                        } else Color.Transparent,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "“${note.lineSnippet}”",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = LiterataFamily,
                                                fontStyle = FontStyle.Italic
                                            ),
                                            color = palette.text.copy(alpha = 0.9f),
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(
                                                horizontal = if (note.highlightColor.isNotBlank()) 6.dp else 0.dp,
                                                vertical = if (note.highlightColor.isNotBlank()) 4.dp else 0.dp
                                            )
                                        )
                                    }
                                }
                                if (note.noteText.isNotBlank()) {
                                    Text(
                                        text = note.noteText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.text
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderAppearanceSheet(
    settings: ReaderSettings,
    fontManager: FontManager,
    onDismiss: () -> Unit,
    onSelectTheme: (ReaderThemeMode) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onMarginChange: (Float) -> Unit,
    onHighlightSavedWordsChange: (Boolean) -> Unit,
    onSelectFont: (String) -> Unit,
    onImportFont: (android.net.Uri) -> Unit,
    onDeleteCustomFont: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val fontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportFont(uri)
    }

    val previewPalette = settings.themeMode.toPalette()
    val previewFamily = fontManager.resolveFontFamily(settings.selectedFontKey)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Appearance & Typography",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Live Preview Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = previewPalette.background,
                border = BorderStroke(1.dp, previewPalette.divider)
            ) {
                Text(
                    text = "Reading becomes an act of serendipity when unfamiliar words illuminate the sentence quietly.",
                    color = previewPalette.text,
                    fontFamily = previewFamily,
                    fontSize = settings.fontSizeSp.sp,
                    lineHeight = (settings.fontSizeSp * settings.lineHeightMultiplier).sp,
                    modifier = Modifier.padding(
                        horizontal = (settings.horizontalMarginDp * 0.65f).dp,
                        vertical = 14.dp
                    )
                )
            }

            // 4 Theme Swatches
            Text(
                text = "Reading Theme",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReaderThemeMode.entries.forEach { mode ->
                    val pal = mode.toPalette()
                    val selected = settings.themeMode == mode
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .background(pal.background)
                            .clickable { onSelectTheme(mode) }
                            .padding(vertical = 12.dp)
                            .testTag("theme_chip_${mode.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Aa",
                            color = pal.text,
                            fontFamily = LiterataFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = mode.label,
                            color = pal.muted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            // Highlight saved words toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Highlight Saved Words",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Softly mark vocabulary words throughout every book",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.highlightSavedWords,
                    onCheckedChange = onHighlightSavedWordsChange,
                    modifier = Modifier.testTag("highlight_saved_words_switch")
                )
            }

            // Sliders
            LabeledSlider(
                label = "Font Size",
                valueText = "${settings.fontSizeSp.roundToInt()} sp",
                value = settings.fontSizeSp,
                range = 12f..32f,
                onValueChange = onFontSizeChange,
                testTag = "font_size_slider"
            )

            LabeledSlider(
                label = "Line Height",
                valueText = String.format("%.2fx", settings.lineHeightMultiplier),
                value = settings.lineHeightMultiplier,
                range = 1.1f..2.2f,
                onValueChange = onLineHeightChange,
                testTag = "line_height_slider"
            )

            LabeledSlider(
                label = "Horizontal Margins",
                valueText = "${settings.horizontalMarginDp.roundToInt()} dp",
                value = settings.horizontalMarginDp,
                range = 8f..40f,
                onValueChange = onMarginChange,
                testTag = "margin_slider"
            )

            // Built-in & Custom Fonts
            Text(
                text = "Typeface",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val builtIn = listOf(
                    Triple("serif", "Serif", fontManager.resolveFontFamily("serif")),
                    Triple("sans", "Sans-Serif", fontManager.resolveFontFamily("sans")),
                    Triple("mono", "Monospace", fontManager.resolveFontFamily("mono"))
                )
                builtIn.forEach { (key, label, family) ->
                    FontOptionChip(
                        label = label,
                        fontFamily = family,
                        selected = settings.selectedFontKey == key,
                        onClick = { onSelectFont(key) }
                    )
                }

                settings.customFonts.forEach { custom ->
                    val key = "custom:${custom.fileName}"
                    Surface(
                        onClick = { onSelectFont(key) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (settings.selectedFontKey == key) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(
                            1.dp,
                            if (settings.selectedFontKey == key) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 14.dp, end = 2.dp)
                        ) {
                            Text(
                                text = custom.displayName,
                                fontFamily = fontManager.resolveFontFamily(key),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (settings.selectedFontKey == key) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                            IconButton(onClick = { onDeleteCustomFont(custom.fileName) }) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "Remove ${custom.displayName}",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { fontPicker.launch(arrayOf("*/*")) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("import_custom_font_button")
            ) {
                Icon(Icons.Outlined.FontDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Import Custom Font (.ttf / .otf)")
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun FontOptionChip(
    label: String,
    fontFamily: FontFamily,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
    ) {
        Text(
            text = label,
            fontFamily = fontFamily,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}
