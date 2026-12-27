package com.example.data.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.data.local.BookEntity
import com.example.data.local.LineNoteEntity
import com.example.data.local.PreferencesManager
import com.example.data.local.VocabEntity
import com.example.data.repository.BookRepository
import com.example.data.repository.NoteRepository
import com.example.data.repository.VocabRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class BackupSummary(
    val booksCount: Int,
    val vocabCount: Int,
    val notesCount: Int,
    val timestamp: Long
)

data class RestoreSummary(
    val booksRestored: Int,
    val vocabRestored: Int,
    val notesRestored: Int,
    val settingsRestored: Boolean
)

class BackupFolderManager(
    private val context: Context,
    private val preferences: PreferencesManager,
    private val bookRepository: BookRepository,
    private val vocabRepository: VocabRepository,
    private val noteRepository: NoteRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var autoBackupJob: Job? = null

    fun scheduleAutoBackup(debounceMs: Long = 1500L) {
        autoBackupJob?.cancel()
        autoBackupJob = scope.launch {
            delay(debounceMs)
            val uriStr = preferences.backupSettings.first().folderUri
            if (uriStr.isNotBlank()) {
                backupAll(Uri.parse(uriStr))
            }
        }
    }

    suspend fun hasExistingBackup(treeUri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext false
            if (!root.canRead()) return@withContext false
            root.findFile(MANIFEST_FILE)?.exists() == true ||
                root.findFile(BOOKS_JSON)?.exists() == true ||
                root.findFile(VOCAB_JSON)?.exists() == true
        }.getOrDefault(false)
    }

    suspend fun backupAll(treeUri: Uri? = null): Result<BackupSummary> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val backupPrefs = preferences.backupSettings.first()
                val targetUri = treeUri ?: run {
                    require(backupPrefs.folderUri.isNotBlank()) { "No backup folder selected yet." }
                    Uri.parse(backupPrefs.folderUri)
                }

                val root = DocumentFile.fromTreeUri(context, targetUri)
                    ?: error("Could not access the selected folder. Please pick it again.")
                require(root.canWrite()) { "Write permission lost for backup folder. Please re-select it." }

                val books = bookRepository.getAllBooksOnce()
                val vocab = vocabRepository.getAllOnce()
                val notes = noteRepository.getAllOnce()
                val now = System.currentTimeMillis()

                // 1. Copy book files into books/ subdirectory (only missing or changed sizes)
                val booksDirDoc = ensureSubdir(root, BOOKS_DIR)
                val booksArr = JSONArray()
                books.forEach { book ->
                    val localFile = File(book.filePath)
                    val backupFileName = buildBackupFileName(book, localFile)
                    if (localFile.exists() && localFile.isFile) {
                        val existingDoc = booksDirDoc.findFile(backupFileName)
                        if (existingDoc == null || existingDoc.length() != localFile.length()) {
                            existingDoc?.delete()
                            val mime = mimeForFormat(book.format)
                            val created = booksDirDoc.createFile(mime, backupFileName)
                            if (created != null) {
                                context.contentResolver.openOutputStream(created.uri)?.use { out ->
                                    localFile.inputStream().use { inp -> inp.copyTo(out) }
                                }
                            }
                        }
                    }
                    booksArr.put(JSONObject().apply {
                        put("id", book.id)
                        put("title", book.title)
                        put("author", book.author)
                        put("format", book.format)
                        put("fileName", backupFileName)
                        put("fileSizeBytes", book.fileSizeBytes)
                        put("chapterCount", book.chapterCount)
                        put("lastChapterIndex", book.lastChapterIndex)
                        put("lastPageIndex", book.lastPageIndex)
                        put("lastScrollOffset", book.lastScrollOffset)
                        put("progressPercent", book.progressPercent)
                        put("lastOpenedAt", book.lastOpenedAt)
                        put("addedAt", book.addedAt)
                    })
                }

                // 2. Write backup_books.json
                writeTextFile(root, BOOKS_JSON, booksArr.toString(2))

                // 3. Write backup_vocab.json
                val vocabArr = JSONArray()
                vocab.forEach { v ->
                    vocabArr.put(JSONObject().apply {
                        put("word", v.word)
                        put("normalizedWord", v.normalizedWord)
                        put("partOfSpeech", v.partOfSpeech)
                        put("englishMeaning", v.englishMeaning)
                        put("generalMeaning", v.generalMeaning)
                        put("hindiMeaning", v.hindiMeaning)
                        put("contextNote", v.contextNote)
                        put("sourceSentence", v.sourceSentence)
                        put("bookTitle", v.bookTitle)
                        put("createdAt", v.createdAt)
                        put("masteryLevel", v.masteryLevel)
                        put("reviewCount", v.reviewCount)
                        put("lapsesCount", v.lapsesCount)
                        put("lastReviewedAt", v.lastReviewedAt)
                        put("nextReviewAt", v.nextReviewAt)
                        put("isPinned", v.isPinned)
                        put("customTag", v.customTag)
                    })
                }
                writeTextFile(root, VOCAB_JSON, vocabArr.toString(2))

                // 4. Write backup_notes.json
                val notesArr = JSONArray()
                notes.forEach { n ->
                    notesArr.put(JSONObject().apply {
                        put("bookId", n.bookId)
                        put("bookTitle", n.bookTitle)
                        put("chapterIndex", n.chapterIndex)
                        put("blockIndex", n.blockIndex)
                        put("lineSnippet", n.lineSnippet)
                        put("noteText", n.noteText)
                        put("createdAt", n.createdAt)
                        put("updatedAt", n.updatedAt)
                        put("startOffset", n.startOffset)
                        put("endOffset", n.endOffset)
                        put("highlightColor", n.highlightColor)
                        put("entryType", n.entryType)
                        put("customTag", n.customTag)
                        put("anchorPrefix", n.anchorPrefix)
                        put("anchorSuffix", n.anchorSuffix)
                    })
                }
                writeTextFile(root, NOTES_JSON, notesArr.toString(2))

                // 5. Write backup_settings.json
                val settingsObj = preferences.exportSettingsJson(backupPrefs.includeApiKeysInBackup)
                writeTextFile(root, SETTINGS_JSON, settingsObj.toString(2))

                // 6. Write backup_manifest.json last as commit marker
                val manifest = JSONObject().apply {
                    put("app", "LexRead")
                    put("version", 2)
                    put("updatedAt", now)
                    put("booksCount", books.size)
                    put("vocabCount", vocab.size)
                    put("notesCount", notes.size)
                    put("includesApiKeys", backupPrefs.includeApiKeysInBackup)
                }
                writeTextFile(root, MANIFEST_FILE, manifest.toString(2))

                preferences.setLastBackupAt(now)
                BackupSummary(
                    booksCount = books.size,
                    vocabCount = vocab.size,
                    notesCount = notes.size,
                    timestamp = now
                )
            }
        }
    }

    suspend fun restoreAll(treeUri: Uri? = null): Result<RestoreSummary> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val backupPrefs = preferences.backupSettings.first()
                val targetUri = treeUri ?: run {
                    require(backupPrefs.folderUri.isNotBlank()) { "No backup folder selected yet." }
                    Uri.parse(backupPrefs.folderUri)
                }

                val root = DocumentFile.fromTreeUri(context, targetUri)
                    ?: error("Could not access the selected folder.")
                require(root.canRead()) { "Read permission lost for backup folder. Please re-select it." }

                var booksRestored = 0
                var vocabRestored = 0
                var notesRestored = 0
                var settingsRestored = false

                // Map old bookId/title -> restored local BookEntity id
                val bookIdMapByOldId = mutableMapOf<Long, Long>()
                val bookIdMapByTitle = mutableMapOf<String, Long>()
                bookRepository.getAllBooksOnce().forEach {
                    bookIdMapByTitle[it.title.lowercase().trim()] = it.id
                }

                // 1. Restore books + files
                val booksDirDoc = root.findFile(BOOKS_DIR)
                readTextFile(root, BOOKS_JSON)?.let { raw ->
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val oldId = obj.optLong("id", -1L)
                        val title = obj.optString("title").trim()
                        val author = obj.optString("author").trim()
                        val format = obj.optString("format", "MD").uppercase()
                        val fileName = obj.optString("fileName").trim()
                        if (title.isBlank() || fileName.isBlank()) continue

                        val sourceDoc = booksDirDoc?.findFile(fileName)
                        if (sourceDoc == null || !sourceDoc.exists()) continue

                        val savedBook = bookRepository.restoreBookFromBackup(
                            title = title,
                            author = author,
                            format = format,
                            fileName = fileName,
                            chapterCount = obj.optInt("chapterCount", 1),
                            lastChapterIndex = obj.optInt("lastChapterIndex", 0),
                            lastPageIndex = obj.optInt("lastPageIndex", 0),
                            lastScrollOffset = obj.optInt("lastScrollOffset", 0),
                            progressPercent = obj.optInt("progressPercent", 0),
                            lastOpenedAt = obj.optLong("lastOpenedAt", System.currentTimeMillis()),
                            addedAt = obj.optLong("addedAt", System.currentTimeMillis()),
                            copyContent = { destFile ->
                                context.contentResolver.openInputStream(sourceDoc.uri)?.use { inp ->
                                    destFile.outputStream().use { out -> inp.copyTo(out) }
                                } ?: error("Could not read backed-up book: $fileName")
                            }
                        )
                        if (oldId > 0) bookIdMapByOldId[oldId] = savedBook.id
                        bookIdMapByTitle[savedBook.title.lowercase().trim()] = savedBook.id
                        booksRestored++
                    }
                }

                // 2. Restore vocabulary (deduplicate by normalizedWord + sourceSentence)
                readTextFile(root, VOCAB_JSON)?.let { raw ->
                    val existingKeys = vocabRepository.getAllOnce().map {
                        "${it.normalizedWord.lowercase().trim()}|${it.sourceSentence.trim()}"
                    }.toMutableSet()

                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val word = obj.optString("word").trim()
                        if (word.isBlank()) continue
                        val normalized = obj.optString("normalizedWord").ifBlank { word }.lowercase().trim()
                        val sentence = obj.optString("sourceSentence").trim()
                        val dedupeKey = "$normalized|$sentence"
                        if (!existingKeys.add(dedupeKey)) continue

                        vocabRepository.saveVocab(
                            VocabEntity(
                                word = word,
                                normalizedWord = normalized,
                                partOfSpeech = obj.optString("partOfSpeech", "term"),
                                englishMeaning = obj.optString("englishMeaning"),
                                generalMeaning = obj.optString("generalMeaning"),
                                hindiMeaning = obj.optString("hindiMeaning"),
                                contextNote = obj.optString("contextNote"),
                                sourceSentence = sentence,
                                bookTitle = obj.optString("bookTitle"),
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                                masteryLevel = obj.optInt("masteryLevel", 0),
                                reviewCount = obj.optInt("reviewCount", 0),
                                lapsesCount = obj.optInt("lapsesCount", 0),
                                lastReviewedAt = obj.optLong("lastReviewedAt", 0L),
                                nextReviewAt = obj.optLong("nextReviewAt", 0L),
                                isPinned = obj.optBoolean("isPinned", false),
                                customTag = obj.optString("customTag", "")
                            )
                        )
                        vocabRestored++
                    }
                }

                // 3. Restore line notes & highlights (remapping bookId by old id or title)
                readTextFile(root, NOTES_JSON)?.let { raw ->
                    val existingNotes = noteRepository.getAllOnce().map {
                        "${it.bookTitle.lowercase().trim()}|${it.chapterIndex}|${it.blockIndex}|${it.startOffset}|${it.endOffset}|${it.createdAt}"
                    }.toMutableSet()

                    val toSave = mutableListOf<LineNoteEntity>()
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val oldBookId = obj.optLong("bookId", -1L)
                        val bookTitle = obj.optString("bookTitle").trim()
                        val chapterIndex = obj.optInt("chapterIndex", 0)
                        val blockIndex = obj.optInt("blockIndex", 0)
                        val startOffset = obj.optInt("startOffset", -1)
                        val endOffset = obj.optInt("endOffset", -1)
                        val highlightColor = obj.optString("highlightColor", "")
                        val noteText = obj.optString("noteText").trim()
                        val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        if (noteText.isBlank() && highlightColor.isBlank() && startOffset < 0) continue

                        val dedupeKey = "${bookTitle.lowercase()}|$chapterIndex|$blockIndex|$startOffset|$endOffset|$createdAt"
                        if (!existingNotes.add(dedupeKey)) continue

                        val mappedBookId = bookIdMapByOldId[oldBookId]
                            ?: bookIdMapByTitle[bookTitle.lowercase()]
                            ?: continue

                        val entryType = obj.optString("entryType").ifBlank {
                            LineNoteEntity.resolveEntryType(noteText, highlightColor, startOffset)
                        }
                        toSave.add(
                            LineNoteEntity(
                                bookId = mappedBookId,
                                bookTitle = bookTitle,
                                chapterIndex = chapterIndex,
                                blockIndex = blockIndex,
                                lineSnippet = obj.optString("lineSnippet"),
                                noteText = noteText,
                                createdAt = createdAt,
                                updatedAt = obj.optLong("updatedAt", createdAt),
                                startOffset = startOffset,
                                endOffset = endOffset,
                                highlightColor = highlightColor,
                                entryType = entryType,
                                customTag = obj.optString("customTag", ""),
                                anchorPrefix = obj.optString("anchorPrefix", ""),
                                anchorSuffix = obj.optString("anchorSuffix", "")
                            )
                        )
                    }
                    if (toSave.isNotEmpty()) {
                        noteRepository.saveAll(toSave)
                        notesRestored = toSave.size
                    }
                }

                // 4. Restore settings
                readTextFile(root, SETTINGS_JSON)?.let { raw ->
                    preferences.importSettingsJson(JSONObject(raw))
                    settingsRestored = true
                }

                RestoreSummary(
                    booksRestored = booksRestored,
                    vocabRestored = vocabRestored,
                    notesRestored = notesRestored,
                    settingsRestored = settingsRestored
                )
            }
        }
    }

    private fun ensureSubdir(parent: DocumentFile, name: String): DocumentFile {
        parent.findFile(name)?.let { existing ->
            if (existing.isDirectory) return existing
        }
        return parent.createDirectory(name) ?: error("Could not create '$name' folder in backup directory.")
    }

    private fun writeTextFile(parent: DocumentFile, name: String, content: String) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        val existing = parent.findFile(name)
        if (existing != null && existing.isFile) {
            val wroteInPlace = runCatching {
                context.contentResolver.openOutputStream(existing.uri, "rwt")?.use { out ->
                    out.write(bytes)
                } != null
            }.getOrDefault(false)
            if (wroteInPlace) return
        }
        val file = parent.createFile("application/json", name)
            ?: error("Could not create '$name' in backup directory.")
        try {
            context.contentResolver.openOutputStream(file.uri, "wt")?.use { out ->
                out.write(bytes)
            } ?: error("Could not write '$name'.")
            existing?.takeIf { it.uri != file.uri }?.delete()
        } catch (t: Throwable) {
            file.delete()
            throw t
        }
    }

    private fun readTextFile(parent: DocumentFile, name: String): String? {
        val doc = parent.findFile(name) ?: return null
        if (!doc.exists() || !doc.isFile) return null
        return context.contentResolver.openInputStream(doc.uri)?.use { inp ->
            inp.bufferedReader(Charsets.UTF_8).readText()
        }
    }

    private fun buildBackupFileName(book: BookEntity, localFile: File): String {
        val rawName = localFile.name.takeIf { it.isNotBlank() }
        if (rawName != null) return rawName
        val slug = book.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40).ifBlank { "book" }
        return "${slug}_${book.id}.${book.format.lowercase()}"
    }

    private fun mimeForFormat(format: String): String = when (format.uppercase()) {
        "EPUB" -> "application/epub+zip"
        "PDF" -> "application/pdf"
        else -> "text/markdown"
    }

    companion object {
        const val MANIFEST_FILE = "backup_manifest.json"
        const val BOOKS_JSON = "backup_books.json"
        const val VOCAB_JSON = "backup_vocab.json"
        const val NOTES_JSON = "backup_notes.json"
        const val SETTINGS_JSON = "backup_settings.json"
        const val BOOKS_DIR = "books"
    }
}
