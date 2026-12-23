package com.example.ui.vocab

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.VocabEntity
import com.example.ui.theme.LiterataFamily
import com.example.ui.theme.SageSaved
import com.example.ui.theme.SageSavedContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VocabScreen(
    viewModel: VocabViewModel,
    aiCoachViewModel: AiCoachViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showExportMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var tagDialogIds by remember { mutableStateOf<Set<Long>?>(null) }
    var tagDialogInitial by remember { mutableStateOf("") }

    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) viewModel.exportToUri(context, uri, ExportFormat.CSV) }

    val jsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportToUri(context, uri, ExportFormat.JSON) }

    val ankiLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> if (uri != null) viewModel.exportToUri(context, uri, ExportFormat.ANKI) }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        val action = if (state.lastDeleted != null) "Undo" else null
        val res = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = action,
            duration = SnackbarDuration.Short
        )
        if (res == SnackbarResult.ActionPerformed && state.lastDeleted != null) {
            viewModel.undoDelete()
        } else {
            viewModel.clearStatus()
        }
    }

    val activeDeck = state.activeDeck
    if (activeDeck != null) {
        when (activeDeck.mode) {
            PracticeMode.FLASHCARDS -> {
                FlashcardPracticeScreen(
                    items = activeDeck.items,
                    initialIndex = activeDeck.initialIndex,
                    initialMissedIds = activeDeck.initialMissedIds,
                    sessionLabel = activeDeck.label.ifBlank { "Flashcards" },
                    requeueMissedEnabled = state.requeueMissed,
                    onToggleRequeueMissed = viewModel::setRequeueMissed,
                    onRecordReview = viewModel::recordReview,
                    onRestoreSnapshot = viewModel::restoreReviewSnapshot,
                    onTogglePin = viewModel::togglePinned,
                    onSaveProgress = { ids, idx, missed ->
                        viewModel.saveSessionProgress(PracticeMode.FLASHCARDS, ids, idx, missed, activeDeck.label)
                    },
                    onClearProgress = viewModel::clearSavedSession,
                    onExit = viewModel::exitPractice
                )
                return
            }
            PracticeMode.FILL_BLANK -> {
                ActiveRecallQuizScreen(
                    items = activeDeck.items,
                    initialIndex = activeDeck.initialIndex,
                    initialMissedIds = activeDeck.initialMissedIds,
                    sessionLabel = activeDeck.label.ifBlank { "Active Recall" },
                    onRecordReview = viewModel::recordReview,
                    onSaveProgress = { ids, idx, missed ->
                        viewModel.saveSessionProgress(PracticeMode.FILL_BLANK, ids, idx, missed, activeDeck.label)
                    },
                    onClearProgress = viewModel::clearSavedSession,
                    onExit = viewModel::exitPractice
                )
                return
            }
            PracticeMode.AI_COACH -> {
                AiCoachScreen(
                    items = activeDeck.items,
                    viewModel = aiCoachViewModel,
                    onExit = viewModel::exitPractice
                )
                return
            }
            PracticeMode.NONE -> Unit
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            AnimatedVisibility(visible = state.isSelectionMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${state.selectedIds.size} selected",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = viewModel::selectAllVisible) { Text("All Visible") }
                                TextButton(onClick = viewModel::clearSelection) { Text("Cancel") }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val selectedWords = state.allItems.filter { it.id in state.selectedIds }
                            Button(
                                onClick = {
                                    viewModel.startPractice(
                                        PracticeMode.FLASHCARDS,
                                        selectedWords,
                                        "Selected (${selectedWords.size})"
                                    )
                                }
                            ) {
                                Text("Flashcards")
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.startPractice(
                                        PracticeMode.FILL_BLANK,
                                        selectedWords,
                                        "Recall (${selectedWords.size})"
                                    )
                                }
                            ) {
                                Text("Recall Quiz")
                            }
                            OutlinedButton(onClick = { viewModel.bulkSetPinned(state.selectedIds, true) }) {
                                Text("Pin")
                            }
                            OutlinedButton(onClick = { viewModel.bulkSetMastery(state.selectedIds, false) }) {
                                Text("Not Learned")
                            }
                            OutlinedButton(onClick = {
                                tagDialogIds = state.selectedIds
                                tagDialogInitial = ""
                            }) {
                                Text("Tag")
                            }
                            OutlinedButton(onClick = { viewModel.bulkDelete(state.selectedIds) }) {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding(), bottom = innerPadding.calculateBottomPadding()),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "vocab_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Vocabulary",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${state.allItems.size} saved · ${state.masteredCount} mastered · ${state.statusCounts[VocabStatusFilter.DUE] ?: 0} due",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box {
                                IconButton(
                                    onClick = { showSortMenu = true },
                                    enabled = state.allItems.isNotEmpty(),
                                    modifier = Modifier.testTag("vocab_sort_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.Sort,
                                        contentDescription = "Sort vocabulary",
                                        tint = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false }
                                ) {
                                    VocabSortOrder.entries.forEach { order ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (state.sortOrder == order) "✓ ${order.label}" else order.label,
                                                    fontWeight = if (state.sortOrder == order) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                viewModel.setSortOrder(order)
                                                showSortMenu = false
                                            }
                                        )
                                    }
                                }
                            }

                            Box {
                                IconButton(
                                    onClick = { showExportMenu = true },
                                    enabled = state.allItems.isNotEmpty(),
                                    modifier = Modifier.testTag("vocab_export_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.Download,
                                        contentDescription = "Export Vocabulary Vault",
                                        tint = if (state.allItems.isNotEmpty()) {
                                            MaterialTheme.colorScheme.onBackground
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        }
                                    )
                                }
                                DropdownMenu(
                                    expanded = showExportMenu,
                                    onDismissRequest = { showExportMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Export CSV (.csv)") },
                                        onClick = {
                                            showExportMenu = false
                                            csvLauncher.launch("lexread_vocab.csv")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Export JSON Backup (.json)") },
                                        onClick = {
                                            showExportMenu = false
                                            jsonLauncher.launch("lexread_vocab.json")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Export Anki Deck (.txt)") },
                                        onClick = {
                                            showExportMenu = false
                                            ankiLauncher.launch("lexread_anki.txt")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Resume Interrupted Session Banner
                state.savedSession?.let { saved ->
                    item(key = "resume_session_banner") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.PlayArrow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Resume ${saved.label.ifBlank { "Study Session" }}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "Card ${saved.currentIndex + 1} of ${saved.wordIds.size} · ${saved.missedIds.size} missed",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                                TextButton(onClick = viewModel::discardSavedSession) {
                                    Text("Drop", color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                                Button(
                                    onClick = viewModel::resumeSavedSession,
                                    modifier = Modifier.testTag("resume_session_button")
                                ) {
                                    Text("Resume")
                                }
                            }
                        }
                    }
                }

                if (state.allItems.isNotEmpty()) {
                    // Practice Launcher Row
                    item(key = "practice_buttons") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                onClick = { viewModel.startPractice(PracticeMode.FLASHCARDS) },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("start_flashcards_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Style,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Flashcards",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        val countLabel = if (state.batchSize == 0 || state.filteredItems.size <= state.batchSize) {
                                            "${state.filteredItems.size} cards"
                                        } else {
                                            "Top ${state.batchSize} of ${state.filteredItems.size}"
                                        }
                                        Text(
                                            text = countLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                                        )
                                    }
                                }
                            }

                            Surface(
                                onClick = { viewModel.startPractice(PracticeMode.FILL_BLANK) },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("start_quiz_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Quiz,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Active Recall",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Text(
                                            text = "General meaning",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Bite-size Session Picker (huge help for 400+ word vaults!)
                    item(key = "batch_size_row") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Deck:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 2.dp)
                            )
                            listOf(10 to "10", 15 to "15", 20 to "20", 30 to "30", 50 to "50", 0 to "All").forEach { (sz, lbl) ->
                                FilterChip(
                                    selected = state.batchSize == sz,
                                    onClick = { viewModel.setBatchSize(sz) },
                                    label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }

                    // AI Memory Coach Card
                    item(key = "ai_coach_entry") {
                        Surface(
                            onClick = { viewModel.startPractice(PracticeMode.AI_COACH) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("start_ai_coach_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Psychology,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "AI Memory Coach",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                        Surface(
                                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(5.dp)
                                        ) {
                                            Text(
                                                text = "EXPERIMENTAL",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Memory hooks, stories, sentence lab & nuance quiz",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.82f)
                                    )
                                }
                            }
                        }
                    }

                    // Search Bar with AI Search & Filter Mode
                    item(key = "search_bar") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = state.searchQuery,
                                    onValueChange = viewModel::setSearchQuery,
                                    placeholder = {
                                        Text(
                                            if (state.aiSearchMode) "e.g. “hard verbs about emotion”"
                                            else "Search word, meaning, or tag"
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            if (state.aiSearchMode) Icons.Outlined.AutoAwesome else Icons.Outlined.Search,
                                            contentDescription = null,
                                            tint = if (state.aiSearchMode) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    trailingIcon = {
                                        if (state.searchQuery.isNotEmpty()) {
                                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        imeAction = if (state.aiSearchMode) ImeAction.Search else ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onSearch = { if (state.aiSearchMode) viewModel.runAiFilter() }
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("vocab_search_input")
                                )

                                Surface(
                                    onClick = {
                                        if (state.aiSearchMode && state.searchQuery.isNotBlank()) {
                                            viewModel.runAiFilter()
                                        } else {
                                            viewModel.toggleAiSearchMode()
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (state.aiSearchMode) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .height(56.dp)
                                        .testTag("ai_search_toggle_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (state.isAiFiltering) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        } else {
                                            Icon(
                                                Icons.Outlined.AutoAwesome,
                                                contentDescription = "AI Filter",
                                                tint = if (state.aiSearchMode) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Text(
                                            text = if (state.aiSearchMode && state.searchQuery.isNotBlank()) "Go" else "AI",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (state.aiSearchMode) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            // Quick AI Filter Presets
                            if (state.aiSearchMode && state.aiFilter == null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        "10 hardest words to review tonight",
                                        "Formal & literary words",
                                        "Emotions & personality",
                                        "Action verbs"
                                    ).forEach { preset ->
                                        FilterChip(
                                            selected = false,
                                            onClick = { viewModel.runAiFilter(preset) },
                                            label = { Text(preset, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }

                            // Active AI Filter Banner
                            state.aiFilter?.let { banner ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "AI Filter: ${banner.matchedIds.size} words",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                            TextButton(onClick = viewModel::clearAiFilter) {
                                                Text("Clear")
                                            }
                                        }
                                        Text(
                                            text = banner.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        if (banner.matchedIds.isNotEmpty()) {
                                            Row(
                                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Button(
                                                    onClick = {
                                                        viewModel.startPractice(
                                                            PracticeMode.FLASHCARDS,
                                                            state.filteredItems,
                                                            "AI Deck (${state.filteredItems.size})"
                                                        )
                                                    }
                                                ) {
                                                    Text("Study These")
                                                }
                                                OutlinedButton(
                                                    onClick = { viewModel.bulkSetPinned(banner.matchedIds, true) }
                                                ) {
                                                    Text("Pin All")
                                                }
                                                if (banner.suggestedTag.isNotBlank()) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            viewModel.bulkApplyTag(banner.matchedIds, banner.suggestedTag)
                                                        }
                                                    ) {
                                                        Text("Tag “${banner.suggestedTag}”")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Smart Auto-Status Filter Chips
                    item(key = "status_filter_chips") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VocabStatusFilter.entries.forEach { filter ->
                                val count = state.statusCounts[filter] ?: 0
                                if (filter == VocabStatusFilter.ALL || count > 0 || state.statusFilter == filter) {
                                    FilterChip(
                                        selected = state.statusFilter == filter,
                                        onClick = { viewModel.selectStatusFilter(filter) },
                                        label = { Text("${filter.label} ($count)") },
                                        modifier = Modifier.testTag("status_chip_${filter.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    // Custom Tag + Book Filter Chips
                    if (state.bookTitles.isNotEmpty() || state.customTags.isNotEmpty()) {
                        item(key = "book_filter_chips") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = state.selectedBook == null && state.selectedTag == null,
                                    onClick = {
                                        viewModel.selectBookFilter(null)
                                        viewModel.selectTagFilter(null)
                                    },
                                    label = { Text("All Books") }
                                )
                                state.customTags.forEach { tag ->
                                    FilterChip(
                                        selected = state.selectedTag.equals(tag, ignoreCase = true),
                                        onClick = {
                                            viewModel.selectTagFilter(
                                                if (state.selectedTag.equals(tag, ignoreCase = true)) null else tag
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Outlined.Label, contentDescription = null, modifier = Modifier.size(15.dp))
                                        },
                                        label = { Text(tag, maxLines = 1) }
                                    )
                                }
                                state.bookTitles.forEach { title ->
                                    FilterChip(
                                        selected = state.selectedBook == title,
                                        onClick = {
                                            viewModel.selectBookFilter(if (state.selectedBook == title) null else title)
                                        },
                                        label = {
                                            Text(
                                                text = title,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    item(key = "results_count_row") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Showing ${state.filteredItems.size} of ${state.allItems.size} · ${state.sortOrder.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Hold any card to select",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                }

                if (state.allItems.isEmpty()) {
                    item(key = "empty_vault") {
                        EmptyVaultCard()
                    }
                } else if (state.filteredItems.isEmpty()) {
                    item(key = "no_matches") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text(
                                text = "No saved words match your current filter or search.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(22.dp)
                            )
                        }
                    }
                } else {
                    items(state.filteredItems, key = { it.id }) { entry ->
                        val isSelected = entry.id in state.selectedIds
                        val dismissState = rememberSwipeToDismissBoxState(
                            confirmValueChange = { value ->
                                if (!state.isSelectionMode && value == SwipeToDismissBoxValue.EndToStart) {
                                    viewModel.deleteWord(entry)
                                    true
                                } else false
                            }
                        )
                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = false,
                            enableDismissFromEndToStart = !state.isSelectionMode,
                            backgroundContent = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(MaterialTheme.colorScheme.errorContainer)
                                        .padding(end = 20.dp),
                                    contentAlignment = Alignment.CenterEnd
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete word",
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        ) {
                            VocabWordCard(
                                entry = entry,
                                isSelectionMode = state.isSelectionMode,
                                isSelected = isSelected,
                                isFetchingGeneral = state.fetchingGeneralForId == entry.id,
                                onToggleSelect = { viewModel.toggleSelection(entry.id) },
                                onToggleMastery = {
                                    val learned = entry.masteryLevel == 0
                                    viewModel.recordReview(entry, learned)
                                },
                                onTogglePin = { viewModel.togglePinned(entry.id, !entry.isPinned) },
                                onEditTag = {
                                    tagDialogIds = setOf(entry.id)
                                    tagDialogInitial = entry.customTag
                                },
                                onFetchGeneralMeaning = { viewModel.fetchGeneralMeaningForLegacyWord(entry) },
                                onDelete = { viewModel.deleteWord(entry) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Tag Editor Dialog (single or bulk)
    tagDialogIds?.let { ids ->
        var tagDraft by remember(ids) { mutableStateOf(tagDialogInitial) }
        AlertDialog(
            onDismissRequest = { tagDialogIds = null },
            title = { Text(if (ids.size == 1) "Set Custom Tag" else "Tag ${ids.size} Words") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tagDraft,
                        onValueChange = { tagDraft = it },
                        label = { Text("Tag name (leave blank to clear)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (state.customTags.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.customTags.forEach { existing ->
                                FilterChip(
                                    selected = tagDraft.equals(existing, ignoreCase = true),
                                    onClick = { tagDraft = existing },
                                    label = { Text(existing) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (ids.size == 1) {
                        viewModel.setCustomTag(ids.first(), tagDraft)
                    } else {
                        viewModel.bulkApplyTag(ids, tagDraft)
                    }
                    tagDialogIds = null
                }) {
                    Text("Save Tag")
                }
            },
            dismissButton = {
                TextButton(onClick = { tagDialogIds = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VocabWordCard(
    entry: VocabEntity,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    isFetchingGeneral: Boolean,
    onToggleSelect: () -> Unit,
    onToggleMastery: () -> Unit,
    onTogglePin: () -> Unit,
    onEditTag: () -> Unit,
    onFetchGeneralMeaning: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    val highlightedSentence = remember(entry.sourceSentence, entry.word) {
        buildAnnotatedString {
            append(entry.sourceSentence)
            val match = Regex("\\b${Regex.escape(entry.word)}\\b", RegexOption.IGNORE_CASE)
                .find(entry.sourceSentence)
            if (match != null) {
                addStyle(
                    SpanStyle(fontWeight = FontWeight.Bold),
                    match.range.first,
                    match.range.last + 1
                )
            }
        }
    }

    val statusLabel = entry.autoStatusLabel
    val statusBg = when (statusLabel) {
        "STRUGGLING" -> MaterialTheme.colorScheme.errorContainer
        "MASTERED" -> SageSavedContainer
        "DUE" -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val statusFg = when (statusLabel) {
        "STRUGGLING" -> MaterialTheme.colorScheme.onErrorContainer
        "MASTERED" -> SageSaved
        "DUE" -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) onToggleSelect() else expanded = !expanded
                },
                onLongClick = onToggleSelect
            )
            .testTag("vocab_card_${entry.id}"),
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (isSelected) 1.5.dp else 1.dp,
            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSelectionMode) {
                    IconButton(onClick = onToggleSelect) {
                        Icon(
                            imageVector = if (isSelected) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                            contentDescription = if (isSelected) "Deselect word" else "Select word",
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = entry.word,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = entry.partOfSpeech,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Surface(color = statusBg, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = if (statusLabel == "STRUGGLING") "$statusLabel (${entry.lapsesCount}x)" else statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusFg,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (entry.customTag.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "#${entry.customTag}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = entry.generalMeaning.ifBlank { entry.englishMeaning },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = onTogglePin) {
                    Icon(
                        Icons.Outlined.PushPin,
                        contentDescription = if (entry.isPinned) "Unpin word" else "Pin word for focus",
                        tint = if (entry.isPinned) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (entry.hindiMeaning.isNotBlank() && expanded) {
                Text(
                    text = entry.hindiMeaning,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(end = 10.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    if (entry.generalMeaning.isBlank()) {
                        OutlinedButton(
                            onClick = onFetchGeneralMeaning,
                            enabled = !isFetchingGeneral
                        ) {
                            if (isFetchingGeneral) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Fetching…")
                            } else {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Fetch Separate General Meaning")
                            }
                        }
                    } else if (entry.generalMeaning != entry.englishMeaning) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "IN THIS CONTEXT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = entry.englishMeaning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Text(
                        text = highlightedSentence,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = LiterataFamily,
                            fontStyle = FontStyle.Italic
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (entry.contextNote.isNotBlank()) {
                        Text(
                            text = entry.contextNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${entry.bookTitle} · ${entry.reviewCount} reviews",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onEditTag) {
                                Icon(
                                    Icons.Outlined.Label,
                                    contentDescription = "Edit tag",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(onClick = onToggleMastery) {
                                Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = if (entry.masteryLevel >= 1) "Mark not learned" else "Mark mastered",
                                    tint = if (entry.masteryLevel >= 1) SageSaved else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(onClick = onDelete) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete ${entry.word}",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyVaultCard() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_vault),
                contentDescription = "Empty vocabulary vault illustration",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(14.dp)),
                contentScale = ContentScale.Crop
            )
            Text(
                text = "Your Vocabulary Vault is empty",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Open any book in your Library and hold an unfamiliar word to define it. Definitions are saved here automatically for flashcards, recall quizzes, and AI study decks.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
