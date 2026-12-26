package com.example.engine.modules

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.text.AnnotatedString
import com.example.engine.DocumentContent
import com.example.engine.DocumentFormat
import com.example.engine.DocumentMetadata
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSession
import com.example.engine.DocumentSource
import com.example.engine.ImagePageData
import com.example.engine.RichBlock
import com.example.engine.SearchHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.util.zip.ZipFile

class ProprietaryEngine : DocumentRendererModule {
    override fun supports(format: DocumentFormat): Boolean = format in listOf(
        DocumentFormat.APPLE_IWORK,
        DocumentFormat.VISIO,
        DocumentFormat.PROPRIETARY_OTHER,
        DocumentFormat.KFX,
        DocumentFormat.UNKNOWN
    )

    override suspend fun open(
        context: Context,
        source: DocumentSource,
        password: String?
    ): DocumentOpenResult = withContext(Dispatchers.IO) {
        when (source.format) {
            DocumentFormat.APPLE_IWORK -> openIwork(context, source)
            DocumentFormat.VISIO -> openVisio(context, source)
            else -> DocumentOpenResult.Success(
                DocumentSession(
                    source = source,
                    metadata = DocumentMetadata(
                        pageCount = 1,
                        isDrmProtected = source.format == DocumentFormat.KFX,
                        extraAttributes = mapOf("Format" to source.format.displayName)
                    ),
                    content = DocumentContent.UnsupportedContent(
                        format = source.format,
                        reason = source.format.description,
                        canOpenExternally = true
                    ),
                    searchProvider = { emptyList() }
                )
            )
        }
    }

    private fun openIwork(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, source.extension)
            ?: return unsupportedResult(source, "Could not inspect iWork package.")
        return try {
            ZipFile(tempFile).use { zip ->
                val previewEntry = zip.getEntry("QuickLook/Preview.jpg")
                    ?: zip.getEntry("QuickLook/Thumbnail.jpg")
                if (previewEntry != null) {
                    val bytes = zip.getInputStream(previewEntry).use { it.readBytes() }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp != null) {
                        return DocumentOpenResult.Success(
                            DocumentSession(
                                source = source,
                                metadata = DocumentMetadata(
                                    pageCount = 1,
                                    extraAttributes = mapOf("Source" to "Apple iWork QuickLook Preview")
                                ),
                                content = DocumentContent.ImageContent(
                                    pages = listOf(ImagePageData(0, bmp.width, bmp.height, bmp)),
                                    exifSummary = mapOf("Note" to "Rendering embedded QuickLook preview from ${source.displayName}")
                                ),
                                searchProvider = { emptyList() },
                                onClose = { bmp.recycle() }
                            )
                        )
                    }
                }
                unsupportedResult(
                    source,
                    "This Apple iWork (${source.extension.uppercase()}) document does not contain a QuickLook preview image."
                )
            }
        } catch (_: Throwable) {
            unsupportedResult(source, source.format.description)
        } finally {
            tempFile.delete()
        }
    }

    private fun openVisio(context: Context, source: DocumentSource): DocumentOpenResult {
        if (source.extension.equals("vsd", true)) {
            return unsupportedResult(source, "Legacy binary .vsd drawings require Microsoft Visio or LibreOffice Draw.")
        }
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "vsdx")
            ?: return unsupportedResult(source, "Could not inspect Visio package.")
        return try {
            ZipFile(tempFile).use { zip ->
                val blocks = mutableListOf<RichBlock>()
                val pages = zip.entries().toList()
                    .filter { it.name.startsWith("visio/pages/page") && it.name.endsWith(".xml") }
                    .sortedBy { it.name }
                pages.forEachIndexed { idx, entry ->
                    val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
                    val texts = extractVisioTexts(xml)
                    blocks.add(RichBlock.Heading(2, AnnotatedString("Diagram Page ${idx + 1}"), "Diagram Page ${idx + 1}"))
                    if (texts.isEmpty()) {
                        blocks.add(RichBlock.Paragraph(AnnotatedString("(No shape text on this page)"), "(No shape text on this page)"))
                    } else {
                        blocks.add(RichBlock.BulletList(texts.map { AnnotatedString(it) }))
                    }
                }
                if (blocks.isEmpty()) {
                    return unsupportedResult(source, "No readable Visio XML pages found in ${source.displayName}.")
                }
                DocumentOpenResult.Success(
                    DocumentSession(
                        source = source,
                        metadata = DocumentMetadata(
                            pageCount = pages.size,
                            extraAttributes = mapOf("Visio Pages" to pages.size.toString())
                        ),
                        content = DocumentContent.RichDocumentContent(
                            blocks = blocks,
                            rawPlainText = HtmlContentParser.blocksToPlainText(blocks)
                        ),
                        searchProvider = { q ->
                            blocks.mapIndexedNotNull { i, b ->
                                val t = HtmlContentParser.blocksToPlainText(listOf(b))
                                if (t.contains(q, true)) SearchHit(i, "Page", t.take(100)) else null
                            }
                        }
                    )
                )
            }
        } catch (_: Throwable) {
            unsupportedResult(source, source.format.description)
        } finally {
            tempFile.delete()
        }
    }

    private fun extractVisioTexts(xml: String): List<String> {
        val list = mutableListOf<String>()
        runCatching {
            val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var inText = false
            val sb = StringBuilder()
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                val tag = p.name?.substringAfter(':') ?: ""
                when (ev) {
                    XmlPullParser.START_TAG -> if (tag == "Text") {
                        inText = true
                        sb.clear()
                    }
                    XmlPullParser.TEXT -> if (inText) sb.append(p.text ?: "")
                    XmlPullParser.END_TAG -> if (tag == "Text") {
                        val t = sb.toString().trim()
                        if (t.isNotEmpty()) list.add(t)
                        inText = false
                    }
                }
                ev = p.next()
            }
        }
        return list
    }

    private fun unsupportedResult(source: DocumentSource, reason: String): DocumentOpenResult {
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(pageCount = 1),
                content = DocumentContent.UnsupportedContent(
                    format = source.format,
                    reason = reason,
                    canOpenExternally = true
                ),
                searchProvider = { emptyList() }
            )
        )
    }
}
