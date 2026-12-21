package com.example.reader

import android.content.Context
import android.util.LruCache
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Two-tier cache for parsed books (EPUB, Markdown, PDF):
 * 1. In-memory LRU cache for 0ms instant reopening while the app is running.
 * 2. Compact JSON disk cache inside filesDir/cache_parsed/ so even after full app restart,
 *    books open straight to the saved chapter/page/scroll state without re-running PDFBox,
 *    ZipInputStream, or Jsoup parsers.
 */
class BookCacheStore(private val context: Context) {

    private val cacheDir: File
        get() = File(context.filesDir, "cache_parsed").apply { if (!exists()) mkdirs() }

    private val memoryCache = LruCache<Long, ParsedBook>(6)

    fun getFromMemory(bookId: Long): ParsedBook? = memoryCache.get(bookId)

    fun putInMemory(bookId: Long, parsed: ParsedBook) {
        memoryCache.put(bookId, parsed)
    }

    fun readFromDisk(bookId: Long, sourceFile: File): ParsedBook? {
        val cacheFile = fileFor(bookId)
        if (!cacheFile.exists() || !sourceFile.exists()) return null

        return runCatching {
            val raw = cacheFile.readText(Charsets.UTF_8)
            val root = JSONObject(raw)
            val version = root.optInt("v", 0)
            val cachedSize = root.optLong("sz", -1L)
            val cachedMod = root.optLong("lm", -1L)

            if (version != CACHE_VERSION ||
                cachedSize != sourceFile.length() ||
                cachedMod != sourceFile.lastModified()
            ) {
                return null
            }

            val title = root.optString("t")
            val author = root.optString("a")

            val chaptersArr = root.optJSONArray("ch") ?: return null
            val chapters = buildList(chaptersArr.length()) {
                for (i in 0 until chaptersArr.length()) {
                    val chObj = chaptersArr.getJSONObject(i)
                    val idx = chObj.optInt("i", i)
                    val chTitle = chObj.optString("t")

                    val anchorObj = chObj.optJSONObject("am")
                    val anchorMap = if (anchorObj != null) {
                        buildMap {
                            val keys = anchorObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                put(k, anchorObj.optInt(k, 0))
                            }
                        }
                    } else emptyMap()

                    val blocksArr = chObj.optJSONArray("b") ?: JSONArray()
                    val blocks = buildList(blocksArr.length()) {
                        for (j in 0 until blocksArr.length()) {
                            val blkObj = blocksArr.getJSONObject(j)
                            decodeBlock(blkObj)?.let { add(it) }
                        }
                    }
                    add(ReaderChapter(index = idx, title = chTitle, blocks = blocks, anchorMap = anchorMap))
                }
            }

            val tocArr = root.optJSONArray("toc") ?: JSONArray()
            val toc = buildList(tocArr.length()) {
                for (i in 0 until tocArr.length()) {
                    val obj = tocArr.getJSONObject(i)
                    add(
                        ReaderTocItem(
                            title = obj.optString("t"),
                            chapterIndex = obj.optInt("c", 0),
                            blockIndex = obj.optInt("b", 0),
                            depth = obj.optInt("d", 0)
                        )
                    )
                }
            }

            val headingsArr = root.optJSONArray("h") ?: JSONArray()
            val headings = buildList(headingsArr.length()) {
                for (i in 0 until headingsArr.length()) {
                    val obj = headingsArr.getJSONObject(i)
                    add(
                        ReaderHeadingRef(
                            title = obj.optString("t"),
                            level = obj.optInt("l", 1),
                            chapterIndex = obj.optInt("c", 0),
                            blockIndex = obj.optInt("b", 0),
                            chapterTitle = obj.optString("ct")
                        )
                    )
                }
            }

            ParsedBook(
                title = title,
                author = author,
                chapters = chapters,
                toc = toc,
                headings = headings
            ).also { memoryCache.put(bookId, it) }
        }.getOrNull()
    }

    fun writeToDisk(bookId: Long, sourceFile: File, parsed: ParsedBook) {
        memoryCache.put(bookId, parsed)
        if (!sourceFile.exists()) return

        runCatching {
            val root = JSONObject().apply {
                put("v", CACHE_VERSION)
                put("sz", sourceFile.length())
                put("lm", sourceFile.lastModified())
                put("t", parsed.title)
                put("a", parsed.author)

                val chArr = JSONArray()
                parsed.chapters.forEach { ch ->
                    chArr.put(JSONObject().apply {
                        put("i", ch.index)
                        put("t", ch.title)
                        if (ch.anchorMap.isNotEmpty()) {
                            val am = JSONObject()
                            ch.anchorMap.forEach { (k, v) -> am.put(k, v) }
                            put("am", am)
                        }
                        val bArr = JSONArray()
                        ch.blocks.forEach { blk -> bArr.put(encodeBlock(blk)) }
                        put("b", bArr)
                    })
                }
                put("ch", chArr)

                val tocArr = JSONArray()
                parsed.toc.forEach { item ->
                    tocArr.put(JSONObject().apply {
                        put("t", item.title)
                        put("c", item.chapterIndex)
                        put("b", item.blockIndex)
                        put("d", item.depth)
                    })
                }
                put("toc", tocArr)

                val hArr = JSONArray()
                parsed.headings.forEach { h ->
                    hArr.put(JSONObject().apply {
                        put("t", h.title)
                        put("l", h.level)
                        put("c", h.chapterIndex)
                        put("b", h.blockIndex)
                        put("ct", h.chapterTitle)
                    })
                }
                put("h", hArr)
            }

            // Atomic write via temp file to prevent corrupt caches if app is killed mid-write
            val target = fileFor(bookId)
            val tmp = File(cacheDir, "book_${bookId}.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    fun remove(bookId: Long) {
        memoryCache.remove(bookId)
        runCatching {
            fileFor(bookId).delete()
            File(cacheDir, "book_${bookId}.tmp").delete()
        }
    }

    private fun fileFor(bookId: Long): File = File(cacheDir, "book_${bookId}.json")

    private fun encodeBlock(block: ReaderBlock): JSONObject {
        return JSONObject().apply {
            when (block) {
                is ReaderBlock.Heading -> {
                    put("k", "h")
                    put("l", block.level)
                    put("x", block.plainText)
                    encodeSpans(block.text)?.let { put("s", it) }
                }
                is ReaderBlock.Paragraph -> {
                    put("k", "p")
                    put("x", block.plainText)
                    encodeSpans(block.text)?.let { put("s", it) }
                }
                is ReaderBlock.Quote -> {
                    put("k", "q")
                    put("x", block.plainText)
                    encodeSpans(block.text)?.let { put("s", it) }
                }
                is ReaderBlock.ListItem -> {
                    put("k", "li")
                    put("m", block.marker)
                    put("x", block.plainText)
                    encodeSpans(block.text)?.let { put("s", it) }
                }
                is ReaderBlock.CodeBlock -> {
                    put("k", "c")
                    put("x", block.code)
                }
                ReaderBlock.Divider -> {
                    put("k", "d")
                }
            }
        }
    }

    private fun decodeBlock(obj: JSONObject): ReaderBlock? {
        val kind = obj.optString("k")
        return when (kind) {
            "h" -> {
                val plain = obj.optString("x")
                val annotated = decodeAnnotated(plain, obj.optJSONArray("s"))
                ReaderBlock.Heading(obj.optInt("l", 2), annotated, plain)
            }
            "p" -> {
                val plain = obj.optString("x")
                val annotated = decodeAnnotated(plain, obj.optJSONArray("s"))
                ReaderBlock.Paragraph(annotated, plain)
            }
            "q" -> {
                val plain = obj.optString("x")
                val annotated = decodeAnnotated(plain, obj.optJSONArray("s"))
                ReaderBlock.Quote(annotated, plain)
            }
            "li" -> {
                val plain = obj.optString("x")
                val annotated = decodeAnnotated(plain, obj.optJSONArray("s"))
                ReaderBlock.ListItem(obj.optString("m", "•"), annotated, plain)
            }
            "c" -> ReaderBlock.CodeBlock(obj.optString("x"))
            "d" -> ReaderBlock.Divider
            else -> null
        }
    }

    private fun encodeSpans(annotated: AnnotatedString): JSONArray? {
        if (annotated.spanStyles.isEmpty()) return null
        val arr = JSONArray()
        annotated.spanStyles.forEach { range ->
            val style = range.item
            var flags = 0
            if (style.fontWeight == FontWeight.Bold) flags = flags or FLAG_BOLD
            if (style.fontStyle == FontStyle.Italic) flags = flags or FLAG_ITALIC
            if (style.fontFamily == FontFamily.Monospace) flags = flags or FLAG_MONO
            if (style.textDecoration == TextDecoration.Underline) flags = flags or FLAG_UNDERLINE
            if (style.textDecoration == TextDecoration.LineThrough) flags = flags or FLAG_STRIKE
            if (flags != 0 && range.start < range.end) {
                arr.put(JSONArray().apply {
                    put(range.start)
                    put(range.end)
                    put(flags)
                })
            }
        }
        return if (arr.length() > 0) arr else null
    }

    private fun decodeAnnotated(plain: String, spansArr: JSONArray?): AnnotatedString {
        if (spansArr == null || spansArr.length() == 0) return AnnotatedString(plain)
        return buildAnnotatedString {
            append(plain)
            for (i in 0 until spansArr.length()) {
                val tuple = spansArr.optJSONArray(i) ?: continue
                val start = tuple.optInt(0, 0).coerceIn(0, plain.length)
                val end = tuple.optInt(1, start).coerceIn(start, plain.length)
                val flags = tuple.optInt(2, 0)
                if (start >= end || flags == 0) continue

                val isBold = (flags and FLAG_BOLD) != 0
                val isItalic = (flags and FLAG_ITALIC) != 0
                val isMono = (flags and FLAG_MONO) != 0
                val isUnderline = (flags and FLAG_UNDERLINE) != 0
                val isStrike = (flags and FLAG_STRIKE) != 0

                val decoration = when {
                    isUnderline -> TextDecoration.Underline
                    isStrike -> TextDecoration.LineThrough
                    else -> null
                }

                addStyle(
                    SpanStyle(
                        fontWeight = if (isBold) FontWeight.Bold else null,
                        fontStyle = if (isItalic) FontStyle.Italic else null,
                        fontFamily = if (isMono) FontFamily.Monospace else null,
                        fontSize = if (isMono) 0.88.em else androidx.compose.ui.unit.TextUnit.Unspecified,
                        textDecoration = decoration
                    ),
                    start,
                    end
                )
            }
        }
    }

    companion object {
        private const val CACHE_VERSION = 1
        private const val FLAG_BOLD = 1
        private const val FLAG_ITALIC = 2
        private const val FLAG_MONO = 4
        private const val FLAG_UNDERLINE = 8
        private const val FLAG_STRIKE = 16
    }
}
