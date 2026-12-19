package com.example.reader

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.text.AnnotatedString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

object PdfParser {

    fun parseFile(file: File, fallbackTitle: String): ParsedBook {
        val chapters = mutableListOf<ReaderChapter>()
        var tocItems: List<ReaderTocItem> = emptyList()
        var docTitle = fallbackTitle
        var docAuthor = ""

        PDDocument.load(file).use { document ->
            val info = document.documentInformation
            val metaTitle = info?.title?.trim().orEmpty()
            if (metaTitle.isNotBlank()) docTitle = metaTitle
            docAuthor = info?.author?.trim().orEmpty()

            val totalPages = document.numberOfPages.coerceAtLeast(1)
            val stripper = PDFTextStripper().apply {
                sortByPosition = true
            }

            for (pageNum in 1..totalPages) {
                stripper.startPage = pageNum
                stripper.endPage = pageNum
                val rawPageText = runCatching { stripper.getText(document) }.getOrDefault("")
                val blocks = convertPageTextToBlocks(rawPageText)
                chapters.add(
                    ReaderChapter(
                        index = pageNum - 1,
                        title = "Page $pageNum",
                        blocks = if (blocks.isEmpty()) {
                            listOf(
                                ReaderBlock.Paragraph(
                                    AnnotatedString("No extractable text on page $pageNum. Switch to Original mode to view scanned pages or diagrams."),
                                    "No extractable text on page $pageNum. Switch to Original mode to view scanned pages or diagrams."
                                )
                            )
                        } else blocks
                    )
                )
            }

            runCatching {
                val outline = document.documentCatalog?.documentOutline ?: return@runCatching
                val list = mutableListOf<ReaderTocItem>()
                fun walk(
                    parent: com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode,
                    depth: Int
                ) {
                    var node = parent.firstChild
                    var guard = 0
                    while (node != null && guard < 400) {
                        val title = node.title?.trim().orEmpty()
                        val destPage = runCatching { node.findDestinationPage(document) }.getOrNull()
                        val pageIdx = if (destPage != null) document.pages.indexOf(destPage) else -1
                        if (title.isNotBlank() && pageIdx in 0 until chapters.size) {
                            list.add(
                                ReaderTocItem(
                                    title = title,
                                    chapterIndex = pageIdx,
                                    blockIndex = 0,
                                    depth = depth.coerceIn(0, 3)
                                )
                            )
                        }
                        if (node.hasChildren()) walk(node, depth + 1)
                        node = node.nextSibling
                        guard++
                    }
                }
                walk(outline, 0)
                tocItems = list
            }
        }

        if (chapters.isEmpty()) {
            chapters.add(
                ReaderChapter(
                    index = 0,
                    title = "Page 1",
                    blocks = listOf(
                        ReaderBlock.Paragraph(
                            AnnotatedString("Could not extract text from this PDF. Try switching to Original mode."),
                            "Could not extract text from this PDF. Try switching to Original mode."
                        )
                    )
                )
            )
        }

        return ParsedBook(
            title = docTitle,
            author = docAuthor,
            chapters = chapters,
            toc = tocItems,
            headings = buildHeadingsIndex(chapters)
        )
    }

    private fun convertPageTextToBlocks(raw: String): List<ReaderBlock> {
        val cleaned = raw.replace("\r\n", "\n").replace("\r", "\n")
        val lines = cleaned.lines()
        val blocks = mutableListOf<ReaderBlock>()
        val paragraph = StringBuilder()

        fun flush() {
            val text = paragraph.toString()
                .replace(Regex("\\s+"), " ")
                .trim()
            paragraph.clear()
            if (text.isNotEmpty()) {
                blocks.add(ReaderBlock.Paragraph(AnnotatedString(text), text))
            }
        }

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                flush()
                continue
            }
            if (line.startsWith("• ") || line.startsWith("- ") || line.startsWith("* ")) {
                flush()
                val body = line.drop(2).trim()
                if (body.isNotEmpty()) {
                    blocks.add(ReaderBlock.ListItem("•", AnnotatedString(body), body))
                }
                continue
            }
            // Join hyphenated words broken across lines in PDFs
            if (paragraph.isNotEmpty() && paragraph.endsWith("-") && line.first().isLowerCase()) {
                paragraph.deleteCharAt(paragraph.lastIndex)
                paragraph.append(line)
            } else {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(line)
            }
        }
        flush()
        return blocks
    }

    fun getPdfPageCount(file: File): Int {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
        }.getOrDefault(1)
    }

    fun renderPageBitmap(file: File, pageIndex: Int, targetWidthPx: Int): Bitmap? {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount == 0) return null
                    val safeIdx = pageIndex.coerceIn(0, renderer.pageCount - 1)
                    renderer.openPage(safeIdx).use { page ->
                        val width = targetWidthPx.coerceIn(480, 2200)
                        val scale = width.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                        val height = (page.height * scale).toInt().coerceIn(480, 3200)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }.getOrNull()
    }
}
