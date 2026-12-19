package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VocabDao {
    @Query("SELECT * FROM vocabulary ORDER BY createdAt DESC")
    fun observeAllVocab(): Flow<List<VocabEntity>>

    @Query("SELECT DISTINCT bookTitle FROM vocabulary ORDER BY bookTitle ASC")
    fun observeDistinctBookTitles(): Flow<List<String>>

    @Query("SELECT * FROM vocabulary WHERE normalizedWord = :normalizedWord ORDER BY createdAt DESC LIMIT 1")
    suspend fun findByNormalizedWord(normalizedWord: String): VocabEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVocab(entry: VocabEntity): Long

    @Query("UPDATE vocabulary SET masteryLevel = :masteryLevel WHERE id = :id")
    suspend fun updateMastery(id: Long, masteryLevel: Int)

    @Query("DELETE FROM vocabulary WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM vocabulary ORDER BY createdAt DESC")
    suspend fun getAllVocabOnce(): List<VocabEntity>
}
