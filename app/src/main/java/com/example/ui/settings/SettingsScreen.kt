package com.example.ui.settings

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.GroqSettings
import com.example.data.local.ReaderSettings
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SageSaved
import com.example.ui.theme.SageSavedContainer
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val groq = state.groqSettings
    val reader = state.readerSettings
    val backup = state.backupSettings

    var newKeyDraft by remember { mutableStateOf("") }
    var newKeyVisible by remember { mutableStateOf(false) }
    var revealedKeys by remember { mutableStateOf(setOf<String>()) }
    var customModelDraft by remember { mutableStateOf(groq.customModelId) }
    var promptDraft by remember { mutableStateOf(groq.customSystemPrompt) }
    var modelDropdownExpanded by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            viewModel.onBackupFolderSelected(context, uri)
        }
    }

    LaunchedEffect(groq.customModelId) {
        if (customModelDraft.isEmpty() && groq.customModelId.isNotEmpty()) {
            customModelDraft = groq.customModelId
        }
    }
    LaunchedEffect(groq.customSystemPrompt) {
        if (promptDraft != groq.customSystemPrompt && (promptDraft.isEmpty() || groq.customSystemPrompt.isEmpty())) {
            promptDraft = groq.customSystemPrompt
        }
    }

    val modelOptions = remember(groq.fetchedModels) {
        (GroqSettings.PRESET_MODELS + groq.fetchedModels).distinct()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "settings_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Backup folder, failover API keys, reader controls & AI prompt",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 1. Backup & Auto-Restore Folder Card
                item(key = "backup_folder_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.FolderOpen,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Backup & Auto-Restore Folder",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Text(
                                text = "Choose a folder on your device so imported books, settings, vocabulary, and line notes stay backed up. After reinstalling, select the same folder to auto-restore everything.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            val folderConnected = backup.folderUri.isNotBlank()
                            Surface(
                                color = if (folderConnected) SageSavedContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (folderConnected) "Folder Connected" else "No folder selected",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (folderConnected) SageSaved else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (folderConnected) {
                                        val lastStr = if (backup.lastBackupAt > 0L) {
                                            "Last backed up ${DateUtils.getRelativeTimeSpanString(backup.lastBackupAt)}"
                                        } else {
                                            "Ready for automatic backup"
                                        }
                                        Text(
                                            text = lastStr,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Include API keys in local backup",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Restores your Groq keys automatically on reinstall",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = backup.includeApiKeysInBackup,
                                    onCheckedChange = viewModel::setIncludeApiKeysInBackup,
                                    modifier = Modifier.testTag("backup_include_keys_switch")
                                )
                            }

                            Button(
                                onClick = { folderPicker.launch(null) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("choose_backup_folder_button")
                            ) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (folderConnected) "Change / Re-link Folder" else "Choose Backup Folder")
                            }

                            if (folderConnected) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = viewModel::backupNow,
                                        enabled = !state.isBackingUp && !state.isRestoring,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("backup_now_button")
                                    ) {
                                        if (state.isBackingUp) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (state.isBackingUp) "Saving…" else "Backup Now")
                                    }

                                    OutlinedButton(
                                        onClick = viewModel::restoreNow,
                                        enabled = !state.isBackingUp && !state.isRestoring,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("restore_now_button")
                                    ) {
                                        if (state.isRestoring) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (state.isRestoring) "Restoring…" else "Restore")
                                    }
                                }
                            }

                            state.backupMessage?.let { msg ->
                                FeedbackBanner(message = msg, ok = state.backupOk == true)
                            }
                        }
                    }
                }

                // 2. Multi-API Key Failover Manager Card
                item(key = "groq_key_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Key,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Groq API Keys (Auto-Failover)",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Text(
                                text = "Add one or more keys. If the primary key hits a rate limit or error, LexRead automatically retries with your backup keys.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            val keys = groq.activeKeys
                            if (keys.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    keys.forEachIndexed { index, key ->
                                        val isRevealed = revealedKeys.contains(key)
                                        val masked = if (isRevealed) key else maskKey(key)
                                        val isTestingThis = state.testingKey == key
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (index == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = if (index == 0) MaterialTheme.colorScheme.primaryContainer
                                                        else MaterialTheme.colorScheme.tertiaryContainer
                                                    ) {
                                                        Text(
                                                            text = if (index == 0) "PRIMARY" else "BACKUP #${index + 1}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (index == 0) MaterialTheme.colorScheme.onPrimaryContainer
                                                            else MaterialTheme.colorScheme.onTertiaryContainer,
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        IconButton(
                                                            onClick = {
                                                                revealedKeys = if (isRevealed) revealedKeys - key else revealedKeys + key
                                                            }
                                                        ) {
                                                            Icon(
                                                                imageVector = if (isRevealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                                                contentDescription = if (isRevealed) "Hide key" else "Show key",
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                        if (index > 0) {
                                                            IconButton(
                                                                onClick = { viewModel.moveKeyToPrimary(key) }
                                                            ) {
                                                                Icon(
                                                                    Icons.Outlined.ArrowUpward,
                                                                    contentDescription = "Make primary",
                                                                    modifier = Modifier.size(18.dp),
                                                                    tint = MaterialTheme.colorScheme.primary
                                                                )
                                                            }
                                                        }
                                                        IconButton(
                                                            onClick = { viewModel.removeApiKey(key) }
                                                        ) {
                                                            Icon(
                                                                Icons.Outlined.DeleteOutline,
                                                                contentDescription = "Remove key",
                                                                modifier = Modifier.size(18.dp),
                                                                tint = MaterialTheme.colorScheme.error
                                                            )
                                                        }
                                                    }
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = masked,
                                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    TextButton(
                                                        onClick = { viewModel.testSingleKey(key) },
                                                        enabled = !state.isTestingConnection
                                                    ) {
                                                        if (isTestingThis) {
                                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                                        } else {
                                                            Text("Test")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = newKeyDraft,
                                    onValueChange = { newKeyDraft = it },
                                    label = { Text("Add key (gsk_...)") },
                                    singleLine = true,
                                    visualTransformation = if (newKeyVisible) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    trailingIcon = {
                                        IconButton(onClick = { newKeyVisible = !newKeyVisible }) {
                                            Icon(
                                                imageVector = if (newKeyVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                                contentDescription = if (newKeyVisible) "Hide API key" else "Show API key"
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("groq_api_key_input")
                                )

                                Button(
                                    onClick = {
                                        viewModel.addApiKey(newKeyDraft)
                                        newKeyDraft = ""
                                    },
                                    enabled = newKeyDraft.trim().isNotEmpty(),
                                    modifier = Modifier.testTag("add_groq_key_button")
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = "Add API key", modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add")
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys"))
                                            )
                                        }
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Get free keys at console.groq.com/keys",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            if (keys.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = viewModel::testAllKeys,
                                    enabled = !state.isTestingConnection,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("test_groq_connection_button")
                                ) {
                                    if (state.isTestingConnection && state.testingKey == null) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Testing keys…")
                                    } else {
                                        Text("Test Failover Connection")
                                    }
                                }
                            }

                            state.connectionMessage?.let { msg ->
                                FeedbackBanner(message = msg, ok = state.connectionOk == true)
                            }
                        }
                    }
                }

                // 3. Reader Interaction Controls Card (Hold duration + Highlight saved words)
                item(key = "reader_controls_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.TouchApp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Reader Controls",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Hold-to-Define Duration",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = String.format("%.1fs", reader.holdToDefineMs / 1000f),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            Slider(
                                value = reader.holdToDefineMs.toFloat(),
                                onValueChange = { viewModel.setHoldToDefineMs((it / 100f).roundToInt() * 100) },
                                valueRange = ReaderSettings.MIN_HOLD_MS.toFloat()..ReaderSettings.MAX_HOLD_MS.toFloat(),
                                modifier = Modifier.testTag("hold_duration_slider")
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(500 to "0.5s", 1000 to "1.0s", 1500 to "1.5s").forEach { (ms, label) ->
                                    FilterChip(
                                        selected = reader.holdToDefineMs == ms,
                                        onClick = { viewModel.setHoldToDefineMs(ms) },
                                        label = { Text(label) }
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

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
                                        text = "Automatically mark words from your Vault inside books",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = reader.highlightSavedWords,
                                    onCheckedChange = viewModel::setHighlightSavedWords,
                                    modifier = Modifier.testTag("settings_highlight_saved_words_switch")
                                )
                            }
                        }
                    }
                }

                // 4. Dictionary Model Selector Card (preserved!)
                item(key = "groq_model_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Dictionary Model",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Active: ${groq.activeModelId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )

                            ExposedDropdownMenuBox(
                                expanded = modelDropdownExpanded,
                                onExpandedChange = { modelDropdownExpanded = !modelDropdownExpanded }
                            ) {
                                OutlinedTextField(
                                    value = groq.selectedModelId,
                                    onValueChange = {},
                                    readOnly = true,
                                    enabled = !groq.useCustomModel,
                                    label = { Text("Select Groq Model") },
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelDropdownExpanded)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .testTag("model_dropdown_field")
                                )
                                ExposedDropdownMenu(
                                    expanded = modelDropdownExpanded,
                                    onDismissRequest = { modelDropdownExpanded = false }
                                ) {
                                    modelOptions.forEach { id ->
                                        val label = if (id == GroqSettings.DEFAULT_GROQ_MODEL) {
                                            "$id (Default — fastest)"
                                        } else id
                                        DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = {
                                                viewModel.selectModel(id)
                                                modelDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = viewModel::refreshAvailableModels,
                                enabled = !state.isRefreshingModels,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("refresh_models_button")
                            ) {
                                if (state.isRefreshingModels) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (state.isRefreshingModels) "Refreshing models…" else "Refresh Available Models")
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Use Custom Model ID",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Type any Groq model identifier manually",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = groq.useCustomModel,
                                    onCheckedChange = viewModel::setUseCustomModel,
                                    modifier = Modifier.testTag("custom_model_switch")
                                )
                            }

                            if (groq.useCustomModel) {
                                OutlinedTextField(
                                    value = customModelDraft,
                                    onValueChange = {
                                        customModelDraft = it
                                        viewModel.setCustomModelId(it)
                                    },
                                    label = { Text("Custom Model ID") },
                                    placeholder = { Text("e.g. llama-3.3-70b-versatile") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("custom_model_id_input")
                                )
                            }
                        }
                    }
                }

                // 5. Custom Internal Prompt Card
                item(key = "custom_prompt_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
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
                                        Icons.Outlined.Psychology,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "AI Dictionary Prompt",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        promptDraft = ""
                                        viewModel.resetSystemPrompt()
                                    }
                                ) {
                                    Text("Reset Default")
                                }
                            }

                            Text(
                                text = "Customize how Groq explains words. Leave blank to use the default dual-meaning prompt. Expected JSON keys: word, part_of_speech, general_meaning, context_meaning, simple_hindi_meaning, context_note.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedTextField(
                                value = promptDraft,
                                onValueChange = {
                                    promptDraft = it
                                    viewModel.setCustomSystemPrompt(it)
                                },
                                placeholder = {
                                    Text(
                                        GroqSettings.DEFAULT_SYSTEM_PROMPT,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                minLines = 3,
                                maxLines = 7,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("custom_system_prompt_input")
                            )
                        }
                    }
                }

                // 6. Hindi Meaning Toggle Card (preserved!)
                item(key = "hindi_toggle_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Translate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Include simple Hindi meaning alongside English",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Adds an everyday Hindi explanation when defining words via Groq",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = groq.includeHindiMeaning,
                                onCheckedChange = viewModel::setIncludeHindiMeaning,
                                modifier = Modifier.testTag("hindi_meaning_switch")
                            )
                        }
                    }
                }

                // 7. Local-first Privacy Note
                item(key = "privacy_note") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "100% local & ad-free. No accounts, analytics, or telemetry. Your books, notes, API keys, and vocabulary vault stay on this device (and inside your chosen backup folder). Internet is used only for Groq lookups and AI practice.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedbackBanner(message: String, ok: Boolean) {
    Surface(
        color = if (ok) SageSavedContainer else MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = if (ok) SageSaved else MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) SageSaved else MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

private fun maskKey(key: String): String {
    if (key.length <= 10) return "••••••••"
    return "${key.take(6)}••••${key.takeLast(4)}"
}
