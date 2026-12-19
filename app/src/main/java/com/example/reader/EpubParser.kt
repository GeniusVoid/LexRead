package com.example.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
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

    private data class RawTocEntry(
        val label: String,
        val resolvedPath: String,
        val fragment: String,
        val depth: Int
    )

    private data class ExtractedChapterData(
        val path: String,
        val fallbackTitle: String,
        val blocks: List<ReaderBlock>,
        val anchorMap: Map<String, Int>,
        val headingSplitIndices: List<Pair<Int, String>>
    )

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
                        while (read != -1 && total < 10 * 1024 * 1024) {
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
        val opfPathRaw = containerBytes?.let { bytes ->
            val containerDoc = Jsoup.parse(String(bytes, Charsets.UTF_8), "", Parser.xmlParser())
            elementsByLocalName(containerDoc, "rootfile")
                .firstOrNull { it.attr("full-path").isNotBlank() }
                ?.attr("full-path")
        } ?: entries.keys.firstOrNull { it.endsWith(".opf", ignoreCase = true) }
            ?: throw IllegalStateException("Invalid EPUB: missing OPF package file")

        val opfPath = normalizeZipPath(opfPathRaw)
        val opfDir = opfPath.substringBeforeLast('/', "")
        val opfBytes = findEntry(entries, opfPath)
            ?: throw IllegalStateException("Invalid EPUB: unable to read $opfPath")

        val opfDoc = Jsoup.parse(String(opfBytes, Charsets.UTF_8), "", Parser.xmlParser())

        val bookTitle = elementsByLocalName(opfDoc, "title")
            .firstOrNull()?.text()?.trim().orEmpty()
            .ifBlank { fallbackTitle }
        val author = elementsByLocalName(opfDoc, "creator")
            .firstOrNull()?.text()?.trim().orEmpty()

        // Namespace-agnostic manifest extraction
        val manifest = mutableMapOf<String, String>()
        var ncxPath: String? = null
        var navPath: String? = null

        elementsByLocalName(opfDoc, "item").forEach { item ->
            val id = item.attr("id").trim()
            val hrefRaw = item.attr("href").trim()
            val mediaType = item.attr("media-type").lowercase()
            val properties = item.attr("properties").lowercase()
            if (hrefRaw.isNotBlank()) {
                val resolved = resolveRelative(opfDir, decodePath(hrefRaw.substringBefore('#')))
                if (id.isNotBlank()) manifest[id] = resolved
                if (mediaType.contains("dtbncx") || resolved.endsWith(".ncx", ignoreCase = true)) {
                    ncxPath = resolved
                }
                if (properties.split(Regex("\\s+")).contains("nav") ||
                    resolved.substringAfterLast('/').equals("nav.xhtml", ignoreCase = true)
                ) {
                    navPath = resolved
                }
            }
        }

        // Fallback search if manifest omitted nav/ncx properties
        if (ncxPath == null) {
            ncxPath = entries.keys.firstOrNull { it.endsWith(".ncx", ignoreCase = true) }
        }
        if (navPath == null) {
            navPath = entries.keys.firstOrNull {
                val name = it.substringAfterLast('/').lowercase()
                name == "nav.xhtml" || name == "nav.html" || name == "toc.xhtml"
            }
        }

        // Spine order (namespace-agnostic)
        val spinePaths = elementsByLocalName(opfDoc, "itemref").mapNotNull { ref ->
            val idref = ref.attr("idref").trim()
            val linear = ref.attr("linear").lowercase()
            if (linear == "no") null else manifest[idref]
        }.distinct()

        // Include non-linear readable pages only if spine is empty
        val orderedPaths = if (spinePaths.isNotEmpty()) {
            spinePaths
        } else {
            entries.keys.filter {
                val lower = it.lowercase()
                (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")) &&
                    it != navPath
            }.sorted()
        }

        // Parse BOTH EPUB3 nav.xhtml and EPUB2 toc.ncx for rich chapter/heading titles
        val rawTocEntries = buildList {
            addAll(parseNavXhtml(entries, navPath))
            if (isEmpty()) {
                addAll(parseNcxToc(entries, ncxPath))
            }
        }

        val tocTitleByPath = mutableMapOf<String, String>()
        val tocTitleByFile = mutableMapOf<String, String>()
        rawTocEntries.forEach { entry ->
            if (entry.label.isNotBlank()) {
                tocTitleByPath.putIfAbsent(entry.resolvedPath, entry.label)
                tocTitleByFile.putIfAbsent(entry.resolvedPath.substringAfterLast('/'), entry.label)
            }
        }

        // Extract raw chapter blocks + anchor ID maps
        val extractedList = mutableListOf<ExtractedChapterData>()
        for (path in orderedPaths) {
            val bytes = findEntry(entries, path) ?: continue
            val html = String(bytes, Charsets.UTF_8)
            val doc = Jsoup.parse(html)
            val body = doc.body() ?: continue
            val result = extractBlocksWithAnchors(body)
            if (result.blocks.isEmpty()) continue

            val fileName = path.substringAfterLast('/')
            val firstHeading = result.blocks.firstOrNull { it is ReaderBlock.Heading }
                ?.let { (it as ReaderBlock.Heading).plainText.trim() }
                ?.takeIf { it.isNotBlank() }
            val tocLabel = tocTitleByPath[path] ?: tocTitleByFile[fileName]
            val docTitle = doc.title().trim().takeIf {
                it.isNotBlank() && !it.equals("Document", true) && !it.equals("Untitled", true)
            }

            // Collect major heading boundaries for splitting single-file EPUBs
            val splitPoints = result.blocks.mapIndexedNotNull { idx, block ->
                if (block is ReaderBlock.Heading && block.level <= 2 && block.plainText.isNotBlank()) {
                    idx to block.plainText.trim()
                } else null
            }

            extractedList.add(
                ExtractedChapterData(
                    path = path,
                    fallbackTitle = tocLabel ?: firstHeading ?: docTitle ?: "",
                    blocks = result.blocks,
                    anchorMap = result.anchorMap,
                    headingSplitIndices = splitPoints
                )
            )
        }

        // Build final chapters, intelligently splitting huge single-file EPUBs by H1/H2 or TOC anchors
        val chapters = mutableListOf<ReaderChapter>()
        // Track mapping from (originalPath, originalBlockIdx) -> (finalChapterIdx, finalBlockIdx)
        val pathAnchorLookup = mutableMapOf<String, MutableList<Pair<IntRange, Pair<Int, Int>>>>()

        val shouldSplitSingleFile = extractedList.size <= 2 && extractedList.any { it.blocks.size >= 18 }

        for (extracted in extractedList) {
            val h1Splits = extracted.blocks.mapIndexedNotNull { idx, block ->
                if (block is ReaderBlock.Heading && block.level == 1 && block.plainText.isNotBlank()) {
                    idx to block.plainText.trim()
                } else null
            }
            val chosenSplits = when {
                !shouldSplitSingleFile -> emptyList()
                h1Splits.size >= 2 -> h1Splits
                extracted.headingSplitIndices.size >= 2 -> extracted.headingSplitIndices
                else -> {
                    // Try splitting by TOC fragment anchors pointing into this single file
                    val fragTargets = rawTocEntries
                        .filter { it.resolvedPath.equals(extracted.path, ignoreCase = true) ||
                            it.resolvedPath.substringAfterLast('/').equals(extracted.path.substringAfterLast('/'), ignoreCase = true) }
                        .mapNotNull { entry ->
                            val idx = extracted.anchorMap[entry.fragment] ?: return@mapNotNull null
                            idx to entry.label
                        }
                        .distinctBy { it.first }
                        .sortedBy { it.first }
                    if (fragTargets.size >= 2) fragTargets else emptyList()
                }
            }

            if (chosenSplits.size >= 2) {
                val boundaries = mutableListOf<Triple<Int, Int, String>>()
                if (chosenSplits.first().first > 0) {
                    boundaries.add(
                        Triple(
                            0,
                            chosenSplits.first().first,
                            extracted.fallbackTitle.ifBlank { "Opening" }
                        )
                    )
                }
                chosenSplits.forEachIndexed { i, (startIdx, headingTitle) ->
                    val endIdx = if (i + 1 < chosenSplits.size) chosenSplits[i + 1].first else extracted.blocks.size
                    if (endIdx > startIdx) {
                        boundaries.add(Triple(startIdx, endIdx, headingTitle))
                    }
                }

                boundaries.forEach { (start, end, title) ->
                    val subBlocks = extracted.blocks.subList(start, end)
                    val newChapterIdx = chapters.size
                    val remappedAnchors = extracted.anchorMap
                        .filterValues { it in start until end }
                        .mapValues { (_, oldIdx) -> oldIdx - start }
                    chapters.add(
                        ReaderChapter(
                            index = newChapterIdx,
                            title = title.ifBlank { "Chapter ${newChapterIdx + 1}" },
                            blocks = subBlocks,
                            anchorMap = remappedAnchors
                        )
                    )
                    pathAnchorLookup.getOrPut(extracted.path) { mutableListOf() }
                        .add((start until end) to (newChapterIdx to start))
                }
            } else {
                val newChapterIdx = chapters.size
                chapters.add(
                    ReaderChapter(
                        index = newChapterIdx,
                        title = extracted.fallbackTitle.ifBlank { "Chapter ${newChapterIdx + 1}" },
                        blocks = extracted.blocks,
                        anchorMap = extracted.anchorMap
                    )
                )
                pathAnchorLookup.getOrPut(extracted.path) { mutableListOf() }
                    .add((0 until extracted.blocks.size) to (newChapterIdx to 0))
            }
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

        // Resolve TOC entries into exact (chapterIndex, blockIndex)
        val resolvedToc = resolveTocItems(rawTocEntries, chapters, pathAnchorLookup)
        val headings = buildHeadingsIndex(chapters)

        return ParsedBook(
            title = bookTitle,
            author = author,
            chapters = chapters,
            toc = resolvedToc,
            headings = headings
        )
    }

    private fun resolveTocItems(
        rawEntries: List<RawTocEntry>,
        chapters: List<ReaderChapter>,
        pathRanges: Map<String, List<Pair<IntRange, Pair<Int, Int>>>>
    ): List<ReaderTocItem> {
        if (rawEntries.isEmpty()) return emptyList()
        val items = mutableListOf<ReaderTocItem>()

        for (entry in rawEntries) {
            if (entry.label.isBlank()) continue
            val matchedKey = pathRanges.keys.firstOrNull { key ->
                key.equals(entry.resolvedPath, ignoreCase = true) ||
                    key.substringAfterLast('/').equals(entry.resolvedPath.substringAfterLast('/'), ignoreCase = true)
            } ?: continue

            val ranges = pathRanges[matchedKey] ?: continue
            var targetChapter = ranges.first().second.first
            var targetBlock = 0

            if (entry.fragment.isNotBlank()) {
                for ((_, chPair) in ranges) {
                    val ch = chapters.getOrNull(chPair.first) ?: continue
                    val localBlock = ch.anchorMap[entry.fragment]
                    if (localBlock != null) {
                        targetChapter = ch.index
                        targetBlock = localBlock
                        break
                    }
                }
            }
            items.add(
                ReaderTocItem(
                    title = entry.label,
                    chapterIndex = targetChapter,
                    blockIndex = targetBlock,
                    depth = entry.depth.coerceIn(0, 3)
                )
            )
        }
        return items
    }

    private fun parseNavXhtml(entries: Map<String, ByteArray>, navPath: String?): List<RawTocEntry> {
        if (navPath == null) return emptyList()
        val bytes = findEntry(entries, navPath) ?: return emptyList()
        val navDir = navPath.substringBeforeLast('/', "")
        val result = mutableListOf<RawTocEntry>()

        runCatching {
            val doc = Jsoup.parse(String(bytes, Charsets.UTF_8))
            val tocNav = doc.select("nav").firstOrNull { nav ->
                val epubType = nav.attr("epub:type").lowercase()
                val role = nav.attr("role").lowercase()
                epubType.contains("toc") || role.contains("doc-toc")
            } ?: doc.select("nav").firstOrNull() ?: return@runCatching

            fun walkList(listEl: Element, depth: Int) {
                for (li in listEl.children()) {
                    if (!li.tagName().equals("li", ignoreCase = true)) continue
                    val link = li.children().firstOrNull { it.tagName().equals("a", ignoreCase = true) }
                        ?: li.selectFirst("a[href]")
                    if (link != null) {
                        val label = link.text().trim()
                        val href = link.attr("href").trim()
                        if (label.isNotBlank() && href.isNotBlank()) {
                            val filePart = decodePath(href.substringBefore('#'))
                            val fragment = decodePath(href.substringAfter('#', ""))
                            val resolved = if (filePart.isBlank()) navPath else resolveRelative(navDir, filePart)
                            result.add(RawTocEntry(label, resolved, fragment, depth))
                        }
                    }
                    li.children().filter {
                        val t = it.tagName().lowercase()
                        t == "ol" || t == "ul"
                    }.forEach { sub -> walkList(sub, depth + 1) }
                }
            }

            tocNav.children().filter {
                val t = it.tagName().lowercase()
                t == "ol" || t == "ul"
            }.forEach { list -> walkList(list, 0) }
        }
        return result
    }

    private fun parseNcxToc(entries: Map<String, ByteArray>, ncxPath: String?): List<RawTocEntry> {
        if (ncxPath == null) return emptyList()
        val bytes = findEntry(entries, ncxPath) ?: return emptyList()
        val ncxDir = ncxPath.substringBeforeLast('/', "")
        val result = mutableListOf<RawTocEntry>()

        runCatching {
            val doc = Jsoup.parse(String(bytes, Charsets.UTF_8), "", Parser.xmlParser())
            val navMap = elementsByLocalName(doc, "navMap").firstOrNull() ?: doc

            fun walkNavPoints(parent: Element, depth: Int) {
                parent.children().forEach { child ->
                    if (child.tagName().substringAfter(':').equals("navPoint", ignoreCase = true)) {
                        val label = child.children()
                            .firstOrNull { it.tagName().substringAfter(':').equals("navLabel", true) }
                            ?.let { lbl -> elementsByLocalName(lbl, "text").firstOrNull()?.text()?.trim() }
                            .orEmpty()
                        val srcRaw = child.children()
                            .firstOrNull { it.tagName().substringAfter(':').equals("content", true) }
                            ?.attr("src")
                            .orEmpty()
                        if (label.isNotBlank() && srcRaw.isNotBlank()) {
                            val filePart = decodePath(srcRaw.substringBefore('#'))
                            val fragment = decodePath(srcRaw.substringAfter('#', ""))
                            val resolved = resolveRelative(ncxDir, filePart)
                            result.add(RawTocEntry(label, resolved, fragment, depth))
                        }
                        walkNavPoints(child, depth + 1)
                    }
                }
            }

            walkNavPoints(navMap, 0)
        }
        return result
    }

    private data class BlockExtractionResult(
        val blocks: List<ReaderBlock>,
        val anchorMap: Map<String, Int>
    )

    private fun extractBlocksWithAnchors(root: Element): BlockExtractionResult {
        val blocks = mutableListOf<ReaderBlock>()
        val anchors = mutableMapOf<String, Int>()

        fun recordId(el: Element, targetBlockIdx: Int) {
            val id = el.id().trim()
            if (id.isNotBlank()) anchors.putIfAbsent(id, targetBlockIdx)
            val nameAttr = el.attr("name").trim()
            if (nameAttr.isNotBlank()) anchors.putIfAbsent(nameAttr, targetBlockIdx)
            el.select("[id], [name]").forEach { nested ->
                val nid = nested.id().trim()
                if (nid.isNotBlank()) anchors.putIfAbsent(nid, targetBlockIdx)
                val nName = nested.attr("name").trim()
                if (nName.isNotBlank()) anchors.putIfAbsent(nName, targetBlockIdx)
            }
        }

        fun visit(element: Element) {
            for (child in element.children()) {
                val tag = child.tagName().lowercase()
                if (tag in setOf("script", "style", "svg", "head", "nav")) continue

                val selfId = child.id().trim()
                val beforeIdx = blocks.size

                when (tag) {
                    "h1", "h2", "h3", "h4", "h5", "h6" -> {
                        val annotated = buildStyledText(child)
                        if (annotated.text.isNotBlank()) {
                            val level = tag.drop(1).toIntOrNull()?.coerceIn(1, 6) ?: 2
                            recordId(child, blocks.size)
                            blocks.add(ReaderBlock.Heading(level, annotated, annotated.text))
                        } else if (selfId.isNotBlank()) {
                            anchors.putIfAbsent(selfId, beforeIdx)
                        }
                    }
                    "p" -> {
                        val annotated = buildStyledText(child)
                        if (annotated.text.isNotBlank()) {
                            recordId(child, blocks.size)
                            blocks.add(ReaderBlock.Paragraph(annotated, annotated.text))
                        } else if (selfId.isNotBlank()) {
                            anchors.putIfAbsent(selfId, beforeIdx)
                        }
                    }
                    "blockquote" -> {
                        val annotated = buildStyledText(child)
                        if (annotated.text.isNotBlank()) {
                            recordId(child, blocks.size)
                            blocks.add(ReaderBlock.Quote(annotated, annotated.text))
                        }
                    }
                    "li" -> {
                        val annotated = buildStyledText(child)
                        if (annotated.text.isNotBlank()) {
                            recordId(child, blocks.size)
                            blocks.add(ReaderBlock.ListItem("•", annotated, annotated.text))
                        }
                    }
                    "pre" -> {
                        val code = child.wholeText().trim()
                        if (code.isNotBlank()) {
                            recordId(child, blocks.size)
                            blocks.add(ReaderBlock.CodeBlock(code))
                        }
                    }
                    "hr" -> {
                        if (selfId.isNotBlank()) anchors.putIfAbsent(selfId, blocks.size)
                        blocks.add(ReaderBlock.Divider)
                    }
                    else -> {
                        val hasBlockChildren = child.children().any {
                            it.tagName().lowercase() in setOf(
                                "p", "div", "section", "article", "header", "main", "h1", "h2", "h3",
                                "h4", "h5", "h6", "blockquote", "ul", "ol", "li", "pre"
                            )
                        }
                        if (selfId.isNotBlank()) anchors.putIfAbsent(selfId, beforeIdx)
                        if (hasBlockChildren) {
                            visit(child)
                        } else {
                            val annotated = buildStyledText(child)
                            if (annotated.text.isNotBlank()) {
                                recordId(child, blocks.size)
                                blocks.add(ReaderBlock.Paragraph(annotated, annotated.text))
                            }
                        }
                    }
                }
            }
        }

        visit(root)

        if (blocks.isEmpty()) {
            val fallback = buildStyledText(root)
            if (fallback.text.isNotBlank()) {
                blocks.add(ReaderBlock.Paragraph(fallback, fallback.text))
            }
        }

        return BlockExtractionResult(blocks, anchors)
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
                                        fontSize = if (mono) 0.88.em else TextUnit.Unspecified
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

    private fun elementsByLocalName(root: Element, localName: String): List<Element> {
        return root.allElements.filter {
            it.tagName().substringAfter(':').equals(localName, ignoreCase = true)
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
