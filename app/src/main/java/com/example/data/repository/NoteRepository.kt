package com.example.data.repository

import com.example.data.local.LineNoteDao
import com.example.data.local.LineNoteEntity
import kotlinx.coroutines.flow.Flow

class NoteRepository(private val noteDao: LineNoteDao) {
    fun observeNotesForBook(bookId: Long): Flow<List<LineNoteEntity>> =
        noteDao.observeNotesForBook(bookId)

    val allNotes: Flow<List<LineNoteEntity>> = noteDao.observeAllNotes()

    suspend fun getAllOnce(): List<LineNoteEntity> = noteDao.getAllNotesOnce()

    suspend fun findNoteAt(bookId: Long, chapterIndex: Int, blockIndex: Int): LineNoteEntity? =
        noteDao.findNoteAt(bookId, chapterIndex, blockIndex)

    suspend fun saveNote(note: LineNoteEntity): Long = noteDao.upsertNote(note)

    suspend fun deleteById(id: Long) = noteDao.deleteNoteById(id)
}
