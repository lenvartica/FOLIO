package com.example.platform

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.engine.DocumentContent
import com.example.engine.DocumentFormat
import com.example.engine.DocumentSession
import com.example.engine.DocumentSource
import com.example.engine.FormatDetector
import com.example.engine.modules.EngineIoUtils
import com.example.engine.modules.HtmlContentParser
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class SafFileService(private val context: Context) {

    fun ingestUri(uri: Uri, persistPermission: Boolean = true): DocumentSource {
        if (persistPermission && uri.scheme == "content") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        val detected = FormatDetector.detectFromUri(context.contentResolver, uri)
        val stableId = sha256Short(uri.toString())
        return DocumentSource(
            id = stableId,
            uri = uri,
            displayName = detected.displayName,
            extension = detected.extension,
            mimeType = detected.mimeType,
            sizeBytes = detected.sizeBytes,
            lastModified = System.currentTimeMillis(),
            format = detected.format,
            isSampleAsset = false,
            sampleAssetName = null
        )
    }

    fun prepareShareUri(source: DocumentSource): Uri? {
        if (!source.isSampleAsset && source.uri.scheme == "content") {
            return source.uri
        }
        val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }
        val safeName = source.displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val destFile = File(sharedDir, safeName)
        val ok = runCatching {
            EngineIoUtils.openSourceStream(context, source)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            } != null
        }.getOrDefault(false)
        if (!ok) return null
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
    }

    fun shareDocument(source: DocumentSource): Boolean {
        val shareUri = prepareShareUri(source) ?: return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = source.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, source.displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Share ${source.displayName}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun openInExternalApp(source: DocumentSource): Boolean {
        val targetUri = prepareShareUri(source) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(targetUri, source.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Open ${source.displayName} with").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun openWebsite(url: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun writeBytesToSafUri(uri: Uri, bytes: ByteArray): Boolean {
        return runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            } != null
        }.getOrDefault(false)
    }

    fun createTempArchiveChildSource(entryName: String, bytes: ByteArray): DocumentSource {
        val sharedDir = File(context.cacheDir, "shared/archive_items").apply { mkdirs() }
        val safeName = entryName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        val outFile = File(sharedDir, safeName)
        outFile.writeBytes(bytes)
        val fileUri = Uri.fromFile(outFile)
        val format = FormatDetector.detectByBytes(bytes, safeName)
        val ext = safeName.substringAfterLast('.', "").lowercase()
        return DocumentSource(
            id = sha256Short("archive_child_${outFile.absolutePath}_${bytes.size}"),
            uri = fileUri,
            displayName = safeName,
            extension = ext,
            mimeType = format.mimeTypes.firstOrNull() ?: "application/octet-stream",
            sizeBytes = bytes.size.toLong(),
            lastModified = System.currentTimeMillis(),
            format = format
        )
    }

    fun printSession(activityContext: Context, session: DocumentSession): Boolean {
        val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val jobName = "Folio - ${session.source.displayName}"

        val adapter = when (session.source.format) {
            DocumentFormat.PDF -> PdfStreamPrintAdapter(activityContext, session.source)
            else -> TextSummaryPrintAdapter(session)
        }
        return runCatching {
            printManager.print(jobName, adapter, PrintAttributes.Builder().build())
            true
        }.getOrDefault(false)
    }

    fun clearCachedTempFiles(): Long {
        var cleared = 0L
        listOf("folio_tmp", "shared").forEach { dirName ->
            val dir = File(context.cacheDir, dirName)
            if (dir.exists()) {
                dir.walkBottomUp().forEach { f ->
                    if (f.isFile) cleared += f.length()
                    f.delete()
                }
            }
        }
        return cleared
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private class PdfStreamPrintAdapter(
        private val context: Context,
        private val source: DocumentSource
    ) : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(source.displayName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            runCatching {
                EngineIoUtils.openSourceStream(context, source)?.use { input ->
                    FileOutputStream(destination.fileDescriptor).use { output ->
                        input.copyTo(output)
                    }
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            }.onFailure {
                callback.onWriteFailed(it.message)
            }
        }
    }

    private class TextSummaryPrintAdapter(
        private val session: DocumentSession
    ) : PrintDocumentAdapter() {
        private var lines: List<String> = emptyList()

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val raw = when (val c = session.content) {
                is DocumentContent.RichDocumentContent -> c.rawPlainText
                is DocumentContent.TextCodeContent -> c.lines.joinToString("\n")
                is DocumentContent.SpreadsheetContent -> c.sheets.joinToString("\n\n") { s ->
                    "=== ${s.name} ===\n" + s.rows.take(150).joinToString("\n") { r -> r.joinToString(" | ") { it.displayValue } }
                }
                is DocumentContent.PresentationContent -> c.slides.joinToString("\n\n") { sl ->
                    "Slide ${sl.index + 1}: ${sl.title}\n" + sl.elements.joinToString("\n") { it.text }
                }
                is DocumentContent.EbookContent -> c.chapters.joinToString("\n\n") { ch ->
                    "${ch.title}\n${ch.plainText}"
                }
                is DocumentContent.ArchiveContent -> c.entries.joinToString("\n") { it.path }
                else -> "${session.source.displayName}\nFormat: ${session.source.format.displayName}"
            }
            lines = raw.lines().take(2500)
            val pageCount = maxOf(1, (lines.size + 44) / 45)
            val info = PrintDocumentInfo.Builder(session.source.displayName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(pageCount)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            val pdf = PdfDocument()
            val paint = Paint().apply {
                color = Color.BLACK
                textSize = 11f
                isAntiAlias = true
            }
            val linesPerPage = 45
            val totalPages = maxOf(1, (lines.size + linesPerPage - 1) / linesPerPage)
            runCatching {
                for (p in 0 until totalPages) {
                    if (cancellationSignal?.isCanceled == true) {
                        pdf.close()
                        callback.onWriteCancelled()
                        return
                    }
                    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, p + 1).create()
                    val page = pdf.startPage(pageInfo)
                    val canvas: Canvas = page.canvas
                    var y = 48f
                    val start = p * linesPerPage
                    val end = minOf(start + linesPerPage, lines.size)
                    for (i in start until end) {
                        val txt = lines[i].take(95)
                        canvas.drawText(txt, 36f, y, paint)
                        y += 16f
                    }
                    pdf.finishPage(page)
                }
                FileOutputStream(destination.fileDescriptor).use { out ->
                    pdf.writeTo(out)
                }
                pdf.close()
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            }.onFailure {
                pdf.close()
                callback.onWriteFailed(it.message)
            }
        }
    }
}
