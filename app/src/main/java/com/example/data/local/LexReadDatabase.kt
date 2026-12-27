package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [BookEntity::class, VocabEntity::class, LineNoteEntity::class],
    version = 4,
    exportSchema = false
)
abstract class LexReadDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun vocabDao(): VocabDao
    abstract fun lineNoteDao(): LineNoteDao

    companion object {
        @Volatile
        private var INSTANCE: LexReadDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE vocabulary ADD COLUMN generalMeaning TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS line_notes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        bookId INTEGER NOT NULL,
                        bookTitle TEXT NOT NULL,
                        chapterIndex INTEGER NOT NULL,
                        blockIndex INTEGER NOT NULL,
                        lineSnippet TEXT NOT NULL,
                        noteText TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_line_notes_bookId_chapterIndex_blockIndex ON line_notes (bookId, chapterIndex, blockIndex)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vocabulary ADD COLUMN reviewCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE vocabulary ADD COLUMN lapsesCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE vocabulary ADD COLUMN lastReviewedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE vocabulary ADD COLUMN nextReviewAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE vocabulary ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE vocabulary ADD COLUMN customTag TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE line_notes ADD COLUMN startOffset INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE line_notes ADD COLUMN endOffset INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE line_notes ADD COLUMN highlightColor TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE line_notes ADD COLUMN entryType TEXT NOT NULL DEFAULT 'NOTE'")
                db.execSQL("ALTER TABLE line_notes ADD COLUMN customTag TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE line_notes ADD COLUMN anchorPrefix TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE line_notes ADD COLUMN anchorSuffix TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_line_notes_updatedAt ON line_notes (updatedAt)")
            }
        }

        fun getInstance(context: Context): LexReadDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LexReadDatabase::class.java,
                    "lexread_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
