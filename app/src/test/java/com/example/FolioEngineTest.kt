package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BookmarkEntity
import com.example.data.local.DocumentRecordEntity
import com.example.data.local.FolioDatabase
import com.example.engine.DocumentContent
import com.example.engine.DocumentEngineRegistry
import com.example.engine.DocumentFormat
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSource
import com.example.engine.FormatDetector
import com.example.engine.modules.ArchiveEngine
import com.example.engine.modules.HtmlContentParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FolioEngineTest {

    private fun sampleSource(context: Context, fileName: String): DocumentSource {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val fmt = DocumentFormat.fromExtension(ext) ?: DocumentFormat.UNKNOWN
        return DocumentSource(
            id = "test_$fileName",
            uri = Uri.parse("file:///android_asset/samples/$fileName"),
            displayName = fileName,
            extension = ext,
            mimeType = fmt.mimeTypes.firstOrNull() ?: "application/octet-stream",
            sizeBytes = 1024L,
            lastModified = 0L,
            format = fmt,
            isSampleAsset = true,
            sampleAssetName = fileName
        )
    }

    @Test
    fun `format detector identifies magic bytes accurately even with wrong extension`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdfBytes = context.assets.open("samples/Folio_Welcome_Guide.pdf").use { it.readBytes() }
        val detected = FormatDetector.detectByBytes(pdfBytes, "renamed_file.bin")
        assertEquals(DocumentFormat.PDF, detected)

        val docxBytes = context.assets.open("samples/Project_Brief.docx").use { it.readBytes() }
        assertEquals(DocumentFormat.DOCX, FormatDetector.detectByBytes(docxBytes, "mystery.zip"))

        val xlsxBytes = context.assets.open("samples/Quarterly_Budget.xlsx").use { it.readBytes() }
        assertEquals(DocumentFormat.XLSX, FormatDetector.detectByBytes(xlsxBytes, "sheet.dat"))
    }

    @Test
    fun `archive engine blocks path traversal`() {
        val engine = ArchiveEngine()
        assertNull(engine.sanitizeArchivePath("../../etc/passwd"))
        assertNull(engine.sanitizeArchivePath("docs/../../../secret.txt"))
        assertEquals("docs/readme.md", engine.sanitizeArchivePath("/docs/readme.md"))
    }

    @Test
    fun `html parser strips scripts and event handlers`() {
        val malicious = "<p onclick=\"alert(1)\">Safe</p><script>evil()</script><a href=\"javascript:void(0)\">Link</a>"
        val clean = HtmlContentParser.sanitizeHtml(malicious)
        assertTrue(!clean.contains("<script", ignoreCase = true))
        assertTrue(!clean.contains("onclick", ignoreCase = true))
        assertTrue(!clean.contains("javascript:", ignoreCase = true))
    }

    @Test
    fun `engines parse bundled DOCX XLSX PPTX EPUB MD CSV JSON ZIP samples`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val registry = DocumentEngineRegistry()

        // DOCX
        val docxRes = registry.openDocument(context, sampleSource(context, "Project_Brief.docx"))
        assertTrue(docxRes is DocumentOpenResult.Success)
        val docxContent = (docxRes as DocumentOpenResult.Success).session.content as DocumentContent.RichDocumentContent
        assertTrue(docxContent.rawPlainText.contains("Decan Konnect"))
        assertTrue(docxRes.session.search("WordEngine").isNotEmpty())
        docxRes.session.close()

        // XLSX
        val xlsxRes = registry.openDocument(context, sampleSource(context, "Quarterly_Budget.xlsx"))
        assertTrue(xlsxRes is DocumentOpenResult.Success)
        val xlsxContent = (xlsxRes as DocumentOpenResult.Success).session.content as DocumentContent.SpreadsheetContent
        assertEquals(2, xlsxContent.sheets.size)
        assertEquals("70000", xlsxContent.sheets[0].rows[3][1].displayValue)
        assertEquals("=SUM(B2:B3)", xlsxContent.sheets[0].rows[3][1].formula)
        xlsxRes.session.close()

        // PPTX
        val pptxRes = registry.openDocument(context, sampleSource(context, "Product_Launch.pptx"))
        assertTrue(pptxRes is DocumentOpenResult.Success)
        val pptxContent = (pptxRes as DocumentOpenResult.Success).session.content as DocumentContent.PresentationContent
        assertEquals(2, pptxContent.slides.size)
        pptxRes.session.close()

        // EPUB
        val epubRes = registry.openDocument(context, sampleSource(context, "Field_Notes.epub"))
        assertTrue(epubRes is DocumentOpenResult.Success)
        val epubContent = (epubRes as DocumentOpenResult.Success).session.content as DocumentContent.EbookContent
        assertEquals(2, epubContent.chapters.size)
        assertTrue(epubRes.session.search("Graphite Dark").isNotEmpty())
        epubRes.session.close()

        // Markdown
        val mdRes = registry.openDocument(context, sampleSource(context, "Architecture_Notes.md"))
        assertTrue(mdRes is DocumentOpenResult.Success)
        val mdContent = (mdRes as DocumentOpenResult.Success).session.content as DocumentContent.TextCodeContent
        assertTrue(mdContent.isMarkdown)
        assertTrue(mdContent.outline.isNotEmpty())
        mdRes.session.close()

        // ZIP
        val zipRes = registry.openDocument(context, sampleSource(context, "Sample_Bundle.zip"))
        assertTrue(zipRes is DocumentOpenResult.Success)
        val zipContent = (zipRes as DocumentOpenResult.Success).session.content as DocumentContent.ArchiveContent
        assertEquals(3, zipContent.entries.size)
        val extracted = zipContent.extractEntryBytes("config/Config_Manifest.json")
        assertTrue(extracted != null && String(extracted).contains("Decan Konnect"))
        zipRes.session.close()
    }

    @Test
    fun `room database persists documents favorites and bookmarks`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, FolioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.folioDao()

        val doc = DocumentRecordEntity(
            id = "doc_1",
            uriString = "content://test/1",
            displayName = "Report.pdf",
            extension = "pdf",
            mimeType = "application/pdf",
            formatId = "pdf",
            category = "PDF",
            sizeBytes = 2048L,
            lastModified = 100L,
            lastOpenedAt = 200L,
            addedAt = 100L
        )
        dao.upsertDocument(doc)
        dao.setFavorite("doc_1", true)
        val favs = dao.observeFavoriteDocuments().first()
        assertEquals(1, favs.size)

        dao.insertBookmark(BookmarkEntity(documentId = "doc_1", documentName = "Report.pdf", pageIndex = 4, label = "Key Chart"))
        val bms = dao.observeAllBookmarks().first()
        assertEquals(1, bms.size)
        assertEquals(4, bms[0].pageIndex)

        // Room v2: Folders & Annotations
        dao.insertFolder(com.example.data.local.FolderEntity(name = "Invoices"))
        val folders = dao.observeAllFolders().first()
        assertEquals(1, folders.size)
        assertEquals("Invoices", folders[0].name)

        dao.moveDocumentToFolder("doc_1", "Invoices")
        dao.renameDocument("doc_1", "Annual_Report.pdf")
        val updated = dao.getDocumentById("doc_1")
        assertEquals("Invoices", updated?.folderName)
        assertEquals("Annual_Report.pdf", updated?.displayName)

        val annId = dao.insertAnnotation(
            com.example.data.local.AnnotationEntity(
                documentId = "doc_1",
                pageIndex = 0,
                type = "HIGHLIGHT",
                colorHex = "#FDE047",
                xFrac = 0.1f,
                yFrac = 0.2f,
                wFrac = 0.5f,
                hFrac = 0.05f
            )
        )
        val anns = dao.observeAnnotationsForDocument("doc_1").first()
        assertEquals(1, anns.size)
        assertEquals(annId, anns[0].id)
        db.close()
    }

    @Test
    fun `htmlToRichBlocks parses nested tables lists and numeric entities`() {
        val html = """
            <h1>Heading &amp; Title &#x2014; Part 1</h1>
            <p>Read <b>bold <i>and italic</i></b> text &#38; more.</p>
            <ul><li>First item</li><li>Second item</li></ul>
            <table><tr><th>Item</th><th>Qty</th></tr><tr><td>Apples</td><td>12</td></tr></table>
        """.trimIndent()
        val blocks = HtmlContentParser.htmlToRichBlocks(html)
        assertTrue(blocks.any { it is com.example.engine.RichBlock.Heading && it.plainText.contains("—") })
        assertTrue(blocks.any { it is com.example.engine.RichBlock.BulletList && it.items.size == 2 })
        val table = blocks.filterIsInstance<com.example.engine.RichBlock.TableBlock>().firstOrNull()
        assertTrue(table != null && table.rows.size == 2 && table.rows[1][0] == "Apples")
    }

    @Test
    fun `document intelligence computes word count reading time and language`() {
        val englishSample = "The quick brown fox jumps over the lazy dog and the document is clear for reading in the app."
        val statsEn = com.example.engine.DocumentIntelligence.computeStats(englishSample, pageCount = 2)
        assertEquals(19, statsEn.wordCount)
        assertEquals("English", statsEn.detectedLanguage)
        assertEquals(2, statsEn.pageCount)

        val swahiliSample = "Hii ni hati ya majaribio kwa ajili ya kusoma katika programu ya Folio na kufurahia."
        val statsSw = com.example.engine.DocumentIntelligence.computeStats(swahiliSample, pageCount = 1)
        assertEquals("Swahili", statsSw.detectedLanguage)
    }

    @Test
    fun `spreadsheet engine auto-detects semicolon delimiter in CSV`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = java.io.File(context.cacheDir, "semicolon_test.csv")
        tempFile.writeText("Name;City;Amount\nAmina;Nairobi;1250\nKamau;Mombasa;980\n")
        val source = DocumentSource(
            id = "csv_semi",
            uri = Uri.fromFile(tempFile),
            displayName = "semicolon_test.csv",
            extension = "csv",
            mimeType = "text/csv",
            sizeBytes = tempFile.length(),
            lastModified = tempFile.lastModified(),
            format = DocumentFormat.CSV
        )
        val res = DocumentEngineRegistry().openDocument(context, source)
        assertTrue(res is DocumentOpenResult.Success)
        val sheet = ((res as DocumentOpenResult.Success).session.content as DocumentContent.SpreadsheetContent).sheets.first()
        assertEquals("Name", sheet.rows[0][0].displayValue)
        assertEquals("Nairobi", sheet.rows[1][1].displayValue)
        assertEquals("980", sheet.rows[2][2].displayValue)
        res.session.close()
        tempFile.delete()
    }

    @Test
    fun `text and code engine pretty-prints xml and generates highlighted lines`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempFile = java.io.File(context.cacheDir, "sample_config.xml")
        tempFile.writeText("<config><app name=\"Folio\">Universal</app><version>2</version></config>")
        val source = DocumentSource(
            id = "xml_test",
            uri = Uri.fromFile(tempFile),
            displayName = "sample_config.xml",
            extension = "xml",
            mimeType = "application/xml",
            sizeBytes = tempFile.length(),
            lastModified = tempFile.lastModified(),
            format = DocumentFormat.XML
        )
        val res = DocumentEngineRegistry().openDocument(context, source)
        assertTrue(res is DocumentOpenResult.Success)
        val content = (res as DocumentOpenResult.Success).session.content as DocumentContent.TextCodeContent
        assertTrue(content.lines.size >= 3)
        assertEquals(content.lines.size, content.highlightedLines.size)
        res.session.close()
        tempFile.delete()
    }

    @Test
    fun `pdf tools engine converts plain text document to valid PDF bytes`() = runTest {
        val pdfBytes = com.example.engine.PdfToolsEngine.textDocumentToPdf(
            title = "Folio Export Test",
            bodyText = "Line one of the exported document.\nLine two verifies PDF generation works offline."
        )
        assertTrue(pdfBytes.size > 100)
        val header = String(pdfBytes.copyOfRange(0, 5), Charsets.US_ASCII)
        assertEquals("%PDF-", header)
    }
}

