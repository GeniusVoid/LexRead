package com.example.data.repository

import com.example.data.local.VocabDao
import com.example.data.local.VocabEntity
import kotlinx.coroutines.flow.Flow

class VocabRepository(private val vocabDao: VocabDao) {
    val allVocab: Flow<List<VocabEntity>> = vocabDao.observeAllVocab()
    val distinctBookTitles: Flow<List<String>> = vocabDao.observeDistinctBookTitles()

    suspend fun findLocalDefinition(normalizedWord: String): VocabEntity? {
        return vocabDao.findByNormalizedWord(normalizedWord.lowercase().trim())
    }

    suspend fun getById(id: Long): VocabEntity? = vocabDao.getById(id)

    suspend fun saveVocab(entry: VocabEntity): Long {
        return vocabDao.insertVocab(entry)
    }

    suspend fun restoreVocab(entry: VocabEntity): Long {
        return vocabDao.insertVocab(entry)
    }

    suspend fun setMastery(id: Long, masteryLevel: Int) {
        val current = vocabDao.getById(id)
        if (current == null) {
            vocabDao.updateMastery(id, masteryLevel)
            return
        }
        recordReviewResult(current, learned = masteryLevel >= 1)
    }

    /**
     * Updates spaced-repetition stats when a user marks a card Mastered or Still Learning.
     * Returns the previous snapshot so the UI can Undo cleanly.
     */
    suspend fun recordReviewResult(entry: VocabEntity, learned: Boolean): VocabEntity {
        val now = System.currentTimeMillis()
        val newMastery: Int
        val newLapses: Int
        val newNextReview: Long
        if (learned) {
            newMastery = (entry.masteryLevel + 1).coerceAtLeast(1)
            newLapses = entry.lapsesCount
            val days = when (newMastery) {
                1 -> 1L
                2 -> 3L
                3 -> 7L
                4 -> 14L
                else -> 30L
            }
            newNextReview = now + days * DAY_MS
        } else {
            newMastery = 0
            newLapses = entry.lapsesCount + 1
            // Surface again quickly so missed words stay at the top of "Due Now"
            newNextReview = now + 10L * MINUTE_MS
        }
        vocabDao.updateReviewStats(
            id = entry.id,
            masteryLevel = newMastery,
            reviewCount = entry.reviewCount + 1,
            lapsesCount = newLapses,
            lastReviewedAt = now,
            nextReviewAt = newNextReview
        )
        return entry
    }

    suspend fun restoreReviewSnapshot(snapshot: VocabEntity) {
        vocabDao.updateReviewStats(
            id = snapshot.id,
            masteryLevel = snapshot.masteryLevel,
            reviewCount = snapshot.reviewCount,
            lapsesCount = snapshot.lapsesCount,
            lastReviewedAt = snapshot.lastReviewedAt,
            nextReviewAt = snapshot.nextReviewAt
        )
    }

    suspend fun setPinned(id: Long, isPinned: Boolean) {
        vocabDao.updatePinned(id, isPinned)
    }

    suspend fun setCustomTag(id: Long, tag: String) {
        vocabDao.updateCustomTag(id, tag.trim())
    }

    suspend fun updateDefinitions(
        id: Long,
        generalMeaning: String,
        contextMeaning: String,
        contextNote: String
    ) {
        vocabDao.updateDefinitions(id, generalMeaning, contextMeaning, contextNote)
    }

    suspend fun deleteById(id: Long) {
        vocabDao.deleteById(id)
    }

    suspend fun getAllOnce(): List<VocabEntity> {
        return vocabDao.getAllVocabOnce()
    }

    companion object {
        private const val MINUTE_MS = 60_000L
        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}
