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
    val blocks: List<ReaderBlock>
)

data class ParsedBook(
    val title: String,
    val author: String,
    val chapters: List<ReaderChapter>
)
