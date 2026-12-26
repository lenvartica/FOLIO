package com.example.engine

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.text.AnnotatedString

data class DocumentSource(
    val id: String,
    val uri: Uri,
    val displayName: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val format: DocumentFormat,
    val isSampleAsset: Boolean = false,
    val sampleAssetName: String? = null
)

data class DocumentStats(
    val wordCount: Int = 0,
    val characterCount: Int = 0,
    val pageCount: Int = 1,
    val estimatedReadingMinutes: Int = 1,
    val tableCount: Int = 0,
    val imageCount: Int = 0,
    val detectedLanguage: String = "Unknown",
    val sha256Checksum: String = "",
    val embeddedFonts: List<String> = emptyList(),
    val healthWarnings: List<String> = emptyList()
)

data class DocumentMetadata(
    val title: String? = null,
    val author: String? = null,
    val subject: String? = null,
    val creator: String? = null,
    val producer: String? = null,
    val pageCount: Int = 1,
    val isEncrypted: Boolean = false,
    val hasDigitalSignature: Boolean = false,
    val hasMacrosStripped: Boolean = false,
    val isDrmProtected: Boolean = false,
    val encoding: String? = null,
    val stats: DocumentStats = DocumentStats(pageCount = pageCount),
    val extraAttributes: Map<String, String> = emptyMap()
)

data class OutlineItem(
    val title: String,
    val targetIndex: Int,
    val level: Int = 0
)

data class SearchHit(
    val sectionIndex: Int,
    val sectionLabel: String,
    val snippet: String,
    val matchCount: Int = 1
)

sealed interface DocumentContent {
    data class PdfContent(
        val pageCount: Int,
        val pageTexts: List<String>,
        val outline: List<OutlineItem>,
        val tempPdfPath: String? = null,
        val isScannedLikely: Boolean = false,
        val embeddedFonts: List<String> = emptyList(),
        val renderPage: suspend (pageIndex: Int, widthPx: Int, rotationDegrees: Int) -> Bitmap?
    ) : DocumentContent

    data class RichDocumentContent(
        val blocks: List<RichBlock>,
        val headers: List<String> = emptyList(),
        val footers: List<String> = emptyList(),
        val outline: List<OutlineItem> = emptyList(),
        val mediaImages: Map<String, ByteArray> = emptyMap(),
        val rawPlainText: String = ""
    ) : DocumentContent

    data class SpreadsheetContent(
        val sheets: List<SpreadsheetSheet>,
        val notes: List<String> = emptyList()
    ) : DocumentContent

    data class PresentationContent(
        val slides: List<PresentationSlide>,
        val slideWidthPt: Float = 720f,
        val slideHeightPt: Float = 540f
    ) : DocumentContent

    data class EbookContent(
        val title: String,
        val author: String?,
        val coverImageBytes: ByteArray?,
        val chapters: List<EbookChapter>,
        val mediaImages: Map<String, ByteArray> = emptyMap(),
        val isComicPages: Boolean = false,
        val comicPages: List<ByteArray> = emptyList()
    ) : DocumentContent

    data class TextCodeContent(
        val lines: List<String>,
        val highlightedLines: List<AnnotatedString> = emptyList(),
        val highlightedText: AnnotatedString,
        val isMarkdown: Boolean = false,
        val markdownBlocks: List<RichBlock> = emptyList(),
        val outline: List<OutlineItem> = emptyList(),
        val languageLabel: String = "Plain Text"
    ) : DocumentContent

    data class ImageContent(
        val pages: List<ImagePageData>,
        val isAnimatedGif: Boolean = false,
        val isSvg: Boolean = false,
        val svgText: String? = null,
        val sourceUri: Uri? = null,
        val exifSummary: Map<String, String> = emptyMap()
    ) : DocumentContent

    data class ArchiveContent(
        val archiveName: String,
        val archiveType: String,
        val entries: List<ArchiveEntryItem>,
        val totalUncompressedBytes: Long,
        val warningMessage: String? = null,
        val extractEntryBytes: suspend (entryPath: String) -> ByteArray?
    ) : DocumentContent

    data class UnsupportedContent(
        val format: DocumentFormat,
        val reason: String,
        val extractedPreviewText: String? = null,
        val canOpenExternally: Boolean = true
    ) : DocumentContent
}

sealed interface RichBlock {
    data class Heading(val level: Int, val text: AnnotatedString, val plainText: String) : RichBlock
    data class Paragraph(val text: AnnotatedString, val plainText: String, val isQuote: Boolean = false) : RichBlock
    data class BulletList(val items: List<AnnotatedString>, val ordered: Boolean = false) : RichBlock
    data class TableBlock(val rows: List<List<String>>, val hasHeaderRow: Boolean = true) : RichBlock
    data class CodeBlock(val language: String, val code: String) : RichBlock
    data class ImageBlock(val mediaKey: String, val caption: String = "") : RichBlock
    data class HyperlinkBlock(val label: String, val url: String) : RichBlock
    data object Divider : RichBlock
}

data class SpreadsheetCell(
    val row: Int,
    val col: Int,
    val displayValue: String,
    val formula: String? = null,
    val isHeader: Boolean = false,
    val isNumeric: Boolean = false,
    val isBold: Boolean = false,
    val backgroundColorHex: String? = null,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val isCoveredByMerge: Boolean = false
)

data class SpreadsheetSheet(
    val name: String,
    val rowCount: Int,
    val colCount: Int,
    val rows: List<List<SpreadsheetCell>>,
    val frozenRows: Int = 0,
    val frozenCols: Int = 0,
    val mergedInfo: List<String> = emptyList()
)

data class SlideElement(
    val text: String,
    val isTitle: Boolean = false,
    val xFraction: Float = 0.06f,
    val yFraction: Float = 0.1f,
    val widthFraction: Float = 0.88f,
    val heightFraction: Float = 0.2f,
    val textColorHex: String? = null,
    val fillColorHex: String? = null,
    val imageBytes: ByteArray? = null,
    val tableRows: List<List<String>> = emptyList()
)

data class PresentationSlide(
    val index: Int,
    val title: String,
    val elements: List<SlideElement>,
    val backgroundHex: String? = null,
    val notes: String = ""
)

data class EbookChapter(
    val index: Int,
    val title: String,
    val blocks: List<RichBlock>,
    val plainText: String
)

data class ImagePageData(
    val index: Int,
    val width: Int,
    val height: Int,
    val bitmap: Bitmap? = null
)

data class ArchiveEntryItem(
    val path: String,
    val name: String,
    val parentDir: String,
    val isDirectory: Boolean,
    val uncompressedSize: Long,
    val compressedSize: Long,
    val extension: String,
    val isSupportedDocument: Boolean
)

sealed interface DocumentOpenResult {
    data class Success(val session: DocumentSession) : DocumentOpenResult
    data class PasswordRequired(val message: String) : DocumentOpenResult
    data class Error(val message: String, val unsupportedFormat: DocumentFormat? = null) : DocumentOpenResult
}

class DocumentSession(
    val source: DocumentSource,
    val metadata: DocumentMetadata,
    val content: DocumentContent,
    private val searchProvider: (String) -> List<SearchHit>,
    private val onClose: () -> Unit = {}
) {
    fun search(query: String): List<SearchHit> {
        if (query.isBlank()) return emptyList()
        return searchProvider(query.trim())
    }

    fun extractPlainText(maxChars: Int = 24000): String {
        val raw = when (val c = content) {
            is DocumentContent.PdfContent -> c.pageTexts.mapIndexed { idx, t ->
                if (t.isBlank()) "" else "--- Page ${idx + 1} ---\n$t"
            }.filter { it.isNotBlank() }.joinToString("\n\n")
            is DocumentContent.RichDocumentContent -> c.rawPlainText
            is DocumentContent.SpreadsheetContent -> c.sheets.joinToString("\n\n") { sheet ->
                "Sheet: ${sheet.name}\n" + sheet.rows.take(120).joinToString("\n") { r ->
                    r.joinToString(" | ") { it.displayValue }
                }
            }
            is DocumentContent.PresentationContent -> c.slides.joinToString("\n\n") { s ->
                "Slide ${s.index + 1}: ${s.title}\n" + s.elements.joinToString("\n") { el ->
                    if (el.tableRows.isNotEmpty()) el.tableRows.joinToString("\n") { it.joinToString(" | ") }
                    else el.text
                } + if (s.notes.isNotBlank()) "\nNotes: ${s.notes}" else ""
            }
            is DocumentContent.EbookContent -> c.chapters.joinToString("\n\n") { ch ->
                "Chapter ${ch.index + 1}: ${ch.title}\n${ch.plainText}"
            }
            is DocumentContent.TextCodeContent -> c.lines.joinToString("\n")
            is DocumentContent.ArchiveContent -> c.entries.joinToString("\n") { it.path }
            else -> ""
        }
        return raw.take(maxChars)
    }

    fun close() {
        onClose()
    }
}

object DocumentIntelligence {
    fun computeStats(
        text: String,
        pageCount: Int,
        tableCount: Int = 0,
        imageCount: Int = 0,
        embeddedFonts: List<String> = emptyList(),
        checksum: String = "",
        warnings: List<String> = emptyList()
    ): DocumentStats {
        val trimmed = text.trim()
        val words = if (trimmed.isEmpty()) 0 else trimmed.split(Regex("\\s+")).count { it.isNotBlank() }
        val chars = trimmed.length
        val readMins = maxOf(1, (words + 199) / 200)
        val lang = detectLanguage(trimmed)
        return DocumentStats(
            wordCount = words,
            characterCount = chars,
            pageCount = maxOf(1, pageCount),
            estimatedReadingMinutes = readMins,
            tableCount = tableCount,
            imageCount = imageCount,
            detectedLanguage = lang,
            sha256Checksum = checksum,
            embeddedFonts = embeddedFonts.distinct().take(20),
            healthWarnings = warnings
        )
    }

    fun detectLanguage(sample: String): String {
        if (sample.length < 20) return "Undetermined"
        val lower = " " + sample.take(2000).lowercase() + " "
        val sw = listOf(" na ", " ya ", " kwa ", " ni ", " wa ", " katika ").count { it in lower }
        val en = listOf(" the ", " and ", " is ", " of ", " to ", " in ", " for ").count { it in lower }
        val fr = listOf(" le ", " la ", " les ", " de ", " et ", " des ", " est ").count { it in lower }
        val es = listOf(" el ", " la ", " los ", " de ", " y ", " que ", " es ").count { it in lower }
        val de = listOf(" der ", " die ", " das ", " und ", " ist ", " für ").count { it in lower }
        val best = listOf("Swahili" to sw, "English" to en, "French" to fr, "Spanish" to es, "German" to de)
            .maxByOrNull { it.second }
        return if (best != null && best.second >= 2) best.first else if (sample.any { it in '\u0600'..'\u06FF' }) "Arabic"
        else if (sample.any { it in '\u4E00'..'\u9FFF' }) "Chinese"
        else "English / Latin"
    }
}
