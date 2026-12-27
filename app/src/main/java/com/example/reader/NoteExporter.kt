package com.example.reader

import com.example.data.local.LineNoteEntity

object NoteExporter {
    fun toMarkdown(
        bookTitle: String,
        notes: List<LineNoteEntity>,
        isPdf: Boolean = false
    ): String {
        val unitLabel = if (isPdf) "Page" else "Chapter"
        val sb = StringBuilder()
        sb.append("# Notes & Highlights — ").append(bookTitle).append("\n\n")
        if (notes.isEmpty()) {
            sb.append("_No notes or highlights yet._\n")
            return sb.toString()
        }

        val grouped = notes
            .sortedWith(compareBy({ it.chapterIndex }, { it.blockIndex }, { it.startOffset }, { it.createdAt }))
            .groupBy { it.chapterIndex }

        grouped.forEach { (chapterIdx, chapterNotes) ->
            sb.append("## ").append(unitLabel).append(" ").append(chapterIdx + 1).append("\n\n")
            chapterNotes.forEach { n ->
                val badges = buildList {
                    if (n.highlightColor.isNotBlank()) add(LineNoteEntity.colorLabel(n.highlightColor))
                    if (n.customTag.isNotBlank()) add("#${n.customTag}")
                }
                if (badges.isNotEmpty()) {
                    sb.append("**").append(badges.joinToString(" · ")).append("**\n")
                }
                if (n.lineSnippet.isNotBlank()) {
                    sb.append("> ").append(n.lineSnippet.replace("\n", "\n> ")).append("\n\n")
                }
                if (n.noteText.isNotBlank()) {
                    sb.append(n.noteText).append("\n\n")
                }
                sb.append("---\n\n")
            }
        }
        return sb.toString().trimEnd() + "\n"
    }
}
