package com.example.engine

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

object FormatDetector {

    data class DetectionResult(
        val format: DocumentFormat,
        val displayName: String,
        val extension: String,
        val mimeType: String,
        val sizeBytes: Long,
        val detectedVia: String
    )

    fun detectFromUri(
        contentResolver: ContentResolver,
        uri: Uri,
        fallbackName: String? = null,
        fallbackMime: String? = null
    ): DetectionResult {
        var displayName = fallbackName ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Document"
        var sizeBytes = 0L

        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }
        } else if (uri.scheme == ContentResolver.SCHEME_FILE) {
            uri.path?.let { path ->
                val f = java.io.File(path)
                if (f.exists()) {
                    displayName = f.name
                    sizeBytes = f.length()
                }
            }
        }

        val resolvedMime = (contentResolver.getType(uri) ?: fallbackMime ?: "").lowercase()
        val ext = displayName.substringAfterLast('.', "").lowercase()

        val signatureFormat = runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                detectBySignatureAndStructure(stream, ext)
            }
        }.getOrNull()

        val format = when {
            signatureFormat != null -> signatureFormat.first
            else -> DocumentFormat.fromExtension(ext)
                ?: DocumentFormat.fromMimeType(resolvedMime)
                ?: DocumentFormat.UNKNOWN
        }

        val via = signatureFormat?.second ?: when {
            DocumentFormat.fromExtension(ext) != null -> "Extension (.$ext)"
            DocumentFormat.fromMimeType(resolvedMime) != null -> "MIME ($resolvedMime)"
            else -> "Fallback"
        }

        return DetectionResult(
            format = format,
            displayName = displayName,
            extension = ext,
            mimeType = resolvedMime.ifBlank { format.mimeTypes.firstOrNull() ?: "application/octet-stream" },
            sizeBytes = sizeBytes,
            detectedVia = via
        )
    }

    fun detectByBytes(bytes: ByteArray, fileName: String, mimeType: String? = null): DocumentFormat {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return detectBySignatureAndStructure(bytes.inputStream(), ext)?.first
            ?: DocumentFormat.fromExtension(ext)
            ?: DocumentFormat.fromMimeType(mimeType)
            ?: DocumentFormat.UNKNOWN
    }

    private fun detectBySignatureAndStructure(input: InputStream, extHint: String): Pair<DocumentFormat, String>? {
        val buffered = BufferedInputStream(input, 8192)
        buffered.mark(8192)
        val header = ByteArray(512)
        val read = buffered.read(header)
        if (read <= 0) return null
        buffered.reset()

        // PDF magic: %PDF-
        if (read >= 5 && header[0] == 0x25.toByte() && header[1] == 0x50.toByte() &&
            header[2] == 0x44.toByte() && header[3] == 0x46.toByte() && header[4] == 0x2D.toByte()
        ) {
            return DocumentFormat.PDF to "Signature (%PDF)"
        }

        // RTF magic: {\rtf
        val asciiHead = String(header, 0, minOf(read, 256), Charsets.ISO_8859_1)
        if (asciiHead.startsWith("{\\rtf")) {
            return DocumentFormat.RTF to "Signature ({\\rtf)"
        }

        // PNG
        if (read >= 8 && header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()
        ) {
            return DocumentFormat.RASTER_IMAGE to "Signature (PNG)"
        }

        // JPEG
        if (read >= 3 && header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()) {
            return DocumentFormat.RASTER_IMAGE to "Signature (JPEG)"
        }

        // GIF
        if (asciiHead.startsWith("GIF87a") || asciiHead.startsWith("GIF89a")) {
            return DocumentFormat.GIF_IMAGE to "Signature (GIF)"
        }

        // WEBP (RIFF....WEBP)
        if (read >= 12 && asciiHead.startsWith("RIFF") && asciiHead.substring(8, 12) == "WEBP") {
            return DocumentFormat.RASTER_IMAGE to "Signature (WEBP)"
        }

        // BMP
        if (read >= 2 && header[0] == 0x42.toByte() && header[1] == 0x4D.toByte() && extHint in listOf("bmp", "")) {
            return DocumentFormat.RASTER_IMAGE to "Signature (BMP)"
        }

        // TIFF (II*\0 or MM\0*)
        if (read >= 4 && (
                (header[0] == 0x49.toByte() && header[1] == 0x49.toByte() && header[2] == 0x2A.toByte() && header[3] == 0x00.toByte()) ||
                    (header[0] == 0x4D.toByte() && header[1] == 0x4D.toByte() && header[2] == 0x00.toByte() && header[3] == 0x2A.toByte())
                )
        ) {
            return DocumentFormat.TIFF_IMAGE to "Signature (TIFF)"
        }

        // PSD (8BPS)
        if (asciiHead.startsWith("8BPS")) {
            return DocumentFormat.SPECIALIZED_IMAGE to "Signature (PSD)"
        }

        // 7Z
        if (read >= 6 && header[0] == 0x37.toByte() && header[1] == 0x7A.toByte() &&
            header[2] == 0xBC.toByte() && header[3] == 0xAF.toByte() &&
            header[4] == 0x27.toByte() && header[5] == 0x1C.toByte()
        ) {
            return if (extHint == "cb7") DocumentFormat.COMIC_BOOK to "Signature (CB7)"
            else DocumentFormat.ARCHIVE to "Signature (7z)"
        }

        // RAR
        if (read >= 6 && header[0] == 0x52.toByte() && header[1] == 0x61.toByte() &&
            header[2] == 0x72.toByte() && header[3] == 0x21.toByte()
        ) {
            return if (extHint == "cbr") DocumentFormat.CBR to "Signature (CBR/RAR)"
            else DocumentFormat.RAR_ARCHIVE to "Signature (RAR)"
        }

        // GZIP
        if (read >= 2 && header[0] == 0x1F.toByte() && header[1] == 0x8B.toByte()) {
            return DocumentFormat.ARCHIVE to "Signature (GZIP)"
        }

        // BZIP2
        if (read >= 3 && header[0] == 0x42.toByte() && header[1] == 0x5A.toByte() && header[2] == 0x68.toByte()) {
            return DocumentFormat.ARCHIVE to "Signature (BZIP2)"
        }

        // XZ
        if (read >= 6 && header[0] == 0xFD.toByte() && header[1] == 0x37.toByte() &&
            header[2] == 0x7A.toByte() && header[3] == 0x58.toByte() && header[4] == 0x5A.toByte()
        ) {
            return DocumentFormat.ARCHIVE to "Signature (XZ)"
        }

        // DJVU
        if (asciiHead.startsWith("AT&TFORM")) {
            return DocumentFormat.PROPRIETARY_OTHER to "Signature (DjVu)"
        }

        // CHM
        if (asciiHead.startsWith("ITSF")) {
            return DocumentFormat.PROPRIETARY_OTHER to "Signature (CHM)"
        }

        // PostScript / EPS
        if (asciiHead.startsWith("%!PS")) {
            return DocumentFormat.PROPRIETARY_OTHER to "Signature (PostScript)"
        }

        // OLE2 Compound File (DOC / XLS / PPT / VSD / PUB)
        if (read >= 8 && header[0] == 0xD0.toByte() && header[1] == 0xCF.toByte() &&
            header[2] == 0x11.toByte() && header[3] == 0xE0.toByte() &&
            header[4] == 0xA1.toByte() && header[5] == 0xB1.toByte()
        ) {
            return when (extHint) {
                "xls" -> DocumentFormat.XLS to "OLE2 Signature (.xls)"
                "ppt", "pps", "pot" -> DocumentFormat.PPT to "OLE2 Signature (.ppt)"
                "vsd" -> DocumentFormat.VISIO to "OLE2 Signature (.vsd)"
                "pub", "wps" -> DocumentFormat.PROPRIETARY_OTHER to "OLE2 Signature (.$extHint)"
                else -> DocumentFormat.DOC to "OLE2 Signature (.doc)"
            }
        }

        // ZIP-based container inspection (OOXML / ODF / EPUB / CBZ / XPS / Visio / iWork / ZIP)
        if (read >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
            (header[2] == 0x03.toByte() || header[2] == 0x05.toByte())
        ) {
            val zipDetected = inspectZipContainer(buffered, extHint)
            if (zipDetected != null) return zipDetected
        }

        // Text / XML / HTML / SVG / JSON sniffing
        val trimmed = asciiHead.trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()
        if (trimmed.startsWith("<svg") || (trimmed.startsWith("<?xml") && asciiHead.contains("<svg", ignoreCase = true))) {
            return DocumentFormat.SVG_IMAGE to "XML Structure (<svg>)"
        }
        if (trimmed.startsWith("<!doctype html") || trimmed.startsWith("<html")) {
            return DocumentFormat.HTML to "Markup Structure (HTML)"
        }
        if (trimmed.startsWith("<fictionbook") || (trimmed.startsWith("<?xml") && asciiHead.contains("<FictionBook", ignoreCase = true))) {
            return DocumentFormat.FB2 to "XML Structure (FictionBook)"
        }
        if (trimmed.startsWith("<?xml") && extHint !in listOf("html", "xhtml", "svg")) {
            return DocumentFormat.XML to "Markup Structure (XML)"
        }
        if ((trimmed.startsWith("{") || trimmed.startsWith("[")) && extHint in listOf("json", "jsonl", "ndjson", "")) {
            return DocumentFormat.JSON to "Structure (JSON)"
        }

        return null
    }

    private fun inspectZipContainer(stream: InputStream, extHint: String): Pair<DocumentFormat, String>? {
        return runCatching {
            val zis = ZipInputStream(stream)
            val entryNames = mutableListOf<String>()
            var mimetypeValue: String? = null
            var count = 0
            var entry = zis.nextEntry
            while (entry != null && count < 60) {
                val name = entry.name
                entryNames.add(name)
                if (name == "mimetype" && !entry.isDirectory) {
                    val buf = ByteArray(128)
                    val n = zis.read(buf)
                    if (n > 0) mimetypeValue = String(buf, 0, n, Charsets.UTF_8).trim()
                }
                count++
                entry = zis.nextEntry
            }

            when {
                mimetypeValue == "application/epub+zip" || entryNames.any { it.equals("META-INF/container.xml", true) } && extHint == "epub" ->
                    DocumentFormat.EPUB to "Zip Container (EPUB)"
                mimetypeValue == "application/vnd.oasis.opendocument.text" || mimetypeValue == "application/vnd.oasis.opendocument.text-template" ->
                    DocumentFormat.ODT to "Zip Container (ODT)"
                mimetypeValue == "application/vnd.oasis.opendocument.spreadsheet" || mimetypeValue == "application/vnd.oasis.opendocument.spreadsheet-template" ->
                    DocumentFormat.ODS to "Zip Container (ODS)"
                mimetypeValue == "application/vnd.oasis.opendocument.presentation" || mimetypeValue == "application/vnd.oasis.opendocument.presentation-template" ||
                    mimetypeValue == "application/vnd.oasis.opendocument.graphics" ->
                    DocumentFormat.ODP to "Zip Container (ODP)"
                entryNames.any { it == "word/document.xml" } ->
                    DocumentFormat.DOCX to "OOXML Package (word/document.xml)"
                entryNames.any { it == "xl/workbook.xml" } ->
                    DocumentFormat.XLSX to "OOXML Package (xl/workbook.xml)"
                entryNames.any { it == "xl/workbook.bin" } ->
                    DocumentFormat.XLSB to "OOXML Binary Package (xl/workbook.bin)"
                entryNames.any { it == "ppt/presentation.xml" } ->
                    DocumentFormat.PPTX to "OOXML Package (ppt/presentation.xml)"
                entryNames.any { it.startsWith("visio/") } ->
                    DocumentFormat.VISIO to "OOXML Visio Package"
                entryNames.any { it.equals("FixedDocSeq.fdseq", true) || it.equals("FixedDocumentSequence.fdseq", true) } ->
                    DocumentFormat.XPS to "XPS/OXPS Package"
                extHint in listOf("pages", "numbers", "key") ->
                    DocumentFormat.APPLE_IWORK to "iWork Package"
                extHint == "cbz" ->
                    DocumentFormat.COMIC_BOOK to "Zip Comic Archive (CBZ)"
                extHint == "zip" ->
                    DocumentFormat.ARCHIVE to "Signature (ZIP)"
                else -> DocumentFormat.ARCHIVE to "Signature (ZIP)"
            }
        }.getOrNull()
    }
}
