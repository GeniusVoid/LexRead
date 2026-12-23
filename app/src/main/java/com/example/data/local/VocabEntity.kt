package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "vocabulary",
    indices = [Index(value = ["normalizedWord"], unique = false)]
)
data class VocabEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val word: String,
    val normalizedWord: String,
    val partOfSpeech: String,
    val englishMeaning: String, // Contextual meaning (backward compatible with v1)
    val generalMeaning: String = "", // Standalone dictionary meaning
    val hindiMeaning: String = "",
    val contextNote: String = "",
    val sourceSentence: String,
    val bookTitle: String,
    val createdAt: Long = System.currentTimeMillis(),
    val masteryLevel: Int = 0, // 0 = Still Learning, 1+ = Mastered (higher = stronger streak)
    val reviewCount: Int = 0,
    val lapsesCount: Int = 0,
    val lastReviewedAt: Long = 0L,
    val nextReviewAt: Long = 0L,
    val isPinned: Boolean = false,
    val customTag: String = ""
) {
    /**
     * Computed smart status label for auto-tagging inside the Vault and Practice filters.
     */
    fun isDueForReview(now: Long = System.currentTimeMillis()): Boolean {
        return nextReviewAt > 0L && nextReviewAt <= now
    }

    val isNew: Boolean
        get() = masteryLevel == 0 && reviewCount == 0

    val isStruggling: Boolean
        get() = masteryLevel == 0 && lapsesCount >= 2

    val autoStatusLabel: String
        get() = when {
            isStruggling -> "STRUGGLING"
            masteryLevel >= 1 && isDueForReview() -> "DUE"
            masteryLevel >= 1 -> "MASTERED"
            isNew -> "NOT LEARNED"
            else -> "LEARNING"
        }

    /**
     * General meaning for Fill-in-the-Blank recall prompts (never uses context meaning when general exists).
     */
    val displayGeneralMeaning: String
        get() = generalMeaning.trim()
}
