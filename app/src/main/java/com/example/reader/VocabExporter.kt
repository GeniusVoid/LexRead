package com.example.reader

import com.example.data.local.VocabEntity
import org.json.JSONArray
import org.json.JSONObject

object VocabExporter {

    fun toCsv(items: List<VocabEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("Word,PartOfSpeech,GeneralMeaning,ContextMeaning,HindiMeaning,ContextNote,SourceSentence,BookTitle,Status,CustomTag,Reviews,Lapses,Pinned")
        items.forEach { item ->
            sb.append(csvEscape(item.word)).append(',')
            sb.append(csvEscape(item.partOfSpeech)).append(',')
            sb.append(csvEscape(item.generalMeaning.ifBlank { item.englishMeaning })).append(',')
            sb.append(csvEscape(item.englishMeaning)).append(',')
            sb.append(csvEscape(item.hindiMeaning)).append(',')
            sb.append(csvEscape(item.contextNote)).append(',')
            sb.append(csvEscape(item.sourceSentence)).append(',')
            sb.append(csvEscape(item.bookTitle)).append(',')
            sb.append(csvEscape(item.autoStatusLabel)).append(',')
            sb.append(csvEscape(item.customTag)).append(',')
            sb.append(item.reviewCount).append(',')
            sb.append(item.lapsesCount).append(',')
            sb.appendLine(if (item.isPinned) "true" else "false")
        }
        return sb.toString()
    }

    fun toJson(items: List<VocabEntity>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("word", item.word)
                put("partOfSpeech", item.partOfSpeech)
                put("generalMeaning", item.generalMeaning)
                put("englishMeaning", item.englishMeaning)
                put("hindiMeaning", item.hindiMeaning)
                put("contextNote", item.contextNote)
                put("sourceSentence", item.sourceSentence)
                put("bookTitle", item.bookTitle)
                put("masteryLevel", item.masteryLevel)
                put("reviewCount", item.reviewCount)
                put("lapsesCount", item.lapsesCount)
                put("lastReviewedAt", item.lastReviewedAt)
                put("nextReviewAt", item.nextReviewAt)
                put("isPinned", item.isPinned)
                put("customTag", item.customTag)
                put("createdAt", item.createdAt)
            })
        }
        return array.toString(2)
    }

    fun toAnkiTsv(items: List<VocabEntity>): String {
        val sb = StringBuilder()
        items.forEach { item ->
            val frontSentence = item.sourceSentence.replace(
                Regex("\\b${Regex.escape(item.word)}\\b", RegexOption.IGNORE_CASE),
                "<b>${item.word}</b>"
            )
            val front = cleanTsv("<b>${item.word}</b><br><small>$frontSentence</small>")
            val generalPart = if (item.generalMeaning.isNotBlank() && item.generalMeaning != item.englishMeaning) {
                "<b>General:</b> ${item.generalMeaning}<br>"
            } else ""
            val contextPart = "<b>Context:</b> ${item.englishMeaning}"
            val hindiPart = if (item.hindiMeaning.isNotBlank()) "<br>${item.hindiMeaning}" else ""
            val bookPart = if (item.bookTitle.isNotBlank()) "<br><small><i>${item.bookTitle}</i></small>" else ""
            val back = cleanTsv("<i>${item.partOfSpeech}</i><br>$generalPart$contextPart$hindiPart$bookPart")
            sb.append(front).append('\t').appendLine(back)
        }
        return sb.toString()
    }

    private fun csvEscape(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    private fun cleanTsv(value: String): String {
        return value.replace('\t', ' ').replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').trim()
    }
}
