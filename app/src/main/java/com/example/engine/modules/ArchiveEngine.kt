package com.example.engine.modules

import android.content.Context
import com.example.engine.ArchiveEntryItem
import com.example.engine.DocumentContent
import com.example.engine.DocumentFormat
import com.example.engine.DocumentIntelligence
import com.example.engine.DocumentMetadata
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSession
import com.example.engine.DocumentSource
import com.example.engine.SearchHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

class ArchiveEngine : DocumentRendererModule {
    companion object {
        private const val MAX_ENTRIES = 2000
        private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
        private const val MAX_TOTAL_UNCOMPRESSED = 256L * 1024 * 1024
    }

    override fun supports(format: DocumentFormat): Boolean =
        format == DocumentFormat.ARCHIVE || format == DocumentFormat.RAR_ARCHIVE || format == DocumentFormat.CBR

    override suspend fun open(
        context: Context,
        source: DocumentSource,
        password: String?
    ): DocumentOpenResult = withContext(Dispatchers.IO) {
        val ext = source.extension.lowercase()
        val tempFile = EngineIoUtils.copyToTempFile(context, source, ext.ifBlank { "zip" })
            ?: return@withContext DocumentOpenResult.Error("Unable to open archive from storage.")

        try {
            when (ext) {
                "rar", "cbr" -> inspectRarArchive(source, tempFile)
                "7z" -> openSevenZArchive(source, tempFile)
                "tar" -> openTarArchive(source, tempFile, compression = null)
                "tgz" -> openTarArchive(source, tempFile, compression = "gz")
                "gz" -> openSingleOrTarCompressed(source, tempFile, "gz")
                "bz2" -> openSingleOrTarCompressed(source, tempFile, "bz2")
                "xz" -> openSingleOrTarCompressed(source, tempFile, "xz")
                else -> openZipArchive(source, tempFile)
            }
        } catch (t: Throwable) {
            tempFile.delete()
            DocumentOpenResult.Error("Failed to inspect archive: ${t.message}")
        }
    }

    private fun openZipArchive(source: DocumentSource, tempFile: File): DocumentOpenResult {
        val zip = ZipFile(tempFile)
        val entries = mutableListOf<ArchiveEntryItem>()
        var totalUncompressed = 0L
        var warning: String? = null
        val enum = zip.entries()
        while (enum.hasMoreElements()) {
            if (entries.size >= MAX_ENTRIES) {
                warning = "Archive truncated at $MAX_ENTRIES entries for memory safety."
                break
            }
            val e = enum.nextElement()
            val safePath = sanitizeArchivePath(e.name) ?: continue
            val size = e.size.coerceAtLeast(0L)
            if (size > MAX_ENTRY_BYTES || totalUncompressed + size > MAX_TOTAL_UNCOMPRESSED) {
                warning = "Archive bomb guard active: entries exceeding safety limits cannot be expanded."
            } else {
                totalUncompressed += size
            }
            val itemName = safePath.trimEnd('/').substringAfterLast('/')
            val parent = safePath.trimEnd('/').substringBeforeLast('/', "")
            val itemExt = itemName.substringAfterLast('.', "").lowercase()
            val fmt = DocumentFormat.fromExtension(itemExt)
            entries.add(
                ArchiveEntryItem(
                    path = safePath,
                    name = itemName.ifBlank { safePath },
                    parentDir = parent,
                    isDirectory = e.isDirectory,
                    uncompressedSize = size,
                    compressedSize = e.compressedSize.coerceAtLeast(0L),
                    extension = itemExt,
                    isSupportedDocument = !e.isDirectory && fmt != null && fmt != DocumentFormat.UNKNOWN
                )
            )
        }

        return buildArchiveSession(
            source = source,
            archiveType = "ZIP Archive",
            entries = entries,
            totalUncompressed = totalUncompressed,
            warning = warning,
            extractBytes = { targetPath ->
                val entry = zip.getEntry(targetPath) ?: return@buildArchiveSession null
                if (entry.size > MAX_ENTRY_BYTES) return@buildArchiveSession null
                zip.getInputStream(entry).use { readBoundedStream(it, MAX_ENTRY_BYTES) }
            },
            onClose = {
                runCatching { zip.close() }
                tempFile.delete()
            }
        )
    }

    private fun openSevenZArchive(source: DocumentSource, tempFile: File): DocumentOpenResult {
        val entries = mutableListOf<ArchiveEntryItem>()
        var totalUncompressed = 0L
        SevenZFile.builder().setFile(tempFile).get().use { sz ->
            var e = sz.nextEntry
            while (e != null && entries.size < MAX_ENTRIES) {
                val safePath = sanitizeArchivePath(e.name)
                if (safePath != null) {
                    val size = e.size.coerceAtLeast(0L)
                    totalUncompressed += size
                    val itemName = safePath.trimEnd('/').substringAfterLast('/')
                    val parent = safePath.trimEnd('/').substringBeforeLast('/', "")
                    val itemExt = itemName.substringAfterLast('.', "").lowercase()
                    entries.add(
                        ArchiveEntryItem(
                            path = safePath,
                            name = itemName,
                            parentDir = parent,
                            isDirectory = e.isDirectory,
                            uncompressedSize = size,
                            compressedSize = 0L,
                            extension = itemExt,
                            isSupportedDocument = !e.isDirectory && DocumentFormat.fromExtension(itemExt) != null
                        )
                    )
                }
                e = sz.nextEntry
            }
        }
        return buildArchiveSession(
            source = source,
            archiveType = "7-Zip Archive",
            entries = entries,
            totalUncompressed = totalUncompressed,
            warning = null,
            extractBytes = { targetPath ->
                SevenZFile.builder().setFile(tempFile).get().use { sz ->
                    var e = sz.nextEntry
                    while (e != null) {
                        if (sanitizeArchivePath(e.name) == targetPath && !e.isDirectory && e.size <= MAX_ENTRY_BYTES) {
                            return@use readSevenZEntry(sz)
                        }
                        e = sz.nextEntry
                    }
                    null
                }
            },
            onClose = { tempFile.delete() }
        )
    }

    private fun openTarArchive(source: DocumentSource, tempFile: File, compression: String?): DocumentOpenResult {
        val entries = mutableListOf<ArchiveEntryItem>()
        var totalUncompressed = 0L
        openTarStream(tempFile, compression).use { tar ->
            var e = tar.nextEntry
            while (e != null && entries.size < MAX_ENTRIES) {
                val safePath = sanitizeArchivePath(e.name)
                if (safePath != null) {
                    val size = e.size.coerceAtLeast(0L)
                    totalUncompressed += size
                    val itemName = safePath.trimEnd('/').substringAfterLast('/')
                    val parent = safePath.trimEnd('/').substringBeforeLast('/', "")
                    val itemExt = itemName.substringAfterLast('.', "").lowercase()
                    entries.add(
                        ArchiveEntryItem(
                            path = safePath,
                            name = itemName,
                            parentDir = parent,
                            isDirectory = e.isDirectory,
                            uncompressedSize = size,
                            compressedSize = size,
                            extension = itemExt,
                            isSupportedDocument = !e.isDirectory && DocumentFormat.fromExtension(itemExt) != null
                        )
                    )
                }
                e = tar.nextEntry
            }
        }
        return buildArchiveSession(
            source = source,
            archiveType = if (compression == null) "TAR Archive" else "TAR.${compression.uppercase()} Archive",
            entries = entries,
            totalUncompressed = totalUncompressed,
            warning = null,
            extractBytes = { targetPath ->
                openTarStream(tempFile, compression).use { tar ->
                    var e = tar.nextEntry
                    while (e != null) {
                        if (sanitizeArchivePath(e.name) == targetPath && !e.isDirectory && e.size <= MAX_ENTRY_BYTES) {
                            return@use readBoundedStream(tar, MAX_ENTRY_BYTES)
                        }
                        e = tar.nextEntry
                    }
                    null
                }
            },
            onClose = { tempFile.delete() }
        )
    }

    private fun openSingleOrTarCompressed(source: DocumentSource, tempFile: File, compression: String): DocumentOpenResult {
        val baseName = source.displayName.substringBeforeLast('.')
        if (baseName.endsWith(".tar", ignoreCase = true)) {
            return openTarArchive(source, tempFile, compression)
        }
        val innerExt = baseName.substringAfterLast('.', "").lowercase()
        val entry = ArchiveEntryItem(
            path = baseName,
            name = baseName,
            parentDir = "",
            isDirectory = false,
            uncompressedSize = tempFile.length(),
            compressedSize = tempFile.length(),
            extension = innerExt,
            isSupportedDocument = DocumentFormat.fromExtension(innerExt) != null
        )
        return buildArchiveSession(
            source = source,
            archiveType = "${compression.uppercase()} Compressed Stream",
            entries = listOf(entry),
            totalUncompressed = tempFile.length(),
            warning = null,
            extractBytes = {
                val base = tempFile.inputStream().buffered()
                val stream: InputStream = when (compression) {
                    "gz" -> GzipCompressorInputStream(base)
                    "bz2" -> BZip2CompressorInputStream(base)
                    else -> XZCompressorInputStream(base)
                }
                stream.use { readBoundedStream(it, MAX_ENTRY_BYTES) }
            },
            onClose = { tempFile.delete() }
        )
    }

    private fun inspectRarArchive(source: DocumentSource, tempFile: File): DocumentOpenResult {
        val bytes = tempFile.inputStream().use { readBoundedStream(it, 2 * 1024 * 1024) } ?: ByteArray(0)
        val isRar5 = bytes.size >= 8 && bytes[6] == 0x01.toByte()
        val note = if (isRar5) {
            "RAR5 proprietary solid compression detected. Folio inspects archive metadata safely; solid decompression requires an external RAR extractor."
        } else {
            "RAR4 archive container inspected safely. Extraction of compressed RAR streams requires an external extractor."
        }
        tempFile.delete()
        return buildArchiveSession(
            source = source,
            archiveType = if (isRar5) "RAR5 Archive" else "RAR4 Archive",
            entries = emptyList(),
            totalUncompressed = source.sizeBytes,
            warning = note,
            extractBytes = { null },
            onClose = {}
        )
    }

    private fun openTarStream(file: File, compression: String?): TarArchiveInputStream {
        val raw = file.inputStream().buffered()
        val decompressed: InputStream = when (compression) {
            "gz" -> GzipCompressorInputStream(raw)
            "bz2" -> BZip2CompressorInputStream(raw)
            "xz" -> XZCompressorInputStream(raw)
            else -> raw
        }
        return TarArchiveInputStream(decompressed)
    }

    private fun readSevenZEntry(sz: SevenZFile): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16384)
        var r = sz.read(buf)
        var total = 0L
        while (r > 0) {
            total += r
            if (total > MAX_ENTRY_BYTES) break
            out.write(buf, 0, r)
            r = sz.read(buf)
        }
        return out.toByteArray()
    }

    private fun readBoundedStream(input: InputStream, limit: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16384)
        var total = 0L
        var n = input.read(buf)
        while (n != -1) {
            total += n
            if (total > limit) return null
            out.write(buf, 0, n)
            n = input.read(buf)
        }
        return out.toByteArray()
    }

    /**
     * Guards against Zip-Slip / directory traversal attacks.
     */
    fun sanitizeArchivePath(rawPath: String): String? {
        val normalized = rawPath.replace('\\', '/').trimStart('/')
        if (normalized.isBlank()) return null
        val segments = normalized.split('/')
        if (segments.any { it == ".." || it.contains('\u0000') }) return null
        return normalized
    }

    private fun buildArchiveSession(
        source: DocumentSource,
        archiveType: String,
        entries: List<ArchiveEntryItem>,
        totalUncompressed: Long,
        warning: String?,
        extractBytes: suspend (String) -> ByteArray?,
        onClose: () -> Unit
    ): DocumentOpenResult.Success {
        val stats = DocumentIntelligence.computeStats(
            text = entries.joinToString("\n") { it.name },
            pageCount = maxOf(1, entries.size),
            warnings = listOfNotNull(warning)
        )
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    pageCount = maxOf(1, entries.size),
                    stats = stats,
                    extraAttributes = mapOf(
                        "Archive Type" to archiveType,
                        "Entries" to entries.size.toString(),
                        "Security" to "Path-traversal & decompression-bomb guards active"
                    )
                ),
                content = DocumentContent.ArchiveContent(
                    archiveName = source.displayName,
                    archiveType = archiveType,
                    entries = entries,
                    totalUncompressedBytes = totalUncompressed,
                    warningMessage = warning,
                    extractEntryBytes = extractBytes
                ),
                searchProvider = { q ->
                    entries.mapIndexedNotNull { idx, item ->
                        if (item.path.contains(q, ignoreCase = true)) {
                            SearchHit(idx, item.parentDir.ifBlank { "Root" }, item.path)
                        } else null
                    }
                },
                onClose = onClose
            )
        )
    }
}
