package com.example.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.URLDecoder
import java.util.zip.ZipInputStream

object EpubParser {

    fun parseFile(file: File, fallbackTitle: String): ParsedBook {
        val entries = mutableMapOf<String, ByteArray>()
        val textExtensions = setOf("xml", "opf", "ncx", "xhtml", "html", "htm")

        ZipInputStream(FileInputStream(file).buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val normalizedName = normalizeZipPath(entry.name)
                    val ext = normalizedName.substringAfterLast('.', "").lowercase()
                    if (ext in textExtensions || normalizedName.endsWith("container.xml", ignoreCase = true)) {
                        val buffer = ByteArrayOutputStream()
                        val chunk = ByteArray(8192)
                        var total = 0
                        var read = zis.read(chunk)
                        // Guard against malformed huge entries
                        while (read != -1 && total < 6 * 1024 * 1024) {
                            buffer.write(chunk, 0, read)
                            total += read
                            read = zis.read(chunk)
                        }
                        entries[normalizedName] = buffer.toByteArray()
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val containerBytes = findEntry(entries, "META-INF/container.xml")
            ?: throw IllegalStateException("Invalid EPUB: missing META-INF/container.xml")

        val containerDoc = Jsoup.parse(String(containerBytes, Charsets.UTF_8), "", Parser.xmlParser())
        val opfPathRaw = containerDoc.selectFirst("rootfile")?.attr("full-path")
            ?: entries.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }
            ?: throw IllegalStateException("Invalid EPUB: missing OPF package file")

        val opfPath = normalizeZipPath(opfPathRaw)
        val opfDir = opfPath.substringBeforeLast('/', "")
        val opfBytes = findEntry(entries, opfPath)
            ?: throw IllegalStateException("Invalid EPUB: unable to read $opfPath")

        val opfDoc = Jsoup.parse(String(opfBytes, Charsets.UTF_8), "", Parser.xmlParser())
        val bookTitle = opfDoc.selectFirst("dc\\:title, title")?.text()?.trim().orEmpty()
            .ifBlank { fallbackTitle }
        val author = opfDoc.selectFirst("dc\\:creator, creator")?.text()?.trim().orEmpty()

        // Manifest map: id -> normalized zip path
        val manifest = mutableMapOf<String, String>()
        var ncxPath: String? = null
        opfDoc.select("manifest > item").forEach { item ->
            val id = item.attr("id")
            val href = decodePath(item.attr("href"))
            val mediaType = item.attr("media-type").lowercase()
            val resolved = resolveRelative(opfDir, href)
            if (id.isNotBlank() && href.isNotBlank()) {
                manifest[id] = resolved
            }
            if (mediaType.contains("dtbncx") || resolved.endsWith(".ncx", ignoreCase = true)) {
                ncxPath = resolved
            }
        }

        val tocTitles = parseNcxTitles(entries, ncxPath)

        // Spine order
        val spinePaths = opfDoc.select("spine > itemref").mapNotNull { ref ->
            val idref = ref.attr("idref")
            manifest[idref]
        }

        val fallbackPaths = if (spinePaths.isNotEmpty()) spinePaths else {
            entries.keys.filter {
                val lower = it.lowercase()
                lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")
            }.sorted()
        }

        val chapters = mutableListOf<ReaderChapter>()
        var chapterCounter = 0

        for (path in fallbackPaths) {
            val bytes = findEntry(entries, path) ?: continue
            val html = String(bytes, Charsets.UTF_8)
            val doc = Jsoup.parse(html)
            val body = doc.body() ?: continue
            val blocks = extractBlocks(body)
            if (blocks.isEmpty()) continue

            val fileName = path.substringAfterLast('/')
            val headingTitle = blocks.firstOrNull { it is ReaderBlock.Heading }
                ?.let { (it as ReaderBlock.Heading).plainText }
                ?.takeIf { it.isNotBlank() }
            val ncxTitle = tocTitles[path] ?: tocTitles[fileName]
            val docTitle = doc.title().takeIf { it.isNotBlank() && !it.equals("Document", true) }
            val title = ncxTitle ?: headingTitle ?: docTitle ?: "Chapter ${chapterCounter + 1}"

            chapters.add(
                ReaderChapter(
                    index = chapterCounter,
                    title = title,
                    blocks = blocks
                )
            )
            chapterCounter++
        }

        if (chapters.isEmpty()) {
            chapters.add(
                ReaderChapter(
                    index = 0,
                    title = bookTitle,
                    blocks = listOf(
                        ReaderBlock.Paragraph(
                            AnnotatedString("No readable text chapters were found in this EPUB file."),
                            "No readable text chapters were found in this EPUB file."
                        )
                    )
                )
            )
        }

        return ParsedBook(
            title = bookTitle,
            author = author,
            chapters = chapters
        )
    }

    private fun parseNcxTitles(entries: Map<String, ByteArray>, ncxPath: String?): Map<String, String> {
        if (ncxPath == null) return emptyMap()
        val bytes = findEntry(entries, ncxPath) ?: return emptyMap()
        val ncxDir = ncxPath.substringBeforeLast('/', "")
        val map = mutableMapOf<String, String>()
        runCatching {
            val doc = Jsoup.parse(String(bytes, Charsets.UTF_8), "", Parser.xmlParser())
            doc.select("navPoint").forEach { navPoint ->
                val label = navPoint.selectFirst("navLabel > text")?.text()?.trim().orEmpty()
                val srcRaw = navPoint.selectFirst("content")?.attr("src").orEmpty()
                    .substringBefore('#')
                val resolved = resolveRelative(ncxDir, decodePath(srcRaw))
                if (label.isNotBlank() && srcRaw.isNotBlank()) {
                    map.putIfAbsent(resolved, label)
                    map.putIfAbsent(resolved.substringAfterLast('/'), label)
                }
            }
        }
        return map
    }

    private fun extractBlocks(root: Element): List<ReaderBlock> {
        val blocks = mutableListOf<ReaderBlock>()

        fun visit(element: Element) {
            for (child in element.children()) {
                when (val tag = child.tagName().lowercase()) {
                    "script", "style", "svg", "head", "nav" -> continue
                    "h1", "h2", "h3", "h4", "h5", "h6" -> {
                        val annotated = buildStyledText(child)
                        if (annotated.text.isNotBlank()) {
                            val level = tag.drop(1).toIntOrNull()?.coerceIn(1, 6) ?: 2
                            blocks.add(ReaderBlock.Heading(level, annotated, annotated.text))
                        }
                    }
                    "p" -> {
                        val annotated = buildStyledText(child)
                        if (annotated.text.isNotBlank()) {
                            blocks.add(ReaderBlock.Paragraph(annotated, annotated.text))
                        }
                    }
                    "blockquote" -> {
                        val annotated = buildStyledText(child)
                        if (annotated.text.isNotBlank()) {
                            blocks.add(ReaderBlock.Quote(annotated, annotated.text))
                        }
                    }
                    "li" -> {
                        val annotated = buildStyledText(child)
                        if (annotated.text.isNotBlank()) {
                            blocks.add(ReaderBlock.ListItem("•", annotated, annotated.text))
                        }
                    }
                    "pre" -> {
                        val code = child.wholeText().trim()
                        if (code.isNotBlank()) {
                            blocks.add(ReaderBlock.CodeBlock(code))
                        }
                    }
                    "hr" -> blocks.add(ReaderBlock.Divider)
                    else -> {
                        val hasBlockChildren = child.children().any {
                            it.tagName().lowercase() in setOf(
                                "p", "div", "section", "article", "h1", "h2", "h3",
                                "h4", "h5", "h6", "blockquote", "ul", "ol", "li", "pre"
                            )
                        }
                        if (hasBlockChildren) {
                            visit(child)
                        } else {
                            val annotated = buildStyledText(child)
                            if (annotated.text.isNotBlank()) {
                                blocks.add(ReaderBlock.Paragraph(annotated, annotated.text))
                            }
                        }
                    }
                }
            }
        }

        visit(root)

        // Fallback for XHTML files with loose text directly in <body>
        if (blocks.isEmpty()) {
            val fallback = buildStyledText(root)
            if (fallback.text.isNotBlank()) {
                blocks.add(ReaderBlock.Paragraph(fallback, fallback.text))
            }
        }

        return blocks
    }

    private fun buildStyledText(element: Element): AnnotatedString {
        return buildAnnotatedString {
            fun walk(node: Node, bold: Boolean, italic: Boolean, mono: Boolean) {
                when (node) {
                    is TextNode -> {
                        val text = node.text()
                        if (text.isNotEmpty()) {
                            val collapsed = text.replace(Regex("\\s+"), " ")
                            val start = length
                            append(collapsed)
                            if (bold || italic || mono) {
                                addStyle(
                                    SpanStyle(
                                        fontWeight = if (bold) FontWeight.Bold else null,
                                        fontStyle = if (italic) FontStyle.Italic else null,
                                        fontFamily = if (mono) FontFamily.Monospace else null,
                                        fontSize = if (mono) 0.88.em else androidx.compose.ui.unit.TextUnit.Unspecified
                                    ),
                                    start,
                                    length
                                )
                            }
                        }
                    }
                    is Element -> {
                        val tag = node.tagName().lowercase()
                        if (tag == "br") {
                            append("\n")
                            return
                        }
                        val nextBold = bold || tag == "b" || tag == "strong"
                        val nextItalic = italic || tag == "i" || tag == "em" || tag == "cite"
                        val nextMono = mono || tag == "code" || tag == "kbd" || tag == "tt"
                        node.childNodes().forEach { walk(it, nextBold, nextItalic, nextMono) }
                    }
                }
            }
            walk(element, bold = false, italic = false, mono = false)
        }.let { annotated ->
            val trimmed = annotated.text.trim()
            if (trimmed.isEmpty()) return AnnotatedString("")
            val startTrim = annotated.text.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            val endTrim = (annotated.text.indexOfLast { !it.isWhitespace() } + 1).coerceAtLeast(startTrim)
            annotated.subSequence(startTrim, endTrim)
        }
    }

    private fun findEntry(entries: Map<String, ByteArray>, path: String): ByteArray? {
        val norm = normalizeZipPath(path)
        return entries[norm]
            ?: entries.entries.firstOrNull { it.key.equals(norm, ignoreCase = true) }?.value
    }

    private fun normalizeZipPath(raw: String): String {
        return decodePath(raw)
            .replace('\\', '/')
            .trimStart('/')
            .replace(Regex("/+"), "/")
    }

    private fun decodePath(raw: String): String {
        return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
    }

    private fun resolveRelative(baseDir: String, relativePath: String): String {
        val combined = if (baseDir.isBlank()) relativePath else "$baseDir/$relativePath"
        val parts = mutableListOf<String>()
        combined.replace('\\', '/').split('/').forEach { segment ->
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(segment)
            }
        }
        return parts.joinToString("/")
    }
}
