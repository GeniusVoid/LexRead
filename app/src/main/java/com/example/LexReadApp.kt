package com.example

import android.app.Application
import com.example.data.local.LexReadDatabase
import com.example.data.local.PreferencesManager
import com.example.data.remote.GroqApiClient
import com.example.data.repository.BookRepository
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
    lateinit var groqClient: GroqApiClient
        private set
    lateinit var fontManager: FontManager
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        database = LexReadDatabase.getInstance(this)
        preferences = PreferencesManager(this)
        bookRepository = BookRepository(this, database.bookDao(), preferences)
        vocabRepository = VocabRepository(database.vocabDao())
        groqClient = GroqApiClient()
        fontManager = FontManager(this)
    }
}
