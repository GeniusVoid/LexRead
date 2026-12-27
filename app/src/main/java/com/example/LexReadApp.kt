package com.example

import android.app.Application
import com.example.data.backup.BackupFolderManager
import com.example.data.local.LexReadDatabase
import com.example.data.local.PreferencesManager
import com.example.data.remote.GroqApiClient
import com.example.data.repository.BookRepository
import com.example.data.repository.NoteRepository
import com.example.data.repository.VocabRepository
import com.example.reader.FontManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class LexReadApp : Application() {

    lateinit var database: LexReadDatabase
        private set
    lateinit var preferences: PreferencesManager
        private set
    lateinit var bookRepository: BookRepository
        private set
    lateinit var vocabRepository: VocabRepository
        private set
    lateinit var noteRepository: NoteRepository
        private set
    lateinit var backupManager: BackupFolderManager
        private set
    lateinit var groqClient: GroqApiClient
        private set
    lateinit var fontManager: FontManager
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        database = LexReadDatabase.getInstance(this)
        preferences = PreferencesManager(this)
        bookRepository = BookRepository(this, database.bookDao(), preferences, database.lineNoteDao())
        vocabRepository = VocabRepository(database.vocabDao())
        noteRepository = NoteRepository(database.lineNoteDao())
        backupManager = BackupFolderManager(
            context = this,
            preferences = preferences,
            bookRepository = bookRepository,
            vocabRepository = vocabRepository,
            noteRepository = noteRepository
        )
        groqClient = GroqApiClient()
        fontManager = FontManager(this)
    }
}
