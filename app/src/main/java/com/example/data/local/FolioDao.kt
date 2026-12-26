package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FolioDao {
    @Query("SELECT * FROM documents ORDER BY lastOpenedAt DESC, addedAt DESC")
    fun observeAllDocuments(): Flow<List<DocumentRecordEntity>>

    @Query("SELECT * FROM documents WHERE isInRecent = 1 AND lastOpenedAt > 0 ORDER BY lastOpenedAt DESC LIMIT 50")
    fun observeRecentDocuments(): Flow<List<DocumentRecordEntity>>

    @Query("SELECT * FROM documents WHERE isFavorite = 1 ORDER BY lastOpenedAt DESC, displayName ASC")
    fun observeFavoriteDocuments(): Flow<List<DocumentRecordEntity>>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getDocumentById(id: String): DocumentRecordEntity?

    @Query("SELECT * FROM documents WHERE uriString = :uriString LIMIT 1")
    suspend fun getDocumentByUri(uriString: String): DocumentRecordEntity?

    @Query("SELECT COUNT(*) FROM documents")
    suspend fun getDocumentCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(document: DocumentRecordEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(document: DocumentRecordEntity)

    @Query("UPDATE documents SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("UPDATE documents SET isInRecent = 0 WHERE id = :id")
    suspend fun removeFromRecent(id: String)

    @Query("UPDATE documents SET isInRecent = 0")
    suspend fun clearReadingHistory()

    @Query(
        "UPDATE documents SET currentPage = :page, totalPages = :totalPages, " +
            "readingProgress = :progress, lastOpenedAt = :openedAt, isInRecent = 1 WHERE id = :id"
    )
    suspend fun updateReadingState(
        id: String,
        page: Int,
        totalPages: Int,
        progress: Float,
        openedAt: Long
    )

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteDocumentById(id: String)

    @Query("DELETE FROM documents")
    suspend fun deleteAllDocuments()

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAllBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE documentId = :documentId ORDER BY pageIndex ASC, createdAt DESC")
    fun observeBookmarksForDocument(documentId: String): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmarkById(bookmarkId: Long)

    @Query("DELETE FROM bookmarks")
    suspend fun deleteAllBookmarks()

    @Query("UPDATE documents SET displayName = :newName WHERE id = :id")
    suspend fun renameDocument(id: String, newName: String)

    @Query("UPDATE documents SET folderName = :folderName WHERE id = :id")
    suspend fun moveDocumentToFolder(id: String, folderName: String)

    @Query("UPDATE documents SET folderName = :newFolder WHERE folderName = :oldFolder")
    suspend fun reassignFolder(oldFolder: String, newFolder: String)

    @Query("UPDATE documents SET checksumSha256 = :checksum, wordCount = :wordCount WHERE id = :id")
    suspend fun updateIntelligence(id: String, checksum: String, wordCount: Int)

    @Query("SELECT * FROM documents WHERE id IN (:ids)")
    suspend fun getDocumentsByIds(ids: List<String>): List<DocumentRecordEntity>

    @Query("DELETE FROM documents WHERE id IN (:ids)")
    suspend fun deleteDocumentsByIds(ids: List<String>)

    @Query("UPDATE documents SET folderName = :folderName WHERE id IN (:ids)")
    suspend fun moveDocumentsToFolder(ids: List<String>, folderName: String)

    @Query("SELECT * FROM documents")
    suspend fun getAllDocumentsSnapshot(): List<DocumentRecordEntity>

    // Annotations
    @Query("SELECT * FROM annotations WHERE documentId = :documentId ORDER BY pageIndex ASC, createdAt ASC")
    fun observeAnnotationsForDocument(documentId: String): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations WHERE documentId = :documentId ORDER BY pageIndex ASC, createdAt ASC")
    suspend fun getAnnotationsForDocument(documentId: String): List<AnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnnotation(annotation: AnnotationEntity): Long

    @Query("DELETE FROM annotations WHERE id = :annotationId")
    suspend fun deleteAnnotationById(annotationId: Long)

    @Query("DELETE FROM annotations WHERE documentId = :documentId")
    suspend fun deleteAnnotationsForDocument(documentId: String)

    @Query("DELETE FROM annotations")
    suspend fun deleteAllAnnotations()

    // Folders
    @Query("SELECT * FROM folders ORDER BY name ASC")
    fun observeAllFolders(): Flow<List<FolderEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Query("DELETE FROM folders WHERE id = :folderId")
    suspend fun deleteFolderById(folderId: Long)
}
