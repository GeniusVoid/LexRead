package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.theme.LexReadTheme
import com.example.ui.vocab.AiCoachViewModel
import com.example.ui.vocab.PracticeMode
import com.example.ui.vocab.VocabScreen
import com.example.ui.vocab.VocabViewModel
import kotlinx.coroutines.flow.MutableStateFlow

enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    LIBRARY("Library", Icons.Filled.LocalLibrary, Icons.Outlined.LocalLibrary, "nav_library"),
    VOCABULARY("Vocabulary", Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks, "nav_vocabulary"),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
}

class MainActivity : ComponentActivity() {

    private val incomingSharedUris = MutableStateFlow<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        setContent {
            LexReadTheme {
                val pendingUris by incomingSharedUris.collectAsStateWithLifecycle()
                LexReadRootApp(
                    pendingSharedUris = pendingUris,
                    onConsumeSharedUris = { incomingSharedUris.value = emptyList() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val uris = extractSharedUris(intent)
        if (uris.isNotEmpty()) {
            incomingSharedUris.value = uris
        }
    }

    private fun extractSharedUris(intent: Intent): List<Uri> {
        return when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.data?.let { listOf(it) } ?: emptyList()
            }
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                }
                val clipUri = intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                listOfNotNull(streamUri ?: clipUri).distinct()
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streamList = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }.orEmpty()
                if (streamList.isNotEmpty()) {
                    streamList.distinct()
                } else {
                    buildList {
                        val clip = intent.clipData ?: return@buildList
                        for (i in 0 until clip.itemCount) {
                            clip.getItemAt(i).uri?.let { add(it) }
                        }
                    }.distinct()
                }
            }
            else -> emptyList()
        }
    }
}

@Composable
private fun LexReadRootApp(
    pendingSharedUris: List<Uri>,
    onConsumeSharedUris: () -> Unit
) {
    val app = LocalContext.current.applicationContext as LexReadApp
    var activeTab by rememberSaveable { mutableStateOf(MainTab.LIBRARY) }
    var activeBookId by rememberSaveable { mutableStateOf<Long?>(null) }

    val libraryViewModel: LibraryViewModel = viewModel(
        factory = LibraryViewModel.Factory(
            app.bookRepository,
            app.vocabRepository,
            app.preferences,
            app.backupManager
        )
    )
    val vocabViewModel: VocabViewModel = viewModel(
        factory = VocabViewModel.Factory(
            app.vocabRepository,
            app.backupManager,
            app.preferences,
            app.groqClient
        )
    )
    val aiCoachViewModel: AiCoachViewModel = viewModel(
        factory = AiCoachViewModel.Factory(app.groqClient, app.preferences, app.vocabRepository)
    )
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(app.preferences, app.groqClient, app.backupManager)
    )

    // Handle files shared via Android Share sheet or "Open with"
    LaunchedEffect(pendingSharedUris) {
        if (pendingSharedUris.isNotEmpty()) {
            val uris = pendingSharedUris
            onConsumeSharedUris()
            activeTab = MainTab.LIBRARY
            libraryViewModel.importMultipleBooks(uris) { singleBook ->
                activeBookId = singleBook.id
            }
        }
    }

    val vocabState by vocabViewModel.uiState.collectAsStateWithLifecycle()

    val currentBookId = activeBookId
    if (currentBookId != null) {
        val readerViewModel: ReaderViewModel = viewModel(
            key = "reader_$currentBookId",
            factory = ReaderViewModel.Factory(
                bookId = currentBookId,
                bookRepository = app.bookRepository,
                vocabRepository = app.vocabRepository,
                noteRepository = app.noteRepository,
                backupManager = app.backupManager,
                preferences = app.preferences,
                groqClient = app.groqClient,
                fontManager = app.fontManager
            )
        )
        ReaderScreen(
            viewModel = readerViewModel,
            onBack = { activeBookId = null },
            onOpenSettings = {
                activeBookId = null
                activeTab = MainTab.SETTINGS
            },
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    val hideBottomBar = activeTab == MainTab.VOCABULARY && vocabState.practiceMode != PracticeMode.NONE

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!hideBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    windowInsets = WindowInsets.navigationBars
                ) {
                    MainTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = { activeTab = tab },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            when (activeTab) {
                MainTab.LIBRARY -> LibraryScreen(
                    viewModel = libraryViewModel,
                    onOpenBook = { bookId -> activeBookId = bookId },
                    onNavigateToVocab = { activeTab = MainTab.VOCABULARY }
                )
                MainTab.VOCABULARY -> VocabScreen(
                    viewModel = vocabViewModel,
                    aiCoachViewModel = aiCoachViewModel
                )
                MainTab.SETTINGS -> SettingsScreen(viewModel = settingsViewModel)
            }
        }
    }
}
