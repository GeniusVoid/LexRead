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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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

@Composable
fun FlashcardPracticeScreen(
    items: List<VocabEntity>,
    onUpdateMastery: (id: Long, masteryLevel: Int) -> Unit,
    onExit: () -> Unit
) {
    BackHandler(onBack = onExit)

    val deck = remember(items.map { it.id }) {
        items.sortedBy { it.masteryLevel }.ifEmpty { items }
    }
    var currentIndex by remember { mutableIntStateOf(0) }
    var isFlipped by remember { mutableStateOf(false) }
    var masteredInSession by remember { mutableIntStateOf(0) }
    var learningInSession by remember { mutableIntStateOf(0) }

    val flipRotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "flashcard_flip"
    )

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
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onExit, modifier = Modifier.testTag("practice_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Exit flashcards")
                    }
                    Text(
                        text = "Flashcards",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (currentIndex < deck.size) "${currentIndex + 1} / ${deck.size}" else "Done",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 12.dp)
                    )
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
                    SessionSummaryCard(
                        title = "Deck Complete!",
                        primaryStat = "$masteredInSession",
                        primaryLabel = "Mastered",
                        secondaryStat = "$learningInSession",
                        secondaryLabel = "Still Learning",
                        onRestart = {
                            currentIndex = 0
                            isFlipped = false
                            masteredInSession = 0
                            learningInSession = 0
                        },
                        onDone = onExit
                    )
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
                                .height(340.dp)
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
                                // FRONT: Word + Context Sentence
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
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
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = card.word,
                                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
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
                                    Spacer(modifier = Modifier.height(24.dp))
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
                                            text = "Tap card to reveal meaning",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                // BACK: Meaning + Hindi Meaning (mirrored so text reads correctly)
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
                                            text = "General: ${card.generalMeaning}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = card.englishMeaning,
                                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 25.sp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    if (card.hindiMeaning.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(14.dp))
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
                                    Spacer(modifier = Modifier.height(16.dp))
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
                            onClick = {
                                onUpdateMastery(card.id, 0)
                                learningInSession++
                                isFlipped = false
                                currentIndex++
                            },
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
                            onClick = {
                                onUpdateMastery(card.id, 1)
                                masteredInSession++
                                isFlipped = false
                                currentIndex++
                            },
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
    onUpdateMastery: (id: Long, masteryLevel: Int) -> Unit,
    onExit: () -> Unit
) {
    BackHandler(onBack = onExit)

    val quizItems = remember(items.map { it.id }) { items.shuffled() }
    var currentIndex by remember { mutableIntStateOf(0) }
    var typedAnswer by remember { mutableStateOf("") }
    var hintLevel by remember { mutableIntStateOf(0) } // 0 = none, 1 = first+last, 2 = +length
    var checked by remember { mutableStateOf(false) }
    var isCorrect by remember { mutableStateOf(false) }
    var correctCount by remember { mutableIntStateOf(0) }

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
                        text = "Active Recall",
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
                        title = "Recall Complete!",
                        primaryStat = "$accuracy%",
                        primaryLabel = "Accuracy",
                        secondaryStat = "$correctCount/${quizItems.size}",
                        secondaryLabel = "Correct",
                        onRestart = {
                            currentIndex = 0
                            typedAnswer = ""
                            hintLevel = 0
                            checked = false
                            isCorrect = false
                            correctCount = 0
                        },
                        onDone = onExit
                    )
                } else {
                    val current = quizItems[currentIndex]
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
                                onUpdateMastery(current.id, 1)
                            } else {
                                onUpdateMastery(current.id, 0)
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

                            Text(
                                text = current.englishMeaning,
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
                                verticalArrangement = Arrangement.spacedBy(4.dp)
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
private fun SessionSummaryCard(
    title: String,
    primaryStat: String,
    primaryLabel: String,
    secondaryStat: String,
    secondaryLabel: String,
    onRestart: () -> Unit,
    onDone: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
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
                    Text("Again")
                }
                Button(
                    onClick = onDone,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Back to Vault")
                }
            }
        }
    }
}
