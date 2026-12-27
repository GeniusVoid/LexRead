package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "line_notes",
    indices = [
        Index(value = ["bookId", "chapterIndex", "blockIndex"], unique = false),
        Index(value = ["updatedAt"], unique = false)
    ]
)
data class LineNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val bookTitle: String,
    val chapterIndex: Int,
    val blockIndex: Int,
    val lineSnippet: String,
    val noteText: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val startOffset: Int = -1,
    val endOffset: Int = -1,
    val highlightColor: String = "",
    val entryType: String = TYPE_NOTE,
    val customTag: String = "",
    val anchorPrefix: String = "",
    val anchorSuffix: String = ""
) {
    val isSpanHighlight: Boolean
        get() = startOffset >= 0 && endOffset > startOffset

    val hasHighlightColor: Boolean
        get() = highlightColor.isNotBlank()

    val hasNoteText: Boolean
        get() = noteText.isNotBlank()

    val isHighlightOnly: Boolean
        get() = (isSpanHighlight || hasHighlightColor) && noteText.isBlank()

    companion object {
        const val TYPE_NOTE = "NOTE"
        const val TYPE_HIGHLIGHT = "HIGHLIGHT"
        const val TYPE_HIGHLIGHT_NOTE = "HIGHLIGHT_NOTE"

        const val COLOR_AMBER = "AMBER"
        const val COLOR_SKY = "SKY"
        const val COLOR_MINT = "MINT"
        const val COLOR_ROSE = "ROSE"

        val ALL_COLORS = listOf(COLOR_AMBER, COLOR_SKY, COLOR_MINT, COLOR_ROSE)
        val QUICK_TAGS = listOf("Idea", "Quote", "Expression", "Question")

        fun colorLabel(key: String): String = when (key.uppercase()) {
            COLOR_AMBER -> "Key Idea"
            COLOR_SKY -> "Quote"
            COLOR_MINT -> "Expression"
            COLOR_ROSE -> "Question"
            else -> "Note"
        }

        fun resolveEntryType(noteText: String, highlightColor: String, startOffset: Int): String {
            val hasNote = noteText.isNotBlank()
            val hasHl = highlightColor.isNotBlank() || startOffset >= 0
            return when {
                hasNote && hasHl -> TYPE_HIGHLIGHT_NOTE
                hasHl -> TYPE_HIGHLIGHT
                else -> TYPE_NOTE
            }
        }
    }
}
