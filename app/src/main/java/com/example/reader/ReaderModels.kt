package com.example.reader

import androidx.compose.ui.text.AnnotatedString

sealed interface ReaderBlock {
    data class Heading(
        val level: Int,
        val text: AnnotatedString,
        val plainText: String
    ) : ReaderBlock

    data class Paragraph(
        val text: AnnotatedString,
        val plainText: String
    ) : ReaderBlock

    data class Quote(
        val text: AnnotatedString,
        val plainText: String
    ) : ReaderBlock

    data class ListItem(
        val marker: String,
        val text: AnnotatedString,
        val plainText: String
    ) : ReaderBlock

    data class CodeBlock(
        val code: String
    ) : ReaderBlock

    data object Divider : ReaderBlock
}

data class ReaderChapter(
    val index: Int,
    val title: String,
    val blocks: List<ReaderBlock>,
    val anchorMap: Map<String, Int> = emptyMap()
)

data class ReaderHeadingRef(
    val title: String,
    val level: Int,
    val chapterIndex: Int,
    val blockIndex: Int,
    val chapterTitle: String
)

data class ReaderTocItem(
    val title: String,
    val chapterIndex: Int,
    val blockIndex: Int = 0,
    val depth: Int = 0
)

data class ParsedBook(
    val title: String,
    val author: String,
    val chapters: List<ReaderChapter>,
    val toc: List<ReaderTocItem> = emptyList(),
    val headings: List<ReaderHeadingRef> = emptyList()
)

fun buildHeadingsIndex(chapters: List<ReaderChapter>): List<ReaderHeadingRef> {
    return buildList {
        chapters.forEach { chapter ->
            chapter.blocks.forEachIndexed { blockIdx, block ->
                if (block is ReaderBlock.Heading && block.plainText.isNotBlank()) {
                    add(
                        ReaderHeadingRef(
                            title = block.plainText.trim(),
                            level = block.level,
                            chapterIndex = chapter.index,
                            blockIndex = blockIdx,
                            chapterTitle = chapter.title
                        )
                    )
                }
            }
        }
    }
}
