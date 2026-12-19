package com.example.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import java.io.File

object MarkdownParser {

    fun parseFile(file: File, fallbackTitle: String): ParsedBook {
        val raw = file.readText(Charsets.UTF_8)
        return parseText(raw, fallbackTitle)
    }

    fun parseText(rawText: String, fallbackTitle: String): ParsedBook {
        val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
        val lines = normalized.lines()

        var inferredTitle = fallbackTitle
        val allSections = mutableListOf<Pair<String, MutableList<ReaderBlock>>>()
        var currentTitle = fallbackTitle
        var currentBlocks = mutableListOf<ReaderBlock>()

        fun flushSection() {
            if (currentBlocks.isNotEmpty()) {
                allSections.add(currentTitle to currentBlocks)
                currentBlocks = mutableListOf()
            }
        }

        val paragraphBuffer = StringBuilder()
        fun flushParagraph() {
            val content = paragraphBuffer.toString().trim()
            paragraphBuffer.clear()
            if (content.isNotEmpty()) {
                val annotated = parseInlineMarkdown(content)
                currentBlocks.add(ReaderBlock.Paragraph(annotated, annotated.text))
            }
        }

        val quoteBuffer = StringBuilder()
        fun flushQuote() {
            val content = quoteBuffer.toString().trim()
            quoteBuffer.clear()
            if (content.isNotEmpty()) {
                val annotated = parseInlineMarkdown(content)
                currentBlocks.add(ReaderBlock.Quote(annotated, annotated.text))
            }
        }

        var inCodeFence = false
        val codeBuffer = StringBuilder()
        var h1Count = 0

        for (rawLine in lines) {
            val trimmed = rawLine.trim()

            if (trimmed.startsWith("```")) {
                flushParagraph()
                flushQuote()
                if (inCodeFence) {
                    currentBlocks.add(ReaderBlock.CodeBlock(codeBuffer.toString().trimEnd('\n')))
                    codeBuffer.clear()
                    inCodeFence = false
                } else {
                    inCodeFence = true
                }
                continue
            }

            if (inCodeFence) {
                codeBuffer.appendLine(rawLine)
                continue
            }

            if (trimmed.isEmpty()) {
                flushParagraph()
                flushQuote()
                continue
            }

            // Horizontal rule
            if (trimmed.matches(Regex("^(-{3,}|\\*{3,}|_{3,})$"))) {
                flushParagraph()
                flushQuote()
                currentBlocks.add(ReaderBlock.Divider)
                continue
            }

            // Headings
            val headingMatch = Regex("^(#{1,6})\\s+(.*)$").find(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                flushQuote()
                val level = headingMatch.groupValues[1].length
                val headingText = headingMatch.groupValues[2].trim()
                val annotated = parseInlineMarkdown(headingText)
                if (level == 1) {
                    h1Count++
                    if (h1Count == 1 && inferredTitle == fallbackTitle && annotated.text.isNotBlank()) {
                        inferredTitle = annotated.text
                    } else if (h1Count >= 2 && currentBlocks.isNotEmpty()) {
                        flushSection()
                    }
                    currentTitle = annotated.text.ifBlank { fallbackTitle }
                }
                currentBlocks.add(ReaderBlock.Heading(level, annotated, annotated.text))
                continue
            }

            // Blockquote
            if (trimmed.startsWith(">")) {
                flushParagraph()
                val quoteText = trimmed.removePrefix(">").trim()
                if (quoteBuffer.isNotEmpty()) quoteBuffer.append(' ')
                quoteBuffer.append(quoteText)
                continue
            } else {
                flushQuote()
            }

            // Bullet list
            val bulletMatch = Regex("^[-*+]\\s+(.*)$").find(trimmed)
            if (bulletMatch != null) {
                flushParagraph()
                val annotated = parseInlineMarkdown(bulletMatch.groupValues[1].trim())
                currentBlocks.add(ReaderBlock.ListItem("•", annotated, annotated.text))
                continue
            }

            // Ordered list
            val orderedMatch = Regex("^(\\d+\\.)\\s+(.*)$").find(trimmed)
            if (orderedMatch != null) {
                flushParagraph()
                val marker = orderedMatch.groupValues[1]
                val annotated = parseInlineMarkdown(orderedMatch.groupValues[2].trim())
                currentBlocks.add(ReaderBlock.ListItem(marker, annotated, annotated.text))
                continue
            }

            // Regular paragraph continuation
            if (paragraphBuffer.isNotEmpty()) paragraphBuffer.append(' ')
            paragraphBuffer.append(trimmed)
        }

        if (inCodeFence && codeBuffer.isNotEmpty()) {
            currentBlocks.add(ReaderBlock.CodeBlock(codeBuffer.toString().trimEnd('\n')))
        }
        flushParagraph()
        flushQuote()
        flushSection()

        val chapters = if (allSections.isEmpty()) {
            listOf(
                ReaderChapter(
                    index = 0,
                    title = inferredTitle,
                    blocks = listOf(
                        ReaderBlock.Paragraph(
                            AnnotatedString("This Markdown file appears to be empty."),
                            "This Markdown file appears to be empty."
                        )
                    )
                )
            )
        } else {
            allSections.mapIndexed { idx, (title, blocks) ->
                ReaderChapter(index = idx, title = title.ifBlank { "Section ${idx + 1}" }, blocks = blocks)
            }
        }

        return ParsedBook(
            title = inferredTitle,
            author = "",
            chapters = chapters,
            headings = buildHeadingsIndex(chapters)
        )
    }

    fun parseInlineMarkdown(input: String): AnnotatedString {
        return buildAnnotatedString {
            var i = 0
            while (i < input.length) {
                when {
                    // Inline code: `code`
                    input[i] == '`' -> {
                        val end = input.indexOf('`', i + 1)
                        if (end > i + 1) {
                            val startIdx = length
                            append(input.substring(i + 1, end))
                            addStyle(
                                SpanStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 0.88.em
                                ),
                                startIdx,
                                length
                            )
                            i = end + 1
                        } else {
                            append(input[i])
                            i++
                        }
                    }

                    // Link: [label](url)
                    input[i] == '[' -> {
                        val closeBracket = input.indexOf(']', i + 1)
                        if (closeBracket > i + 1 && closeBracket + 1 < input.length && input[closeBracket + 1] == '(') {
                            val closeParen = input.indexOf(')', closeBracket + 2)
                            if (closeParen > closeBracket + 2) {
                                val startIdx = length
                                append(input.substring(i + 1, closeBracket))
                                addStyle(
                                    SpanStyle(textDecoration = TextDecoration.Underline),
                                    startIdx,
                                    length
                                )
                                i = closeParen + 1
                            } else {
                                append(input[i])
                                i++
                            }
                        } else {
                            append(input[i])
                            i++
                        }
                    }

                    // Bold + Italic: ***text***
                    input.startsWith("***", i) -> {
                        val end = input.indexOf("***", i + 3)
                        if (end > i + 3) {
                            val startIdx = length
                            append(input.substring(i + 3, end))
                            addStyle(
                                SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
                                startIdx,
                                length
                            )
                            i = end + 3
                        } else {
                            append(input[i])
                            i++
                        }
                    }

                    // Bold: **text** or __text__
                    input.startsWith("**", i) || input.startsWith("__", i) -> {
                        val delim = input.substring(i, i + 2)
                        val end = input.indexOf(delim, i + 2)
                        if (end > i + 2) {
                            val startIdx = length
                            append(input.substring(i + 2, end))
                            addStyle(SpanStyle(fontWeight = FontWeight.Bold), startIdx, length)
                            i = end + 2
                        } else {
                            append(input[i])
                            i++
                        }
                    }

                    // Strikethrough: ~~text~~
                    input.startsWith("~~", i) -> {
                        val end = input.indexOf("~~", i + 2)
                        if (end > i + 2) {
                            val startIdx = length
                            append(input.substring(i + 2, end))
                            addStyle(
                                SpanStyle(textDecoration = TextDecoration.LineThrough),
                                startIdx,
                                length
                            )
                            i = end + 2
                        } else {
                            append(input[i])
                            i++
                        }
                    }

                    // Italic: *text* or _text_
                    (input[i] == '*' || input[i] == '_') -> {
                        val delim = input[i]
                        val end = input.indexOf(delim, i + 1)
                        val prevCharIsWord = i > 0 && input[i - 1].isLetterOrDigit()
                        val validOpen = !prevCharIsWord && end > i + 1 && !input[i + 1].isWhitespace()
                        if (validOpen) {
                            val startIdx = length
                            append(input.substring(i + 1, end))
                            addStyle(SpanStyle(fontStyle = FontStyle.Italic), startIdx, length)
                            i = end + 1
                        } else {
                            append(input[i])
                            i++
                        }
                    }

                    else -> {
                        append(input[i])
                        i++
                    }
                }
            }
        }
    }
}
