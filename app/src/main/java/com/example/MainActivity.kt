package com.example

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
import com.example.ui.vocab.PracticeMode
import com.example.ui.vocab.VocabScreen
import com.example.ui.vocab.VocabViewModel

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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LexReadTheme {
                LexReadRootApp()
            }
        }
    }
}

@Composable
private fun LexReadRootApp() {
    val app = LocalContext.current.applicationContext as LexReadApp
    var activeTab by rememberSaveable { mutableStateOf(MainTab.LIBRARY) }
    var activeBookId by rememberSaveable { mutableStateOf<Long?>(null) }

    val libraryViewModel: LibraryViewModel = viewModel(
        factory = LibraryViewModel.Factory(app.bookRepository, app.vocabRepository)
    )
    val vocabViewModel: VocabViewModel = viewModel(
        factory = VocabViewModel.Factory(app.vocabRepository)
    )
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(app.preferences, app.groqClient)
    )

    val vocabState by vocabViewModel.uiState.collectAsStateWithLifecycle()

    val currentBookId = activeBookId
    if (currentBookId != null) {
        val readerViewModel: ReaderViewModel = viewModel(
            key = "reader_$currentBookId",
            factory = ReaderViewModel.Factory(
                bookId = currentBookId,
                bookRepository = app.bookRepository,
                vocabRepository = app.vocabRepository,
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
                MainTab.VOCABULARY -> VocabScreen(viewModel = vocabViewModel)
                MainTab.SETTINGS -> SettingsScreen(viewModel = settingsViewModel)
            }
        }
    }
}
