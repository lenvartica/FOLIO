package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.local.AnnotationEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.DocumentRecordEntity
import com.example.data.local.FolderEntity
import com.example.data.local.FolioDao
import com.example.data.local.FolioPreferences
import com.example.data.local.UserSettings
import com.example.engine.DocumentEngineRegistry
import com.example.engine.DocumentFormat
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSource
import com.example.platform.SafFileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class FolioRepository(
    private val context: Context,
    private val dao: FolioDao,
    private val preferences: FolioPreferences,
    private val engineRegistry: DocumentEngineRegistry,
    val safService: SafFileService
) {
    val allDocuments: Flow<List<DocumentRecordEntity>> = dao.observeAllDocuments()
    val recentDocuments: Flow<List<DocumentRecordEntity>> = dao.observeRecentDocuments()
    val favoriteDocuments: Flow<List<DocumentRecordEntity>> = dao.observeFavoriteDocuments()
    val allBookmarks: Flow<List<BookmarkEntity>> = dao.observeAllBookmarks()
    val allFolders: Flow<List<FolderEntity>> = dao.observeAllFolders()
    val userSettings: Flow<UserSettings> = preferences.settings

    fun observeBookmarksForDocument(documentId: String): Flow<List<BookmarkEntity>> =
        dao.observeBookmarksForDocument(documentId)

    fun observeAnnotationsForDocument(documentId: String): Flow<List<AnnotationEntity>> =
        dao.observeAnnotationsForDocument(documentId)

    suspend fun getDocumentById(id: String): DocumentRecordEntity? = dao.getDocumentById(id)

    suspend fun seedSamplesIfNeeded() = withContext(Dispatchers.IO) {
        if (dao.getDocumentCount() > 0) return@withContext
        val sampleDir = File(context.filesDir, "samples").apply { mkdirs() }
        val assetFiles = runCatching { context.assets.list("samples")?.toList().orEmpty() }.getOrDefault(emptyList())
        val now = System.currentTimeMillis()
        assetFiles.forEachIndexed { idx, fileName ->
            val outFile = File(sampleDir, fileName)
            if (!outFile.exists()) {
                runCatching {
                    context.assets.open("samples/$fileName").use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            if (outFile.exists()) {
                val ext = fileName.substringAfterLast('.', "").lowercase()
                val fmt = DocumentFormat.fromExtension(ext) ?: DocumentFormat.UNKNOWN
                val id = "sample_${fileName.replace('.', '_')}"
                dao.insertIfAbsent(
                    DocumentRecordEntity(
                        id = id,
                        uriString = Uri.fromFile(outFile).toString(),
                        displayName = fileName,
                        extension = ext,
                        mimeType = fmt.mimeTypes.firstOrNull() ?: "application/octet-stream",
                        formatId = fmt.id,
                        category = fmt.category.name,
                        sizeBytes = outFile.length(),
                        lastModified = outFile.lastModified(),
                        lastOpenedAt = if (idx < 3) now - idx * 60_000L else 0L,
                        addedAt = now - idx * 60_000L,
                        isFavorite = idx == 0,
                        isInRecent = idx < 3,
                        isSampleAsset = true,
                        sampleAssetName = fileName
                    )
                )
            }
        }
    }

    suspend fun importUri(uri: Uri, openImmediately: Boolean = true): DocumentRecordEntity {
        val source = safService.ingestUri(uri, persistPermission = true)
        val existing = dao.getDocumentByUri(source.uri.toString())
        val now = System.currentTimeMillis()
        val entity = if (existing != null) {
            existing.copy(
                displayName = source.displayName,
                extension = source.extension,
                mimeType = source.mimeType,
                formatId = source.format.id,
                category = source.format.category.name,
                sizeBytes = if (source.sizeBytes > 0) source.sizeBytes else existing.sizeBytes,
                lastOpenedAt = if (openImmediately) now else existing.lastOpenedAt,
                isInRecent = openImmediately || existing.isInRecent
            )
        } else {
            DocumentRecordEntity(
                id = source.id,
                uriString = source.uri.toString(),
                displayName = source.displayName,
                extension = source.extension,
                mimeType = source.mimeType,
                formatId = source.format.id,
                category = source.format.category.name,
                sizeBytes = source.sizeBytes,
                lastModified = source.lastModified,
                lastOpenedAt = if (openImmediately) now else 0L,
                addedAt = now,
                isFavorite = false,
                isInRecent = openImmediately
            )
        }
        dao.upsertDocument(entity)
        return entity
    }

    suspend fun openDocument(record: DocumentRecordEntity, password: String? = null): DocumentOpenResult {
        val source = record.asDocumentSource()
        val result = engineRegistry.openDocument(context, source, password)
        if (result is DocumentOpenResult.Success) {
            val pages = result.session.metadata.pageCount.coerceAtLeast(1)
            val clampedPage = record.currentPage.coerceIn(0, pages - 1)
            val progress = (clampedPage + 1).toFloat() / pages.toFloat()
            dao.upsertDocument(
                record.copy(
                    lastOpenedAt = System.currentTimeMillis(),
                    isInRecent = true,
                    totalPages = pages,
                    readingProgress = progress,
                    author = result.session.metadata.author ?: record.author,
                    title = result.session.metadata.title ?: record.title,
                    checksumSha256 = result.session.metadata.stats.sha256Checksum.ifBlank { record.checksumSha256 },
                    wordCount = result.session.metadata.stats.wordCount
                )
            )
        }
        return result
    }

    suspend fun openTransientSource(source: DocumentSource, password: String? = null): DocumentOpenResult {
        return engineRegistry.openDocument(context, source, password)
    }

    suspend fun updateReadingState(documentId: String, pageIndex: Int, totalPages: Int) {
        val safeTotal = totalPages.coerceAtLeast(1)
        val safePage = pageIndex.coerceIn(0, safeTotal - 1)
        val progress = ((safePage + 1).toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
        dao.updateReadingState(
            id = documentId,
            page = safePage,
            totalPages = safeTotal,
            progress = progress,
            openedAt = System.currentTimeMillis()
        )
    }

    suspend fun toggleFavorite(id: String, current: Boolean) {
        dao.setFavorite(id, !current)
    }

    suspend fun removeFromRecent(id: String) {
        dao.removeFromRecent(id)
    }

    suspend fun deleteFromLibrary(id: String) {
        dao.deleteAnnotationsForDocument(id)
        dao.deleteDocumentById(id)
    }

    suspend fun renameDocument(id: String, newName: String) {
        val clean = newName.trim()
        if (clean.isNotEmpty()) dao.renameDocument(id, clean)
    }

    suspend fun duplicateDocument(record: DocumentRecordEntity): DocumentRecordEntity? = withContext(Dispatchers.IO) {
        runCatching {
            val dupDir = File(context.filesDir, "duplicates").apply { mkdirs() }
            val safeExt = record.extension.ifBlank { "bin" }
            val baseName = record.displayName.substringBeforeLast('.')
            val copyName = "$baseName (Copy).$safeExt"
            val outFile = File(dupDir, "${UUID.randomUUID()}_$copyName")
            val srcUri = Uri.parse(record.uriString)
            val input = if (srcUri.scheme == "file" && srcUri.path != null) {
                File(srcUri.path!!).inputStream()
            } else {
                context.contentResolver.openInputStream(srcUri)
            } ?: return@withContext null
            input.use { inp -> outFile.outputStream().use { out -> inp.copyTo(out) } }
            val newEntity = record.copy(
                id = "dup_${UUID.randomUUID()}",
                uriString = Uri.fromFile(outFile).toString(),
                displayName = copyName,
                sizeBytes = outFile.length(),
                lastModified = System.currentTimeMillis(),
                addedAt = System.currentTimeMillis(),
                lastOpenedAt = 0L,
                isInRecent = false,
                isFavorite = false,
                isSampleAsset = false,
                sampleAssetName = null,
                checksumSha256 = sha256OfFile(outFile)
            )
            dao.upsertDocument(newEntity)
            newEntity
        }.getOrNull()
    }

    suspend fun importGeneratedDocument(fileName: String, mimeType: String, bytes: ByteArray, folderName: String = "Generated"): DocumentRecordEntity = withContext(Dispatchers.IO) {
        val genDir = File(context.filesDir, "generated").apply { mkdirs() }
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        val outFile = File(genDir, "${System.currentTimeMillis()}_$safeName")
        outFile.writeBytes(bytes)
        val ext = safeName.substringAfterLast('.', "pdf").lowercase()
        val fmt = DocumentFormat.fromExtension(ext) ?: DocumentFormat.PDF
        val entity = DocumentRecordEntity(
            id = "gen_${UUID.randomUUID()}",
            uriString = Uri.fromFile(outFile).toString(),
            displayName = safeName,
            extension = ext,
            mimeType = mimeType,
            formatId = fmt.id,
            category = fmt.category.name,
            sizeBytes = outFile.length(),
            lastModified = System.currentTimeMillis(),
            lastOpenedAt = System.currentTimeMillis(),
            addedAt = System.currentTimeMillis(),
            isInRecent = true,
            folderName = folderName,
            checksumSha256 = sha256OfFile(outFile)
        )
        dao.insertFolder(FolderEntity(name = folderName))
        dao.upsertDocument(entity)
        entity
    }

    suspend fun moveToFolder(id: String, folderName: String) {
        val clean = folderName.trim().ifBlank { "General" }
        dao.insertFolder(FolderEntity(name = clean))
        dao.moveDocumentToFolder(id, clean)
    }

    suspend fun createFolder(name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) dao.insertFolder(FolderEntity(name = clean))
    }

    suspend fun deleteFolder(folder: FolderEntity) {
        dao.reassignFolder(folder.name, "General")
        dao.deleteFolderById(folder.id)
    }

    suspend fun batchDelete(ids: List<String>) {
        if (ids.isEmpty()) return
        ids.forEach { dao.deleteAnnotationsForDocument(it) }
        dao.deleteDocumentsByIds(ids)
    }

    suspend fun batchMoveToFolder(ids: List<String>, folderName: String) {
        if (ids.isEmpty()) return
        val clean = folderName.trim().ifBlank { "General" }
        dao.insertFolder(FolderEntity(name = clean))
        dao.moveDocumentsToFolder(ids, clean)
    }

    suspend fun saveAnnotation(annotation: AnnotationEntity): Long = dao.insertAnnotation(annotation)

    suspend fun getAnnotationsForDocument(documentId: String): List<AnnotationEntity> =
        dao.getAnnotationsForDocument(documentId)

    suspend fun deleteAnnotation(annotationId: Long) = dao.deleteAnnotationById(annotationId)

    suspend fun clearAnnotationsForDocument(documentId: String) = dao.deleteAnnotationsForDocument(documentId)

    suspend fun findDuplicateDocuments(): Map<String, List<DocumentRecordEntity>> = withContext(Dispatchers.IO) {
        val all = dao.getAllDocumentsSnapshot()
        val withHash = all.filter { it.checksumSha256.isNotBlank() }
        val byHash = withHash.groupBy { it.checksumSha256 }.filter { it.value.size > 1 }
        if (byHash.isNotEmpty()) return@withContext byHash
        // Also detect exact name + size duplicates if checksum not yet computed
        all.groupBy { "${it.displayName.lowercase()}_${it.sizeBytes}" }.filter { it.value.size > 1 && it.value.first().sizeBytes > 0 }
    }

    suspend fun searchAcrossLibrary(query: String): List<Pair<DocumentRecordEntity, String>> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        val docs = dao.getAllDocumentsSnapshot().take(25)
        val matches = mutableListOf<Pair<DocumentRecordEntity, String>>()
        for (doc in docs) {
            if (doc.displayName.contains(q, ignoreCase = true) ||
                doc.author.orEmpty().contains(q, ignoreCase = true) ||
                doc.title.orEmpty().contains(q, ignoreCase = true)
            ) {
                matches.add(doc to "Filename / Metadata match")
                continue
            }
            val result = runCatching { engineRegistry.openDocument(context, doc.asDocumentSource()) }.getOrNull()
            if (result is DocumentOpenResult.Success) {
                val hits = result.session.search(q)
                result.session.close()
                if (hits.isNotEmpty()) {
                    matches.add(doc to "${hits.first().sectionLabel}: ${hits.first().snippet}")
                }
            }
        }
        matches
    }

    private fun sha256OfFile(file: File): String = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { inp ->
            val buf = ByteArray(16384)
            var r = inp.read(buf)
            while (r != -1) {
                md.update(buf, 0, r)
                r = inp.read(buf)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    suspend fun addBookmark(documentId: String, documentName: String, pageIndex: Int, label: String, note: String = "") {
        dao.insertBookmark(
            BookmarkEntity(
                documentId = documentId,
                documentName = documentName,
                pageIndex = pageIndex,
                label = label,
                note = note
            )
        )
    }

    suspend fun deleteBookmark(bookmarkId: Long) {
        dao.deleteBookmarkById(bookmarkId)
    }

    suspend fun clearReadingHistory() {
        dao.clearReadingHistory()
    }

    suspend fun clearAllMetadata() {
        dao.deleteAllAnnotations()
        dao.deleteAllBookmarks()
        dao.deleteAllDocuments()
    }

    fun clearCachedData(): Long = safService.clearCachedTempFiles()

    fun preferences(): FolioPreferences = preferences

    fun toDocumentSource(record: DocumentRecordEntity): DocumentSource = record.asDocumentSource()

    private fun DocumentRecordEntity.asDocumentSource(): DocumentSource = DocumentSource(
        id = id,
        uri = Uri.parse(uriString),
        displayName = displayName,
        extension = extension,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        lastModified = lastModified,
        format = DocumentFormat.fromId(formatId),
        isSampleAsset = isSampleAsset,
        sampleAssetName = sampleAssetName
    )
}
