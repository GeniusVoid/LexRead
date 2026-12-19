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

    suspend fun saveVocab(entry: VocabEntity): Long {
        return vocabDao.insertVocab(entry)
    }

    suspend fun restoreVocab(entry: VocabEntity): Long {
        return vocabDao.insertVocab(entry)
    }

    suspend fun setMastery(id: Long, masteryLevel: Int) {
        vocabDao.updateMastery(id, masteryLevel)
    }

    suspend fun deleteById(id: Long) {
        vocabDao.deleteById(id)
    }

    suspend fun getAllOnce(): List<VocabEntity> {
        return vocabDao.getAllVocabOnce()
    }
}
