package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.BookDao
import com.example.data.local.BookEntity
import com.example.data.local.LineNoteDao
import com.example.data.local.PreferencesManager
import com.example.reader.BookCacheStore
import com.example.reader.EpubParser
import com.example.reader.MarkdownParser
import com.example.reader.ParsedBook
import com.example.reader.PdfParser
import com.example.reader.SampleGuideContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class BookRepository(
    private val context: Context,
    private val bookDao: BookDao,
    private val preferences: PreferencesManager,
    private val lineNoteDao: LineNoteDao? = null
) {
    val allBooks: Flow<List<BookEntity>> = bookDao.observeAllBooks()

    private val cacheStore = BookCacheStore(context)
    private val bookMetaCache = java.util.concurrent.ConcurrentHashMap<Long, BookEntity>()

    private val booksDir: File
        get() = File(context.filesDir, "books").apply { if (!exists()) mkdirs() }

    /**
     * Synchronous check of the RAM LRU cache so ReaderScreen can render frame 0
     * with zero loading spinner when reopening a book.
     */
    fun getCachedBookSync(bookId: Long): ParsedBook? = cacheStore.getFromMemory(bookId)

    fun getCachedMetaSync(bookId: Long): BookEntity? = bookMetaCache[bookId]

    suspend fun ensureSampleBookSeeded() = withContext(Dispatchers.IO) {
        if (preferences.getSampleSeeded()) return@withContext
        val count = bookDao.getBookCount()
        if (count == 0) {
            val sampleFile = File(booksDir, SampleGuideContent.FILE_NAME)
            sampleFile.writeText(SampleGuideContent.MARKDOWN, Charsets.UTF_8)
            val parsed = MarkdownParser.parseFile(sampleFile, SampleGuideContent.TITLE)
            val id = bookDao.insertBook(
                BookEntity(
                    title = SampleGuideContent.TITLE,
                    author = SampleGuideContent.AUTHOR,
                    format = "MD",
                    filePath = sampleFile.absolutePath,
                    sourceUri = "",
                    fileSizeBytes = sampleFile.length(),
                    chapterCount = parsed.chapters.size.coerceAtLeast(1),
                    lastChapterIndex = 0,
                    lastPageIndex = 0,
                    lastScrollOffset = 0,
                    progressPercent = 0,
                    lastOpenedAt = System.currentTimeMillis()
                )
            )
            cacheStore.writeToDisk(id, sampleFile, parsed)
        }
        preferences.setSampleSeeded(true)
    }

    suspend fun importDocument(uri: Uri): Result<BookEntity> = withContext(Dispatchers.IO) {
        runCatching {
            // Attempt to persist URI read permission when supported by provider
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            val displayName = queryDisplayName(uri) ?: "imported_book"
            val format = detectFormat(uri, displayName)
                ?: error("Unsupported format. Choose an .epub, .md, or .pdf file.")

            val safeSlug = displayName.substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9 _-]"), "")
                .trim()
                .ifBlank { "book" }
                .replace(Regex("\\s+"), "_")
                .take(40)
            val ext = format.lowercase()
            val destFile = File(booksDir, "${safeSlug}_${System.currentTimeMillis()}.$ext")

            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Could not read the selected file.")

            val fallbackTitle = displayName.substringBeforeLast('.').ifBlank { "Untitled Book" }
            val parsed = runCatching {
                parseSourceFile(destFile, format, fallbackTitle)
            }.getOrElse { error ->
                destFile.delete()
                throw IllegalStateException("Could not parse $format file: ${error.localizedMessage ?: "invalid file"}")
            }

            val entity = BookEntity(
                title = parsed.title.ifBlank { fallbackTitle },
                author = parsed.author,
                format = format,
                filePath = destFile.absolutePath,
                sourceUri = uri.toString(),
                fileSizeBytes = destFile.length(),
                chapterCount = parsed.chapters.size.coerceAtLeast(1),
                lastOpenedAt = System.currentTimeMillis()
            )
            val insertedId = bookDao.insertBook(entity)
            val saved = entity.copy(id = insertedId)
            bookMetaCache[insertedId] = saved
            // Pre-warm RAM + disk cache immediately so even the first open is instant!
            cacheStore.writeToDisk(insertedId, destFile, parsed)
            saved
        }
    }

    suspend fun loadParsedBook(book: BookEntity): Result<ParsedBook> = withContext(Dispatchers.IO) {
        runCatching {
            // 1. RAM cache (0ms instant)
            cacheStore.getFromMemory(book.id)?.let { return@runCatching it }

            val file = File(book.filePath)
            require(file.exists()) { "Book file is missing from local storage." }

            // 2. Persistent disk cache (skips PDFBox / Zip / Jsoup re-parsing across app restarts!)
            cacheStore.readFromDisk(book.id, file)?.let { return@runCatching it }

            // 3. Parse once and save to cache forever (until source file changes or book is deleted)
            val parsed = parseSourceFile(file, book.format, book.title)
            cacheStore.writeToDisk(book.id, file, parsed)
            parsed
        }
    }

    private fun parseSourceFile(file: File, format: String, fallbackTitle: String): ParsedBook {
        return when (format.uppercase()) {
            "EPUB" -> EpubParser.parseFile(file, fallbackTitle)
            "PDF" -> PdfParser.parseFile(file, fallbackTitle)
            else -> MarkdownParser.parseFile(file, fallbackTitle)
        }
    }

    suspend fun getBookById(bookId: Long): BookEntity? = withContext(Dispatchers.IO) {
        bookDao.getBookById(bookId)?.also { bookMetaCache[bookId] = it }
    }

    suspend fun getAllBooksOnce(): List<BookEntity> = withContext(Dispatchers.IO) {
        bookDao.getAllBooksOnce()
    }

    suspend fun restoreBookFromBackup(
        title: String,
        author: String,
        format: String,
        fileName: String,
        chapterCount: Int,
        lastChapterIndex: Int,
        lastPageIndex: Int,
        lastScrollOffset: Int,
        progressPercent: Int,
        lastOpenedAt: Long,
        addedAt: Long,
        copyContent: (File) -> Unit
    ): BookEntity = withContext(Dispatchers.IO) {
        val existingBooks = bookDao.getAllBooksOnce()
        val existing = existingBooks.firstOrNull {
            it.title.equals(title, ignoreCase = true) && it.format.equals(format, ignoreCase = true)
        }
        if (existing != null) {
            val file = File(existing.filePath)
            if (!file.exists()) {
                copyContent(file)
            }
            if (lastOpenedAt > existing.lastOpenedAt || progressPercent > existing.progressPercent) {
                bookDao.updateReadingPosition(
                    bookId = existing.id,
                    chapterIndex = lastChapterIndex,
                    pageIndex = lastPageIndex,
                    scrollOffset = lastScrollOffset,
                    progressPercent = progressPercent.coerceIn(0, 100),
                    chapterCount = chapterCount.coerceAtLeast(1),
                    lastOpenedAt = lastOpenedAt
                )
            }
            val updated = bookDao.getBookById(existing.id) ?: existing
            bookMetaCache[updated.id] = updated
            return@withContext updated
        }

        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank {
            "restored_${System.currentTimeMillis()}.${format.lowercase()}"
        }
        val destFile = File(booksDir, safeName)
        copyContent(destFile)

        val entity = BookEntity(
            title = title.ifBlank { safeName.substringBeforeLast('.') },
            author = author,
            format = format.uppercase(),
            filePath = destFile.absolutePath,
            sourceUri = "",
            fileSizeBytes = destFile.length(),
            chapterCount = chapterCount.coerceAtLeast(1),
            lastChapterIndex = lastChapterIndex,
            lastPageIndex = lastPageIndex,
            lastScrollOffset = lastScrollOffset,
            progressPercent = progressPercent.coerceIn(0, 100),
            lastOpenedAt = lastOpenedAt,
            addedAt = addedAt
        )
        val newId = bookDao.insertBook(entity)
        val saved = entity.copy(id = newId)
        bookMetaCache[newId] = saved
        saved
    }

    suspend fun saveReadingPosition(
        bookId: Long,
        chapterIndex: Int,
        pageIndex: Int,
        scrollOffset: Int,
        progressPercent: Int,
        chapterCount: Int
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val safeProgress = progressPercent.coerceIn(0, 100)
        val safeCount = chapterCount.coerceAtLeast(1)
        bookMetaCache[bookId]?.let { existing ->
            bookMetaCache[bookId] = existing.copy(
                lastChapterIndex = chapterIndex,
                lastPageIndex = pageIndex,
                lastScrollOffset = scrollOffset,
                progressPercent = safeProgress,
                chapterCount = safeCount,
                lastOpenedAt = now
            )
        }
        bookDao.updateReadingPosition(
            bookId = bookId,
            chapterIndex = chapterIndex,
            pageIndex = pageIndex,
            scrollOffset = scrollOffset,
            progressPercent = safeProgress,
            chapterCount = safeCount,
            lastOpenedAt = now
        )
    }

    suspend fun touchLastOpened(bookId: Long) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        bookMetaCache[bookId]?.let { bookMetaCache[bookId] = it.copy(lastOpenedAt = now) }
        bookDao.touchLastOpened(bookId, now)
    }

    suspend fun deleteBook(book: BookEntity) = withContext(Dispatchers.IO) {
        // Intentionally keeps all saved vocabulary words from this book!
        bookDao.deleteBookById(book.id)
        lineNoteDao?.deleteNotesForBook(book.id)
        bookMetaCache.remove(book.id)
        cacheStore.remove(book.id)
        preferences.removeBookState(book.id)
        runCatching {
            val file = File(book.filePath)
            if (file.exists() && file.parentFile?.absolutePath == booksDir.absolutePath) {
                file.delete()
            }
        }
    }

    private fun detectFormat(uri: Uri, displayName: String): String? {
        val ext = displayName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "epub" -> "EPUB"
            "md", "markdown", "txt" -> "MD"
            "pdf" -> "PDF"
            else -> {
                val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
                when {
                    mime.contains("epub") -> "EPUB"
                    mime.contains("pdf") -> "PDF"
                    mime.contains("markdown") || mime.startsWith("text/") -> "MD"
                    else -> null
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
