package com.example.data.repository

import com.example.data.local.LineNoteDao
import com.example.data.local.LineNoteEntity
import kotlinx.coroutines.flow.Flow

class NoteRepository(private val noteDao: LineNoteDao) {
    fun observeNotesForBook(bookId: Long): Flow<List<LineNoteEntity>> =
        noteDao.observeNotesForBook(bookId)

    val allNotes: Flow<List<LineNoteEntity>> = noteDao.observeAllNotes()

    suspend fun getAllOnce(): List<LineNoteEntity> = noteDao.getAllNotesOnce()

    suspend fun findById(id: Long): LineNoteEntity? = noteDao.findById(id)

    suspend fun findNoteAt(bookId: Long, chapterIndex: Int, blockIndex: Int): LineNoteEntity? =
        noteDao.findNoteAt(bookId, chapterIndex, blockIndex)

    suspend fun saveNote(note: LineNoteEntity): Long = noteDao.upsertNote(note)

    suspend fun saveAll(notes: List<LineNoteEntity>) {
        if (notes.isNotEmpty()) {
            noteDao.upsertAll(notes)
        }
    }

    suspend fun deleteById(id: Long) = noteDao.deleteNoteById(id)

    suspend fun deleteNotesForBook(bookId: Long) = noteDao.deleteNotesForBook(bookId)
}
