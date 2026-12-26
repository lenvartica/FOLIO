package com.example

import android.app.Application
import com.example.data.local.FolioDatabase
import com.example.data.local.FolioPreferences
import com.example.data.repository.FolioRepository
import com.example.engine.DocumentEngineRegistry
import com.example.platform.SafFileService
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class FolioApplication : Application() {
    lateinit var repository: FolioRepository
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        val database = FolioDatabase.getInstance(this)
        val preferences = FolioPreferences(this)
        val registry = DocumentEngineRegistry()
        val safService = SafFileService(this)
        repository = FolioRepository(
            context = this,
            dao = database.folioDao(),
            preferences = preferences,
            engineRegistry = registry,
            safService = safService
        )
    }
}
