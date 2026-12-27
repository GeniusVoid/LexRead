package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LineNoteDao {
    @Query("SELECT * FROM line_notes WHERE bookId = :bookId ORDER BY chapterIndex ASC, blockIndex ASC, startOffset ASC, createdAt ASC")
    fun observeNotesForBook(bookId: Long): Flow<List<LineNoteEntity>>

    @Query("SELECT * FROM line_notes ORDER BY updatedAt DESC")
    fun observeAllNotes(): Flow<List<LineNoteEntity>>

    @Query("SELECT * FROM line_notes ORDER BY updatedAt DESC")
    suspend fun getAllNotesOnce(): List<LineNoteEntity>

    @Query("SELECT * FROM line_notes WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): LineNoteEntity?

    @Query("SELECT * FROM line_notes WHERE bookId = :bookId AND chapterIndex = :chapterIndex AND blockIndex = :blockIndex AND startOffset = -1 LIMIT 1")
    suspend fun findNoteAt(bookId: Long, chapterIndex: Int, blockIndex: Int): LineNoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: LineNoteEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(notes: List<LineNoteEntity>)

    @Query("DELETE FROM line_notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long)

    @Query("DELETE FROM line_notes WHERE bookId = :bookId")
    suspend fun deleteNotesForBook(bookId: Long)
}
