package com.example

import com.example.data.local.LineNoteEntity
import com.example.reader.NoteExporter
import com.example.reader.WordContextExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightAndNoteUnitTest {

    @Test
    fun `extractSentenceRange returns exact trimmed sentence offsets`() {
        val text = "First sentence here. Second wondrous sentence! Third line."
        val wordIdx = text.indexOf("wondrous")
        val range = WordContextExtractor.extractSentenceRange(text, wordIdx, wordIdx + "wondrous".length)
        val extracted = text.substring(range.first, range.last + 1)
        assertEquals("Second wondrous sentence!", extracted)
    }

    @Test
    fun `extractWordBounds expands offset to full word`() {
        val text = "Reading inspires lucid thinking."
        val idx = text.indexOf("lucid") + 2
        val bounds = WordContextExtractor.extractWordBounds(text, idx)
        assertNotNull(bounds)
        assertEquals("lucid", text.substring(bounds!!.first, bounds.last + 1))
    }

    @Test
    fun `extractAnchor captures surrounding prefix and suffix`() {
        val text = "The quick brown fox jumps over the lazy dog."
        val start = text.indexOf("fox")
        val end = start + 3
        val (prefix, suffix) = WordContextExtractor.extractAnchor(text, start, end, pad = 10)
        assertEquals("ick brown ", prefix)
        assertEquals(" jumps ove", suffix)
    }

    @Test
    fun `resolveEntryType distinguishes note, highlight, and highlight note`() {
        assertEquals(
            LineNoteEntity.TYPE_NOTE,
            LineNoteEntity.resolveEntryType("Thought", "", -1)
        )
        assertEquals(
            LineNoteEntity.TYPE_HIGHLIGHT,
            LineNoteEntity.resolveEntryType("", LineNoteEntity.COLOR_AMBER, 5)
        )
        assertEquals(
            LineNoteEntity.TYPE_HIGHLIGHT_NOTE,
            LineNoteEntity.resolveEntryType("Love this", LineNoteEntity.COLOR_SKY, 5)
        )
    }

    @Test
    fun `LineNoteEntity flags highlight only accurately`() {
        val hlOnly = LineNoteEntity(
            bookId = 1,
            bookTitle = "Test",
            chapterIndex = 0,
            blockIndex = 2,
            lineSnippet = "Quoted line",
            noteText = "",
            startOffset = 0,
            endOffset = 11,
            highlightColor = LineNoteEntity.COLOR_MINT,
            entryType = LineNoteEntity.TYPE_HIGHLIGHT
        )
        assertTrue(hlOnly.isSpanHighlight)
        assertTrue(hlOnly.isHighlightOnly)
        assertFalse(hlOnly.hasNoteText)
    }

    @Test
    fun `NoteExporter outputs chapter grouped markdown with tags and colors`() {
        val notes = listOf(
            LineNoteEntity(
                id = 1,
                bookId = 1,
                bookTitle = "Meditations",
                chapterIndex = 1,
                blockIndex = 0,
                lineSnippet = "Waste no more time arguing.",
                noteText = "Apply daily.",
                startOffset = 0,
                endOffset = 27,
                highlightColor = LineNoteEntity.COLOR_AMBER,
                entryType = LineNoteEntity.TYPE_HIGHLIGHT_NOTE,
                customTag = "Idea"
            ),
            LineNoteEntity(
                id = 2,
                bookId = 1,
                bookTitle = "Meditations",
                chapterIndex = 0,
                blockIndex = 3,
                lineSnippet = "Begin each day telling thyself.",
                noteText = "",
                startOffset = 0,
                endOffset = 31,
                highlightColor = LineNoteEntity.COLOR_SKY,
                entryType = LineNoteEntity.TYPE_HIGHLIGHT
            )
        )
        val md = NoteExporter.toMarkdown("Meditations", notes, isPdf = false)
        assertTrue(md.contains("# Notes & Highlights — Meditations"))
        assertTrue(md.indexOf("## Chapter 1") < md.indexOf("## Chapter 2"))
        assertTrue(md.contains("**Quote**"))
        assertTrue(md.contains("**Key Idea · #Idea**"))
        assertTrue(md.contains("> Waste no more time arguing."))
        assertTrue(md.contains("Apply daily."))
    }
}
