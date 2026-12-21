package com.example.ui.vocab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.VocabEntity
import com.example.ui.theme.LiterataFamily
import com.example.ui.theme.SageSaved
import com.example.ui.theme.SageSavedContainer

@Composable
fun AiCoachScreen(
    items: List<VocabEntity>,
    viewModel: AiCoachViewModel,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onExit)

    LaunchedEffect(items) {
        viewModel.setWords(items)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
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
                    .widthIn(max = 680.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onExit, modifier = Modifier.testTag("ai_coach_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Vault")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "AI Memory Coach",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "EXPERIMENTAL",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "Active-memory workouts powered by your Groq keys",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Mode Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CoachTab.entries.forEach { tab ->
                        FilterChip(
                            selected = state.activeTab == tab,
                            onClick = { viewModel.selectTab(tab) },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag("coach_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                // Error Banner
                state.errorMessage?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                when (state.activeTab) {
                    CoachTab.HOOK -> MemoryHookTab(state, viewModel)
                    CoachTab.STORY -> StoryWeaverTab(state, viewModel)
                    CoachTab.SENTENCE -> SentenceLabTab(state, viewModel)
                    CoachTab.QUIZ -> NuanceQuizTab(state, viewModel)
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun WordSelectorHeader(
    entry: VocabEntity,
    index: Int,
    total: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onPrev, enabled = total > 1) {
                Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous word")
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = entry.word,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${index + 1} / $total  ·  ${entry.partOfSpeech}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onNext, enabled = total > 1) {
                Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next word")
            }
        }
    }
}

@Composable
private fun MemoryHookTab(state: AiCoachUiState, viewModel: AiCoachViewModel) {
    val entry = state.selectedWord ?: return
    WordSelectorHeader(entry, state.selectedWordIndex, state.words.size, viewModel::prevWord, viewModel::nextWord)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (entry.generalMeaning.isNotBlank() && entry.generalMeaning != entry.englishMeaning) {
                Text("General: ${entry.generalMeaning}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Context: ${entry.englishMeaning}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }

    Button(
        onClick = viewModel::generateMemoryHook,
        enabled = !state.isLoading,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("generate_memory_hook_button")
    ) {
        if (state.isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Crafting memory hook…")
        } else {
            Icon(Icons.Outlined.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Generate Memory Hook & Etymology")
        }
    }

    state.hookResult?.let { hook ->
        CoachInfoCard("VISUAL MNEMONIC", hook.mnemonic)
        if (hook.etymology.isNotBlank()) CoachInfoCard("ETYMOLOGY & ROOTS", hook.etymology)
        if (hook.misuseTrap.isNotBlank()) CoachInfoCard("COMMON MISUSE TRAP", hook.misuseTrap)
        if (hook.synonymsNuance.isNotEmpty()) {
            CoachInfoCard("SYNONYM NUANCES", hook.synonymsNuance.joinToString("\n• ", prefix = "• "))
        }
        if (hook.exampleSentences.isNotEmpty()) {
            CoachInfoCard("FRESH EXAMPLES", hook.exampleSentences.joinToString("\n\n") { "“$it”" })
        }
    }
}

@Composable
private fun StoryWeaverTab(state: AiCoachUiState, viewModel: AiCoachViewModel) {
    Text(
        text = "Weaves up to 5 words from your Vault into a short, memorable story so your brain remembers them together.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Button(
        onClick = viewModel::generateStory,
        enabled = !state.isLoading,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("generate_story_button")
    ) {
        if (state.isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Weaving story…")
        } else {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Weave Story From My Words")
        }
    }

    state.storyResult?.let { story ->
        val formattedStory = remember(story.story) {
            buildAnnotatedString {
                val regex = Regex("\\*\\*(.+?)\\*\\*")
                var cursor = 0
                regex.findAll(story.story).forEach { match ->
                    append(story.story.substring(cursor, match.range.first))
                    val start = length
                    append(match.groupValues[1])
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, length)
                    cursor = match.range.last + 1
                }
                if (cursor < story.story.length) append(story.story.substring(cursor))
            }
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(story.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = formattedStory,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = LiterataFamily,
                        lineHeight = 25.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (story.question.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("COMPREHENSION CHECK", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(story.question, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    if (state.storyAnswerRevealed) {
                        Text(story.answer, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = SageSaved)
                    } else {
                        OutlinedButton(onClick = viewModel::revealStoryAnswer) {
                            Text("Reveal Answer")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SentenceLabTab(state: AiCoachUiState, viewModel: AiCoachViewModel) {
    val entry = state.selectedWord ?: return
    WordSelectorHeader(entry, state.selectedWordIndex, state.words.size, viewModel::prevWord, viewModel::nextWord)

    Text(
        text = "Write your own sentence using “${entry.word}”. Score 4/5 or higher to automatically mark it Mastered!",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    OutlinedTextField(
        value = state.sentenceDraft,
        onValueChange = viewModel::updateSentenceDraft,
        label = { Text("Your sentence using “${entry.word}”") },
        minLines = 3,
        maxLines = 5,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sentence_lab_input")
    )

    Button(
        onClick = viewModel::evaluateSentence,
        enabled = !state.isLoading && state.sentenceDraft.isNotBlank(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("evaluate_sentence_button")
    ) {
        if (state.isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Evaluating…")
        } else {
            Text("Evaluate My Sentence")
        }
    }

    state.sentenceEval?.let { eval ->
        val good = eval.score >= 4
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (good) SageSavedContainer else MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, if (good) SageSaved else MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${eval.score}/5  ·  ${eval.verdict}",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (good) SageSaved else MaterialTheme.colorScheme.primary
                    )
                    if (good) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = "Mastered", tint = SageSaved)
                    }
                }
                Text(eval.feedback, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                if (eval.nuanceTip.isNotBlank()) {
                    Text("Nuance Tip: ${eval.nuanceTip}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (eval.upgradedSentence.isNotBlank()) {
                    Text(
                        text = "Polished: “${eval.upgradedSentence}”",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = LiterataFamily, fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun NuanceQuizTab(state: AiCoachUiState, viewModel: AiCoachViewModel) {
    val quiz = state.quizResult
    if (quiz == null) {
        Text(
            text = "Generates fresh contextual multiple-choice questions that test whether you truly know each word's nuance.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(
            onClick = viewModel::generateNuanceQuiz,
            enabled = !state.isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("generate_nuance_quiz_button")
        ) {
            if (state.isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Building quiz…")
            } else {
                Text("Start AI Nuance Quiz")
            }
        }
        return
    }

    if (state.quizCurrentIndex >= quiz.items.size) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SageSavedContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Quiz Complete!", style = MaterialTheme.typography.headlineMedium, color = SageSaved)
                Text(
                    text = "Score: ${state.quizScore} / ${quiz.items.size}",
                    style = MaterialTheme.typography.titleLarge,
                    color = SageSaved
                )
                Button(onClick = viewModel::generateNuanceQuiz) {
                    Text("New Quiz Set")
                }
            }
        }
        return
    }

    val item = quiz.items[state.quizCurrentIndex]
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "QUESTION ${state.quizCurrentIndex + 1} / ${quiz.items.size}  ·  ${item.word}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(item.question, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)

            item.options.forEachIndexed { idx, opt ->
                val selected = state.quizSelectedOption == idx
                val answered = state.quizSelectedOption != null
                val isCorrect = idx == item.correctIndex
                val bg = when {
                    answered && isCorrect -> SageSavedContainer
                    answered && selected && !isCorrect -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                }
                val fg = when {
                    answered && isCorrect -> SageSaved
                    answered && selected && !isCorrect -> MaterialTheme.colorScheme.onErrorContainer
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Surface(
                    onClick = { viewModel.selectQuizOption(idx) },
                    shape = RoundedCornerShape(12.dp),
                    color = bg,
                    border = BorderStroke(1.dp, if (answered && isCorrect) SageSaved else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = opt,
                        style = MaterialTheme.typography.bodyMedium,
                        color = fg,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                    )
                }
            }

            if (state.quizSelectedOption != null) {
                Text(
                    text = item.explanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = viewModel::nextQuizQuestion,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (state.quizCurrentIndex == quiz.items.lastIndex) "See Score" else "Next Question")
                }
            }
        }
    }
}

@Composable
private fun CoachInfoCard(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(body, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp), color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
