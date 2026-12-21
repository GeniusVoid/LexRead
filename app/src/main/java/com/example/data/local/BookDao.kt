package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY lastOpenedAt DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books ORDER BY lastOpenedAt DESC")
    suspend fun getAllBooksOnce(): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: Long): BookEntity?

    @Query("SELECT COUNT(*) FROM books")
    suspend fun getBookCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Query(
        """
        UPDATE books
        SET lastChapterIndex = :chapterIndex,
            lastPageIndex = :pageIndex,
            lastScrollOffset = :scrollOffset,
            progressPercent = :progressPercent,
            chapterCount = :chapterCount,
            lastOpenedAt = :lastOpenedAt
        WHERE id = :bookId
        """
    )
    suspend fun updateReadingPosition(
        bookId: Long,
        chapterIndex: Int,
        pageIndex: Int,
        scrollOffset: Int,
        progressPercent: Int,
        chapterCount: Int,
        lastOpenedAt: Long
    )

    @Query("UPDATE books SET lastOpenedAt = :timestamp WHERE id = :bookId")
    suspend fun touchLastOpened(bookId: Long, timestamp: Long)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBookById(bookId: Long)
}
