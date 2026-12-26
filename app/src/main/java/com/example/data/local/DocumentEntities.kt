package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "documents",
    indices = [
        Index(value = ["uriString"], unique = true),
        Index(value = ["lastOpenedAt"]),
        Index(value = ["isFavorite"])
    ]
)
data class DocumentRecordEntity(
    @PrimaryKey val id: String,
    val uriString: String,
    val displayName: String,
    val extension: String,
    val mimeType: String,
    val formatId: String,
    val category: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val lastOpenedAt: Long,
    val addedAt: Long,
    val isFavorite: Boolean = false,
    val isInRecent: Boolean = true,
    val currentPage: Int = 0,
    val totalPages: Int = 1,
    val readingProgress: Float = 0f,
    val isSampleAsset: Boolean = false,
    val sampleAssetName: String? = null,
    val author: String? = null,
    val title: String? = null,
    val folderName: String = "General",
    val checksumSha256: String = "",
    val wordCount: Int = 0
)

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["documentId"])]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: String,
    val documentName: String,
    val pageIndex: Int,
    val label: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "annotations",
    indices = [Index(value = ["documentId"]), Index(value = ["documentId", "pageIndex"])]
)
data class AnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: String,
    val pageIndex: Int,
    val type: String, // HIGHLIGHT, UNDERLINE, STRIKE, NOTE, DRAW, SHAPE_RECT, SHAPE_ARROW, SIGNATURE, REDACT
    val colorHex: String = "#FDE047",
    val text: String = "",
    val pathData: String = "", // Serialized normalized points "x,y;x,y"
    val xFrac: Float = 0.1f,
    val yFrac: Float = 0.1f,
    val wFrac: Float = 0.3f,
    val hFrac: Float = 0.06f,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "folders",
    indices = [Index(value = ["name"], unique = true)]
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)
