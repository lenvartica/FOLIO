package com.example.engine.modules

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.engine.DocumentContent
import com.example.engine.DocumentFormat
import com.example.engine.DocumentIntelligence
import com.example.engine.DocumentMetadata
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSession
import com.example.engine.DocumentSource
import com.example.engine.OutlineItem
import com.example.engine.SearchHit
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

class PdfEngine : DocumentRendererModule {
    override fun supports(format: DocumentFormat): Boolean = format == DocumentFormat.PDF

    override suspend fun open(
        context: Context,
        source: DocumentSource,
        password: String?
    ): DocumentOpenResult = withContext(Dispatchers.IO) {
        val rawTempFile = EngineIoUtils.copyToTempFile(context, source, "pdf")
            ?: return@withContext DocumentOpenResult.Error("Unable to open PDF stream from storage.")

        var pdDocument: PDDocument? = null
        var decryptedTempFile: File? = null
        var pfd: ParcelFileDescriptor? = null
        var pdfRenderer: PdfRenderer? = null

        try {
            val checksum = sha256File(rawTempFile)
            pdDocument = try {
                if (password.isNullOrEmpty()) {
                    PDDocument.load(rawTempFile)
                } else {
                    PDDocument.load(rawTempFile, password)
                }
            } catch (e: InvalidPasswordException) {
                rawTempFile.delete()
                val msg = if (password.isNullOrEmpty()) {
                    "This PDF is encrypted. Enter the document password to unlock."
                } else {
                    "Incorrect password. Please try again."
                }
                return@withContext DocumentOpenResult.PasswordRequired(msg)
            }

            val wasEncrypted = pdDocument.isEncrypted
            val info = pdDocument.documentInformation
            val signatures = runCatching { pdDocument.signatureDictionaries }.getOrDefault(emptyList())
            val pageCount = pdDocument.numberOfPages.coerceAtLeast(1)

            // Detect embedded fonts & health
            val fontNames = mutableSetOf<String>()
            var imageCount = 0
            for (pIdx in 0 until minOf(pageCount, 30)) {
                runCatching {
                    val res = pdDocument.getPage(pIdx).resources
                    res?.fontNames?.forEach { fn ->
                        val font = res.getFont(fn)
                        font?.name?.takeIf { it.isNotBlank() }?.let { fontNames.add(it) }
                    }
                    res?.xObjectNames?.forEach { xn ->
                        if (res.isImageXObject(xn)) imageCount++
                    }
                }
            }

            val outline = mutableListOf<OutlineItem>()
            runCatching {
                val root = pdDocument.documentCatalog.documentOutline?.firstChild
                collectOutlineItems(pdDocument, root, 0, outline)
            }

            val pageTexts = MutableList(pageCount) { "" }
            val maxImmediatePages = minOf(pageCount, 250)
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            for (i in 1..maxImmediatePages) {
                runCatching {
                    stripper.startPage = i
                    stripper.endPage = i
                    pageTexts[i - 1] = stripper.getText(pdDocument).trim()
                }
            }

            val isScannedHint = pageTexts.take(minOf(5, pageCount)).all { it.isBlank() }
            val warnings = buildList {
                if (isScannedHint) add("No embedded text layer detected — scanned/image PDF (use AI OCR to extract text).")
                if (wasEncrypted) add("Original PDF is encrypted; unlocked locally in memory.")
                if (signatures.isNotEmpty()) add("${signatures.size} digital signature(s) present (read-only preserved).")
            }

            val renderFile = if (wasEncrypted) {
                val decFile = File(rawTempFile.parentFile, "dec_${rawTempFile.name}")
                pdDocument.isAllSecurityToBeRemoved = true
                pdDocument.save(decFile)
                decryptedTempFile = decFile
                decFile
            } else {
                rawTempFile
            }

            val pdfVersion = pdDocument.version.toString()
            val stats = DocumentIntelligence.computeStats(
                text = pageTexts.joinToString("\n"),
                pageCount = pageCount,
                imageCount = imageCount,
                embeddedFonts = fontNames.toList(),
                checksum = checksum,
                warnings = warnings
            )

            pdDocument.close()
            pdDocument = null

            pfd = ParcelFileDescriptor.open(renderFile, ParcelFileDescriptor.MODE_READ_ONLY)
            pdfRenderer = PdfRenderer(pfd)
            val rendererMutex = Mutex()
            val actualPageCount = pdfRenderer.pageCount.coerceAtLeast(1)

            val metadata = DocumentMetadata(
                title = info?.title?.takeIf { it.isNotBlank() },
                author = info?.author?.takeIf { it.isNotBlank() },
                subject = info?.subject?.takeIf { it.isNotBlank() },
                creator = info?.creator?.takeIf { it.isNotBlank() },
                producer = info?.producer?.takeIf { it.isNotBlank() },
                pageCount = actualPageCount,
                isEncrypted = wasEncrypted,
                hasDigitalSignature = signatures.isNotEmpty(),
                stats = stats.copy(pageCount = actualPageCount),
                extraAttributes = buildMap {
                    put("PDF Version", pdfVersion)
                    put("SHA-256", checksum.take(16) + "…")
                    if (fontNames.isNotEmpty()) put("Fonts", fontNames.take(6).joinToString(", "))
                    if (signatures.isNotEmpty()) put("Digital Signatures", "${signatures.size} present (preserved)")
                    if (isScannedHint) put("Document Type", "Scanned / Image-based PDF")
                }
            )

            val content = DocumentContent.PdfContent(
                pageCount = actualPageCount,
                pageTexts = pageTexts,
                outline = outline,
                tempPdfPath = renderFile.absolutePath,
                isScannedLikely = isScannedHint,
                embeddedFonts = fontNames.toList(),
                renderPage = { pageIndex, widthPx, rotationDegrees ->
                    withContext(Dispatchers.IO) {
                        rendererMutex.withLock {
                            if (pageIndex !in 0 until pdfRenderer.pageCount) return@withLock null
                            pdfRenderer.openPage(pageIndex).use { page ->
                                val targetW = widthPx.coerceIn(200, 2600)
                                val scale = targetW.toFloat() / page.width.coerceAtLeast(1).toFloat()
                                val targetH = (page.height * scale).toInt().coerceIn(200, 3800)
                                val rawBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                                Canvas(rawBitmap).drawColor(Color.WHITE)
                                page.render(rawBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                val normRot = ((rotationDegrees % 360) + 360) % 360
                                if (normRot == 0) {
                                    rawBitmap
                                } else {
                                    val matrix = Matrix().apply { postRotate(normRot.toFloat()) }
                                    val rotated = Bitmap.createBitmap(
                                        rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true
                                    )
                                    rawBitmap.recycle()
                                    rotated
                                }
                            }
                        }
                    }
                }
            )

            val session = DocumentSession(
                source = source,
                metadata = metadata,
                content = content,
                searchProvider = { query ->
                    val hits = mutableListOf<SearchHit>()
                    pageTexts.forEachIndexed { idx, txt ->
                        var searchFrom = 0
                        var count = 0
                        var firstPos = -1
                        while (true) {
                            val pos = txt.indexOf(query, searchFrom, ignoreCase = true)
                            if (pos < 0) break
                            if (firstPos < 0) firstPos = pos
                            count++
                            searchFrom = pos + query.length
                        }
                        if (count > 0) {
                            val start = (firstPos - 36).coerceAtLeast(0)
                            val end = (firstPos + query.length + 64).coerceAtMost(txt.length)
                            val snippet = txt.substring(start, end).replace('\n', ' ').trim()
                            hits.add(
                                SearchHit(
                                    sectionIndex = idx,
                                    sectionLabel = "Page ${idx + 1} ($count)",
                                    snippet = snippet,
                                    matchCount = count
                                )
                            )
                        }
                    }
                    hits
                },
                onClose = {
                    runCatching { pdfRenderer.close() }
                    runCatching { pfd.close() }
                    runCatching { rawTempFile.delete() }
                    runCatching { decryptedTempFile?.delete() }
                }
            )
            DocumentOpenResult.Success(session)
        } catch (t: Throwable) {
            runCatching { pdDocument?.close() }
            runCatching { pdfRenderer?.close() }
            runCatching { pfd?.close() }
            runCatching { rawTempFile.delete() }
            runCatching { decryptedTempFile?.delete() }
            DocumentOpenResult.Error("Failed to render PDF: ${t.message ?: "Unknown PDF error"}")
        }
    }

    private fun collectOutlineItems(
        doc: PDDocument,
        item: PDOutlineItem?,
        level: Int,
        out: MutableList<OutlineItem>
    ) {
        var current = item
        var guard = 0
        while (current != null && guard < 250) {
            guard++
            val title = current.title?.trim().orEmpty()
            if (title.isNotEmpty()) {
                val destPage = runCatching { current.findDestinationPage(doc) }.getOrNull()
                val idx = if (destPage != null) {
                    doc.pages.indexOf(destPage).coerceAtLeast(0)
                } else 0
                out.add(OutlineItem(title = title, targetIndex = idx, level = level))
            }
            if (level < 3) {
                collectOutlineItems(doc, current.firstChild, level + 1, out)
            }
            current = current.nextSibling
        }
    }

    private fun sha256File(file: File): String = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16384)
            var n = input.read(buf)
            while (n != -1) {
                digest.update(buf, 0, n)
                n = input.read(buf)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")
}
