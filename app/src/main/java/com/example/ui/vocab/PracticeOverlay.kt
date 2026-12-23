package com.example.ui.vocab

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.VocabEntity
import com.example.ui.theme.LiterataFamily
import com.example.ui.theme.SageSaved
import com.example.ui.theme.SageSavedContainer

private data class FlashcardHistoryStep(
    val previousIndex: Int,
    val snapshot: VocabEntity,
    val wasMastered: Boolean,
    val insertedRequeueAtIndex: Int?
)

private data class SessionRatedItem(
    val entry: VocabEntity,
    val ratedMastered: Boolean
)

@Composable
fun FlashcardPracticeScreen(
    items: List<VocabEntity>,
    initialIndex: Int = 0,
    initialMissedIds: List<Long> = emptyList(),
    sessionLabel: String = "Flashcards",
    requeueMissedEnabled: Boolean = false,
    onToggleRequeueMissed: (Boolean) -> Unit = {},
    onRecordReview: (entry: VocabEntity, learned: Boolean) -> Unit,
    onRestoreSnapshot: (snapshot: VocabEntity) -> Unit,
    onTogglePin: (id: Long, pinned: Boolean) -> Unit = { _, _ -> },
    onSaveProgress: (wordIds: List<Long>, currentIndex: Int, missedIds: List<Long>) -> Unit = { _, _, _ -> },
    onClearProgress: () -> Unit = {},
    onExit: () -> Unit
) {
    BackHandler(onBack = onExit)

    val deck = remember(items.map { it.id }) {
        mutableStateListOf<VocabEntity>().apply { addAll(items) }
    }
    var roundNumber by remember { mutableIntStateOf(1) }
    var currentIndex by remember(items.map { it.id }) {
        mutableIntStateOf(initialIndex.coerceIn(0, (items.size).coerceAtLeast(0)))
    }
    var isFlipped by remember { mutableStateOf(false) }
    var masteredInSession by remember { mutableIntStateOf(0) }
    var learningInSession by remember { mutableIntStateOf(0) }
    val missedIds = remember(items.map { it.id }) {
        mutableStateListOf<Long>().apply { addAll(initialMissedIds) }
    }
    val history = remember(items.map { it.id }) { mutableStateListOf<FlashcardHistoryStep>() }
    val ratedItems = remember(items.map { it.id }) { mutableStateListOf<SessionRatedItem>() }
    var lastUndoBanner by remember { mutableStateOf<String?>(null) }

    val flipRotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "flashcard_flip"
    )

    // Persist progress on every step change so phone calls / exits never lose place
    LaunchedEffect(currentIndex, deck.size, missedIds.size) {
        if (currentIndex < deck.size && deck.isNotEmpty()) {
            onSaveProgress(deck.map { it.id }, currentIndex, missedIds.toList())
        } else if (deck.isNotEmpty() && currentIndex >= deck.size) {
            onClearProgress()
        }
    }

    fun performUndo() {
        val step = history.removeLastOrNull() ?: return
        step.insertedRequeueAtIndex?.let { idx ->
            if (idx in deck.indices && deck[idx].id == step.snapshot.id) {
                deck.removeAt(idx)
            }
        }
        onRestoreSnapshot(step.snapshot)
        if (step.wasMastered) {
            masteredInSession = (masteredInSession - 1).coerceAtLeast(0)
        } else {
            learningInSession = (learningInSession - 1).coerceAtLeast(0)
            missedIds.remove(step.snapshot.id)
        }
        ratedItems.removeAll { it.entry.id == step.snapshot.id }
        currentIndex = step.previousIndex.coerceIn(0, (deck.size - 1).coerceAtLeast(0))
        isFlipped = false
        lastUndoBanner = "Undid \"${step.snapshot.word}\""
    }

    fun rateCurrent(learned: Boolean) {
        val card = deck.getOrNull(currentIndex) ?: return
        onRecordReview(card, learned)
        var insertedIdx: Int? = null
        if (learned) {
            masteredInSession++
            missedIds.remove(card.id)
        } else {
            learningInSession++
            if (!missedIds.contains(card.id)) missedIds.add(card.id)
            if (requeueMissedEnabled && currentIndex + 1 < deck.size) {
                val target = (currentIndex + 4).coerceAtMost(deck.size)
                deck.add(target, card.copy(masteryLevel = 0, lapsesCount = card.lapsesCount + 1))
                insertedIdx = target
            }
        }
        ratedItems.removeAll { it.entry.id == card.id }
        ratedItems.add(SessionRatedItem(card, learned))
        history.add(
            FlashcardHistoryStep(
                previousIndex = currentIndex,
                snapshot = card,
                wasMastered = learned,
                insertedRequeueAtIndex = insertedIdx
            )
        )
        isFlipped = false
        lastUndoBanner = null
        currentIndex++
    }

    fun startMissedRound() {
        val missedList = deck
            .filter { it.id in missedIds }
            .distinctBy { it.id }
            .ifEmpty { ratedItems.filterNot { it.ratedMastered }.map { it.entry }.distinctBy { it.id } }
        if (missedList.isEmpty()) return
        deck.clear()
        deck.addAll(missedList)
        missedIds.clear()
        history.clear()
        ratedItems.clear()
        masteredInSession = 0
        learningInSession = 0
        currentIndex = 0
        isFlipped = false
        lastUndoBanner = null
        roundNumber++
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header with Back + Title + Undo
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onExit, modifier = Modifier.testTag("practice_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Exit flashcards")
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (roundNumber > 1) "Retry Round $roundNumber" else sessionLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1
                        )
                        Text(
                            text = if (currentIndex < deck.size) {
                                "${currentIndex + 1} / ${deck.size}  ·  ${missedIds.size} missed"
                            } else {
                                "Round Complete"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { performUndo() },
                        enabled = history.isNotEmpty(),
                        modifier = Modifier.testTag("flashcard_undo_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = "Undo last rating",
                            tint = if (history.isNotEmpty()) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        )
                    }
                }

                // Re-queue Missed toggle + subtle Undo banner
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = requeueMissedEnabled,
                        onClick = { onToggleRequeueMissed(!requeueMissedEnabled) },
                        leadingIcon = {
                            Icon(Icons.Outlined.Repeat, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("Repeat missed in deck", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("flashcard_requeue_toggle")
                    )
                    lastUndoBanner?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = {
                        if (deck.isEmpty()) 0f else (currentIndex.toFloat() / deck.size.toFloat()).coerceIn(0f, 1f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                )

                if (currentIndex >= deck.size) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val remainingMissedCount = ratedItems.count { !it.ratedMastered }
                        SessionSummaryCard(
                            title = if (remainingMissedCount == 0) "All Cards Mastered!" else "Deck Complete!",
                            primaryStat = "${ratedItems.count { it.ratedMastered }}",
                            primaryLabel = "Mastered",
                            secondaryStat = "$remainingMissedCount",
                            secondaryLabel = "Missed",
                            missedCount = remainingMissedCount,
                            onRetryMissed = { startMissedRound() },
                            onRestart = {
                                deck.clear()
                                deck.addAll(items)
                                missedIds.clear()
                                history.clear()
                                ratedItems.clear()
                                currentIndex = 0
                                isFlipped = false
                                masteredInSession = 0
                                learningInSession = 0
                                roundNumber = 1
                            },
                            onDone = {
                                onClearProgress()
                                onExit()
                            }
                        )

                        // Quick Review & Flip-Back List (fixes accidental "Mastered" on the final card too!)
                        if (ratedItems.isNotEmpty()) {
                            Text(
                                text = "Tap any word to flip its status before retrying:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            ratedItems.forEachIndexed { idx, rated ->
                                Surface(
                                    onClick = {
                                        val nowMastered = !rated.ratedMastered
                                        ratedItems[idx] = rated.copy(ratedMastered = nowMastered)
                                        onRecordReview(rated.entry, nowMastered)
                                        if (nowMastered) {
                                            missedIds.remove(rated.entry.id)
                                        } else if (!missedIds.contains(rated.entry.id)) {
                                            missedIds.add(rated.entry.id)
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (rated.ratedMastered) SageSavedContainer.copy(alpha = 0.65f)
                                    else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = rated.entry.word,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = rated.entry.generalMeaning.ifBlank { rated.entry.englishMeaning },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        Text(
                                            text = if (rated.ratedMastered) "Mastered" else "Missed",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (rated.ratedMastered) SageSaved else MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                } else {
                    val card = deck[currentIndex]

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(360.dp)
                                .graphicsLayer {
                                    rotationY = flipRotation
                                    cameraDistance = 12f * density
                                }
                                .clip(RoundedCornerShape(24.dp))
                                .clickable { isFlipped = !isFlipped }
                                .testTag("flashcard_surface"),
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shadowElevation = 2.dp
                        ) {
                            if (flipRotation <= 90f) {
                                // FRONT: Word + Status tags + Pin + Context Sentence
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    text = card.partOfSpeech.uppercase(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                            StatusTagBadge(card = card)
                                        }
                                        IconButton(onClick = {
                                            val nextPin = !card.isPinned
                                            deck[currentIndex] = card.copy(isPinned = nextPin)
                                            onTogglePin(card.id, nextPin)
                                        }) {
                                            Icon(
                                                Icons.Outlined.PushPin,
                                                contentDescription = if (card.isPinned) "Unpin word" else "Pin for focus",
                                                tint = if (card.isPinned) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            text = card.word,
                                            style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = "“${card.sourceSentence}”",
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontFamily = LiterataFamily,
                                                fontStyle = FontStyle.Italic,
                                                lineHeight = 22.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            maxLines = 5
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.TouchApp,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Tap card to reveal meanings",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                // BACK: General Meaning + Context Meaning + Hindi (mirrored correctly)
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { rotationY = 180f }
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = card.word,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (card.generalMeaning.isNotBlank() && card.generalMeaning != card.englishMeaning) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = "GENERAL MEANING",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = card.generalMeaning,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = if (card.generalMeaning.isNotBlank() && card.generalMeaning != card.englishMeaning) "IN THIS CONTEXT" else "MEANING",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = card.englishMeaning,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 25.sp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    if (card.hindiMeaning.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Surface(
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = card.hindiMeaning,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = card.bookTitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = { rateCurrent(learned = false) },
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("flashcard_learning_button")
                        ) {
                            Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Still Learning")
                        }

                        Button(
                            onClick = { rateCurrent(learned = true) },
                            colors = ButtonDefaults.buttonColors(containerColor = SageSaved),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("flashcard_mastered_button")
                        ) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Mastered")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveRecallQuizScreen(
    items: List<VocabEntity>,
    initialIndex: Int = 0,
    initialMissedIds: List<Long> = emptyList(),
    sessionLabel: String = "Active Recall",
    onRecordReview: (entry: VocabEntity, learned: Boolean) -> Unit,
    onSaveProgress: (wordIds: List<Long>, currentIndex: Int, missedIds: List<Long>) -> Unit = { _, _, _ -> },
    onClearProgress: () -> Unit = {},
    onExit: () -> Unit
) {
    BackHandler(onBack = onExit)

    val quizItems = remember(items.map { it.id }) {
        mutableStateListOf<VocabEntity>().apply { addAll(items) }
    }
    var roundNumber by remember { mutableIntStateOf(1) }
    var currentIndex by remember(items.map { it.id }) {
        mutableIntStateOf(initialIndex.coerceIn(0, (items.size).coerceAtLeast(0)))
    }
    var typedAnswer by remember { mutableStateOf("") }
    var hintLevel by remember { mutableIntStateOf(0) }
    var checked by remember { mutableStateOf(false) }
    var isCorrect by remember { mutableStateOf(false) }
    var correctCount by remember { mutableIntStateOf(0) }
    val missedIds = remember(items.map { it.id }) {
        mutableStateListOf<Long>().apply { addAll(initialMissedIds) }
    }

    LaunchedEffect(currentIndex, quizItems.size, missedIds.size) {
        if (currentIndex < quizItems.size && quizItems.isNotEmpty()) {
            onSaveProgress(quizItems.map { it.id }, currentIndex, missedIds.toList())
        } else if (quizItems.isNotEmpty() && currentIndex >= quizItems.size) {
            onClearProgress()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onExit, modifier = Modifier.testTag("quiz_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Exit quiz")
                    }
                    Text(
                        text = if (roundNumber > 1) "Retry Round $roundNumber" else sessionLabel,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (currentIndex < quizItems.size) "${currentIndex + 1} / ${quizItems.size}" else "Done",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                }

                LinearProgressIndicator(
                    progress = {
                        if (quizItems.isEmpty()) 0f else (currentIndex.toFloat() / quizItems.size.toFloat()).coerceIn(0f, 1f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                )

                if (currentIndex >= quizItems.size) {
                    val accuracy = if (quizItems.isEmpty()) 0 else ((correctCount * 100f) / quizItems.size).toInt()
                    SessionSummaryCard(
                        title = if (missedIds.isEmpty()) "Perfect Recall!" else "Recall Complete!",
                        primaryStat = "$accuracy%",
                        primaryLabel = "Accuracy",
                        secondaryStat = "$correctCount/${quizItems.size}",
                        secondaryLabel = "Correct",
                        missedCount = missedIds.size,
                        onRetryMissed = {
                            val retryList = quizItems.filter { it.id in missedIds }.distinctBy { it.id }
                            if (retryList.isNotEmpty()) {
                                quizItems.clear()
                                quizItems.addAll(retryList)
                                missedIds.clear()
                                currentIndex = 0
                                typedAnswer = ""
                                hintLevel = 0
                                checked = false
                                isCorrect = false
                                correctCount = 0
                                roundNumber++
                            }
                        },
                        onRestart = {
                            quizItems.clear()
                            quizItems.addAll(items)
                            missedIds.clear()
                            currentIndex = 0
                            typedAnswer = ""
                            hintLevel = 0
                            checked = false
                            isCorrect = false
                            correctCount = 0
                            roundNumber = 1
                        },
                        onDone = {
                            onClearProgress()
                            onExit()
                        }
                    )
                } else {
                    val current = quizItems[currentIndex]
                    val hasGeneralMeaning = current.displayGeneralMeaning.isNotBlank()
                    val promptMeaning = if (hasGeneralMeaning) {
                        current.displayGeneralMeaning
                    } else {
                        current.englishMeaning
                    }
                    val maskedSentence = remember(current.id) {
                        val regex = Regex("\\b${Regex.escape(current.word)}\\b", RegexOption.IGNORE_CASE)
                        if (regex.containsMatchIn(current.sourceSentence)) {
                            current.sourceSentence.replace(regex, "_____")
                        } else {
                            "${current.sourceSentence} (_____)"
                        }
                    }

                    val checkAnswer = {
                        if (!checked && typedAnswer.isNotBlank()) {
                            val match = typedAnswer.trim().equals(current.word.trim(), ignoreCase = true)
                            isCorrect = match
                            checked = true
                            if (match) {
                                correctCount++
                                missedIds.remove(current.id)
                                onRecordReview(current, true)
                            } else {
                                if (!missedIds.contains(current.id)) missedIds.add(current.id)
                                onRecordReview(current, false)
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = current.partOfSpeech.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = if (hasGeneralMeaning) "GENERAL MEANING" else "LEGACY DEFINITION",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            // Strictly shows ONLY the general meaning for recall prompt!
                            Text(
                                text = promptMeaning,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "“$maskedSentence”",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = LiterataFamily,
                                        fontStyle = FontStyle.Italic,
                                        lineHeight = 22.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }

                            if (hintLevel > 0) {
                                val w = current.word.trim()
                                val first = w.firstOrNull() ?: '?'
                                val last = w.lastOrNull() ?: '?'
                                val hintText = if (hintLevel == 1) {
                                    "Hint: Starts with \"$first\" and ends with \"$last\""
                                } else {
                                    "Hint: Starts with \"$first\", ends with \"$last\" • ${w.length} letters"
                                }
                                Text(
                                    text = hintText,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = typedAnswer,
                        onValueChange = { if (!checked) typedAnswer = it },
                        label = { Text("Type the word from memory") },
                        singleLine = true,
                        enabled = !checked,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { checkAnswer() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_answer_input")
                    )

                    if (checked) {
                        Surface(
                            color = if (isCorrect) SageSavedContainer else MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isCorrect) "Correct! Marked as mastered." else "Answer: ${current.word}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isCorrect) SageSaved else MaterialTheme.colorScheme.onErrorContainer
                                )
                                if (current.hindiMeaning.isNotBlank()) {
                                    Text(
                                        text = current.hindiMeaning,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isCorrect) SageSaved else MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                // Override accidental wrong/right grading
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!isCorrect) {
                                        TextButton(
                                            onClick = {
                                                isCorrect = true
                                                correctCount++
                                                missedIds.remove(current.id)
                                                onRecordReview(current, true)
                                            },
                                            modifier = Modifier.testTag("quiz_override_correct")
                                        ) {
                                            Text("Typo? Mark Correct", color = SageSaved)
                                        }
                                    } else {
                                        TextButton(
                                            onClick = {
                                                isCorrect = false
                                                correctCount = (correctCount - 1).coerceAtLeast(0)
                                                if (!missedIds.contains(current.id)) missedIds.add(current.id)
                                                onRecordReview(current, false)
                                            },
                                            modifier = Modifier.testTag("quiz_override_learning")
                                        ) {
                                            Text("Keep Learning", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!checked) {
                            OutlinedButton(
                                onClick = { if (hintLevel < 2) hintLevel++ },
                                enabled = hintLevel < 2,
                                modifier = Modifier.testTag("quiz_hint_button")
                            ) {
                                Icon(Icons.Outlined.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (hintLevel == 0) "Hint" else if (hintLevel == 1) "More Hint" else "Max Hint")
                            }

                            Button(
                                onClick = checkAnswer,
                                enabled = typedAnswer.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("quiz_check_button")
                            ) {
                                Text("Check Answer")
                            }
                        } else {
                            Button(
                                onClick = {
                                    currentIndex++
                                    typedAnswer = ""
                                    hintLevel = 0
                                    checked = false
                                    isCorrect = false
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("quiz_next_button")
                            ) {
                                Text(if (currentIndex == quizItems.lastIndex) "See Results" else "Next Word")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusTagBadge(card: VocabEntity) {
    val label = card.autoStatusLabel
    val bg = when (label) {
        "STRUGGLING" -> MaterialTheme.colorScheme.errorContainer
        "MASTERED" -> SageSavedContainer
        "DUE" -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = when (label) {
        "STRUGGLING" -> MaterialTheme.colorScheme.onErrorContainer
        "MASTERED" -> SageSaved
        "DUE" -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Text(
            text = if (card.lapsesCount > 0 && label == "STRUGGLING") "$label (${card.lapsesCount}x)" else label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SessionSummaryCard(
    title: String,
    primaryStat: String,
    primaryLabel: String,
    secondaryStat: String,
    secondaryLabel: String,
    missedCount: Int,
    onRetryMissed: () -> Unit,
    onRestart: () -> Unit,
    onDone: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = primaryStat,
                        style = MaterialTheme.typography.displaySmall,
                        color = SageSaved
                    )
                    Text(
                        text = primaryLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = secondaryStat,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = secondaryLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (missedCount > 0) {
                Button(
                    onClick = onRetryMissed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("retry_missed_button")
                ) {
                    Icon(Icons.Outlined.Repeat, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Retry $missedCount Missed ${if (missedCount == 1) "Word" else "Words"}")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onRestart,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Full Again")
                }
                OutlinedButton(
                    onClick = onDone,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Back to Vault")
                }
            }
        }
    }
}
