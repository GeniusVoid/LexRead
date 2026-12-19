package com.example.reader

import com.example.data.local.VocabEntity
import org.json.JSONArray
import org.json.JSONObject

object VocabExporter {

    fun toCsv(items: List<VocabEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("Word,PartOfSpeech,EnglishMeaning,HindiMeaning,SourceSentence,BookTitle")
        items.forEach { item ->
            sb.append(csvEscape(item.word)).append(',')
            sb.append(csvEscape(item.partOfSpeech)).append(',')
            sb.append(csvEscape(item.englishMeaning)).append(',')
            sb.append(csvEscape(item.hindiMeaning)).append(',')
            sb.append(csvEscape(item.sourceSentence)).append(',')
            sb.appendLine(csvEscape(item.bookTitle))
        }
        return sb.toString()
    }

    fun toJson(items: List<VocabEntity>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("word", item.word)
                put("partOfSpeech", item.partOfSpeech)
                put("englishMeaning", item.englishMeaning)
                put("hindiMeaning", item.hindiMeaning)
                put("contextNote", item.contextNote)
                put("sourceSentence", item.sourceSentence)
                put("bookTitle", item.bookTitle)
                put("masteryLevel", item.masteryLevel)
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
            val hindiPart = if (item.hindiMeaning.isNotBlank()) "<br>${item.hindiMeaning}" else ""
            val bookPart = if (item.bookTitle.isNotBlank()) "<br><small><i>${item.bookTitle}</i></small>" else ""
            val back = cleanTsv("<i>${item.partOfSpeech}</i> — ${item.englishMeaning}$hindiPart$bookPart")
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
