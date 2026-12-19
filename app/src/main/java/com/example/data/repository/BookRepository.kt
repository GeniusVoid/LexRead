package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.BookDao
import com.example.data.local.BookEntity
import com.example.data.local.PreferencesManager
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
    private val preferences: PreferencesManager
) {
    val allBooks: Flow<List<BookEntity>> = bookDao.observeAllBooks()

    private val booksDir: File
        get() = File(context.filesDir, "books").apply { if (!exists()) mkdirs() }

    suspend fun ensureSampleBookSeeded() = withContext(Dispatchers.IO) {
        if (preferences.getSampleSeeded()) return@withContext
        val count = bookDao.getBookCount()
        if (count == 0) {
            val sampleFile = File(booksDir, SampleGuideContent.FILE_NAME)
            sampleFile.writeText(SampleGuideContent.MARKDOWN, Charsets.UTF_8)
            val parsed = MarkdownParser.parseFile(sampleFile, SampleGuideContent.TITLE)
            bookDao.insertBook(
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
                when (format) {
                    "EPUB" -> EpubParser.parseFile(destFile, fallbackTitle)
                    "PDF" -> PdfParser.parseFile(destFile, fallbackTitle)
                    else -> MarkdownParser.parseFile(destFile, fallbackTitle)
                }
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
            entity.copy(id = insertedId)
        }
    }

    suspend fun loadParsedBook(book: BookEntity): Result<ParsedBook> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(book.filePath)
            require(file.exists()) { "Book file is missing from local storage." }
            when (book.format.uppercase()) {
                "EPUB" -> EpubParser.parseFile(file, book.title)
                "PDF" -> PdfParser.parseFile(file, book.title)
                else -> MarkdownParser.parseFile(file, book.title)
            }
        }
    }

    suspend fun getBookById(bookId: Long): BookEntity? = withContext(Dispatchers.IO) {
        bookDao.getBookById(bookId)
    }

    suspend fun saveReadingPosition(
        bookId: Long,
        chapterIndex: Int,
        pageIndex: Int,
        scrollOffset: Int,
        progressPercent: Int,
        chapterCount: Int
    ) = withContext(Dispatchers.IO) {
        bookDao.updateReadingPosition(
            bookId = bookId,
            chapterIndex = chapterIndex,
            pageIndex = pageIndex,
            scrollOffset = scrollOffset,
            progressPercent = progressPercent.coerceIn(0, 100),
            chapterCount = chapterCount.coerceAtLeast(1),
            lastOpenedAt = System.currentTimeMillis()
        )
    }

    suspend fun touchLastOpened(bookId: Long) = withContext(Dispatchers.IO) {
        bookDao.touchLastOpened(bookId, System.currentTimeMillis())
    }

    suspend fun deleteBook(book: BookEntity) = withContext(Dispatchers.IO) {
        // Intentionally keeps all saved vocabulary words from this book!
        bookDao.deleteBookById(book.id)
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
