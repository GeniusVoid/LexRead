package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [BookEntity::class, VocabEntity::class],
    version = 1,
    exportSchema = false
)
abstract class LexReadDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun vocabDao(): VocabDao

    companion object {
        @Volatile
        private var INSTANCE: LexReadDatabase? = null

        fun getInstance(context: Context): LexReadDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LexReadDatabase::class.java,
                    "lexread_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
