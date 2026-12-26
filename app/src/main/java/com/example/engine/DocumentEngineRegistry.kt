package com.example.engine

import android.content.Context
import com.example.engine.modules.ArchiveEngine
import com.example.engine.modules.DocumentRendererModule
import com.example.engine.modules.EbookEngine
import com.example.engine.modules.ImageEngine
import com.example.engine.modules.PdfEngine
import com.example.engine.modules.PresentationEngine
import com.example.engine.modules.ProprietaryEngine
import com.example.engine.modules.SpreadsheetEngine
import com.example.engine.modules.TextAndCodeEngine
import com.example.engine.modules.WordEngine

class DocumentEngineRegistry {
    private val modules: List<DocumentRendererModule> = listOf(
        PdfEngine(),
        WordEngine(),
        SpreadsheetEngine(),
        PresentationEngine(),
        EbookEngine(),
        TextAndCodeEngine(),
        ImageEngine(),
        ArchiveEngine(),
        ProprietaryEngine()
    )

    fun moduleFor(format: DocumentFormat): DocumentRendererModule {
        return modules.firstOrNull { it.supports(format) } ?: modules.last()
    }

    suspend fun openDocument(
        context: Context,
        source: DocumentSource,
        password: String? = null
    ): DocumentOpenResult {
        return moduleFor(source.format).open(context, source, password)
    }
}
