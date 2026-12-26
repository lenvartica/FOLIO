package com.example.engine.modules

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.engine.DocumentContent
import com.example.engine.DocumentFormat
import com.example.engine.DocumentIntelligence
import com.example.engine.DocumentMetadata
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSession
import com.example.engine.DocumentSource
import com.example.engine.OutlineItem
import com.example.engine.RichBlock
import com.example.engine.SearchHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.util.zip.ZipFile

class WordEngine : DocumentRendererModule {
    override fun supports(format: DocumentFormat): Boolean =
        format in listOf(DocumentFormat.DOCX, DocumentFormat.DOC, DocumentFormat.ODT, DocumentFormat.RTF)

    override suspend fun open(
        context: Context,
        source: DocumentSource,
        password: String?
    ): DocumentOpenResult = withContext(Dispatchers.IO) {
        when (source.format) {
            DocumentFormat.DOCX -> parseDocx(context, source)
            DocumentFormat.ODT -> parseOdt(context, source)
            DocumentFormat.DOC -> parseLegacyDoc(context, source)
            DocumentFormat.RTF -> parseRtf(context, source)
            else -> DocumentOpenResult.Error("Unsupported Word format.")
        }
    }

    private fun parseDocx(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "docx")
            ?: return DocumentOpenResult.Error("Could not read DOCX file.")
        return try {
            ZipFile(tempFile).use { zip ->
                val docEntry = zip.getEntry("word/document.xml")
                    ?: return DocumentOpenResult.Error("Invalid DOCX: missing word/document.xml")

                val hasMacros = zip.getEntry("word/vbaProject.bin") != null
                val rels = parseRelationships(zip, "word/_rels/document.xml.rels")
                val coreProps = parseCoreProperties(zip)
                val mediaImages = mutableMapOf<String, ByteArray>()
                zip.entries().asSequence().forEach { e ->
                    if (!e.isDirectory && e.name.startsWith("word/media/") && e.size in 1..(10 * 1024 * 1024)) {
                        val bytes = zip.getInputStream(e).use { it.readBytes() }
                        mediaImages[e.name] = bytes
                        mediaImages[e.name.substringAfterLast('/')] = bytes
                    }
                }

                val headers = mutableListOf<String>()
                val footers = mutableListOf<String>()
                zip.entries().asSequence().forEach { e ->
                    if (e.name.startsWith("word/header") && e.name.endsWith(".xml")) {
                        val txt = extractSimpleXmlText(zip.getInputStream(e).bufferedReader(Charsets.UTF_8).readText())
                        if (txt.isNotBlank()) headers.add(txt)
                    } else if (e.name.startsWith("word/footer") && e.name.endsWith(".xml")) {
                        val txt = extractSimpleXmlText(zip.getInputStream(e).bufferedReader(Charsets.UTF_8).readText())
                        if (txt.isNotBlank()) footers.add(txt)
                    }
                }

                val docXml = zip.getInputStream(docEntry).bufferedReader(Charsets.UTF_8).readText()
                val blocks = mutableListOf<RichBlock>()
                val outline = mutableListOf<OutlineItem>()
                parseWordDocumentXml(docXml, rels, blocks, outline)

                val plainText = blocks.joinToString("\n") { blockPlainText(it) }
                val tableCount = blocks.count { it is RichBlock.TableBlock }
                val stats = DocumentIntelligence.computeStats(
                    text = plainText,
                    pageCount = maxOf(1, blocks.size / 18),
                    tableCount = tableCount,
                    imageCount = mediaImages.size / 2,
                    warnings = if (hasMacros) listOf("DOCM macros detected and disabled for security.") else emptyList()
                )
                val metadata = DocumentMetadata(
                    title = coreProps["title"],
                    author = coreProps["creator"],
                    subject = coreProps["subject"],
                    pageCount = stats.pageCount,
                    hasMacrosStripped = hasMacros,
                    stats = stats,
                    extraAttributes = buildMap {
                        put("Blocks", blocks.size.toString())
                        if (tableCount > 0) put("Tables", tableCount.toString())
                        if (mediaImages.isNotEmpty()) put("Embedded Media", "${mediaImages.size / 2} image(s)")
                        if (hasMacros) put("Macro Security", "Macros disabled & ignored")
                    }
                )
                buildSuccessSession(
                    source = source,
                    metadata = metadata,
                    content = DocumentContent.RichDocumentContent(
                        blocks = blocks,
                        headers = headers,
                        footers = footers,
                        outline = outline,
                        mediaImages = mediaImages,
                        rawPlainText = plainText
                    )
                )
            }
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to parse DOCX: ${t.message}")
        } finally {
            tempFile.delete()
        }
    }

    private fun parseWordDocumentXml(
        xml: String,
        rels: Map<String, Pair<String, String>>,
        blocks: MutableList<RichBlock>,
        outline: MutableList<OutlineItem>
    ) {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser().apply { setInput(StringReader(xml)) }

        var tableDepth = 0
        val tableRows = mutableListOf<MutableList<String>>()
        var currentRow = mutableListOf<String>()
        var inCell = false
        val cellText = StringBuilder()

        var inParagraph = false
        var pStyle = ""
        var isListItem = false
        var listBuffer = mutableListOf<AnnotatedString>()
        var pBuilder = AnnotatedString.Builder()
        var pPlain = StringBuilder()
        val pLinks = mutableListOf<Pair<String, String>>()

        var inRun = false
        var rBold = false
        var rItalic = false
        var rUnderline = false
        var rStrike = false
        var rColorHex: String? = null
        var inText = false
        var activeLinkUrl: String? = null
        var activeLinkLabel = StringBuilder()

        fun flushListIfAny() {
            if (listBuffer.isNotEmpty()) {
                blocks.add(RichBlock.BulletList(listBuffer.toList(), ordered = false))
                listBuffer = mutableListOf()
            }
        }

        fun resolveWordTarget(raw: String): String {
            val cleaned = raw.replace('\\', '/').removePrefix("/")
            return when {
                cleaned.startsWith("word/") -> cleaned
                cleaned.startsWith("../") -> cleaned.removePrefix("../")
                else -> "word/$cleaned"
            }
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "tbl" -> {
                        if (tableDepth == 0) {
                            flushListIfAny()
                            tableRows.clear()
                        }
                        tableDepth++
                    }
                    "tr" -> if (tableDepth == 1) currentRow = mutableListOf()
                    "tc" -> if (tableDepth == 1) {
                        inCell = true
                        cellText.clear()
                    }
                    "p" -> if (tableDepth == 0) {
                        inParagraph = true
                        pStyle = ""
                        isListItem = false
                        pBuilder = AnnotatedString.Builder()
                        pPlain = StringBuilder()
                        pLinks.clear()
                    } else if (inCell && cellText.isNotEmpty()) {
                        cellText.append(" ")
                    }
                    "pStyle" -> if (inParagraph) {
                        pStyle = parser.getAttributeValue(null, "w:val")
                            ?: parser.getAttributeValue(null, "val")
                            ?: ""
                    }
                    "numPr" -> if (inParagraph) isListItem = true
                    "hyperlink" -> if (inParagraph) {
                        val rId = parser.getAttributeValue(null, "r:id") ?: parser.getAttributeValue(null, "id")
                        activeLinkUrl = rId?.let { rels[it]?.second }
                        activeLinkLabel = StringBuilder()
                    }
                    "r" -> if (inParagraph) {
                        inRun = true
                        rBold = false; rItalic = false; rUnderline = false; rStrike = false; rColorHex = null
                    }
                    "b" -> if (inRun) {
                        val v = parser.getAttributeValue(null, "w:val") ?: parser.getAttributeValue(null, "val")
                        rBold = v != "0" && v != "false"
                    }
                    "i" -> if (inRun) {
                        val v = parser.getAttributeValue(null, "w:val") ?: parser.getAttributeValue(null, "val")
                        rItalic = v != "0" && v != "false"
                    }
                    "u" -> if (inRun) {
                        val v = parser.getAttributeValue(null, "w:val") ?: parser.getAttributeValue(null, "val")
                        rUnderline = v != "none"
                    }
                    "strike" -> if (inRun) rStrike = true
                    "color" -> if (inRun) {
                        val v = parser.getAttributeValue(null, "w:val") ?: parser.getAttributeValue(null, "val")
                        if (!v.isNullOrBlank() && v.length == 6 && !v.equals("auto", true)) {
                            rColorHex = v
                        }
                    }
                    "t", "delText", "instrText" -> {
                        if (tag != "instrText") inText = true
                    }
                    "tab" -> if (inParagraph) {
                        pBuilder.append("    "); pPlain.append("    ")
                    } else if (inCell) {
                        cellText.append("  ")
                    }
                    "br", "cr" -> if (inParagraph) {
                        pBuilder.append("\n"); pPlain.append("\n")
                    } else if (inCell) {
                        cellText.append("\n")
                    }
                    "blip", "imagedata" -> if (tableDepth == 0) {
                        val embedId = parser.getAttributeValue(null, "r:embed")
                            ?: parser.getAttributeValue(null, "embed")
                            ?: parser.getAttributeValue(null, "r:id")
                        val target = embedId?.let { rels[it]?.second }
                        if (!target.isNullOrBlank()) {
                            flushListIfAny()
                            blocks.add(RichBlock.ImageBlock(mediaKey = resolveWordTarget(target)))
                        }
                    }
                }

                XmlPullParser.TEXT -> if (inText) {
                    val txt = parser.text ?: ""
                    if (tableDepth > 0 && inCell) {
                        cellText.append(txt)
                    } else if (inParagraph) {
                        val parsedColor = rColorHex?.let {
                            runCatching { Color(android.graphics.Color.parseColor("#$it")) }.getOrNull()
                        }
                        val style = SpanStyle(
                            fontWeight = if (rBold) FontWeight.Bold else null,
                            fontStyle = if (rItalic) FontStyle.Italic else null,
                            color = if (activeLinkUrl != null) Color(0xFF2563EB) else parsedColor ?: Color.Unspecified,
                            textDecoration = when {
                                activeLinkUrl != null || rUnderline -> TextDecoration.Underline
                                rStrike -> TextDecoration.LineThrough
                                else -> null
                            }
                        )
                        val start = pBuilder.length
                        pBuilder.append(txt)
                        pBuilder.addStyle(style, start, pBuilder.length)
                        pPlain.append(txt)
                        if (activeLinkUrl != null) activeLinkLabel.append(txt)
                    }
                }

                XmlPullParser.END_TAG -> when (tag) {
                    "t", "delText" -> inText = false
                    "r" -> inRun = false
                    "hyperlink" -> {
                        val url = activeLinkUrl
                        val label = activeLinkLabel.toString().trim()
                        if (!url.isNullOrBlank() && label.isNotBlank() && url.startsWith("http", true)) {
                            pLinks.add(label to url)
                        }
                        activeLinkUrl = null
                    }
                    "tc" -> if (tableDepth == 1 && inCell) {
                        currentRow.add(cellText.toString().trim())
                        inCell = false
                    }
                    "tr" -> if (tableDepth == 1 && currentRow.isNotEmpty()) {
                        tableRows.add(currentRow)
                    }
                    "tbl" -> {
                        tableDepth = (tableDepth - 1).coerceAtLeast(0)
                        if (tableDepth == 0 && tableRows.isNotEmpty()) {
                            blocks.add(RichBlock.TableBlock(tableRows.map { it.toList() }))
                        }
                    }
                    "p" -> if (tableDepth == 0 && inParagraph) {
                        inParagraph = false
                        val plain = pPlain.toString().trim()
                        val annotated = pBuilder.toAnnotatedString()
                        if (plain.isNotEmpty()) {
                            val normStyle = pStyle.lowercase().replace(" ", "")
                            val headingLevel = when {
                                normStyle == "title" -> 1
                                normStyle == "subtitle" -> 2
                                normStyle.startsWith("heading") ->
                                    normStyle.removePrefix("heading").toIntOrNull()?.coerceIn(1, 4) ?: 2
                                normStyle.matches(Regex("[1-4]")) -> normStyle.toInt()
                                else -> 0
                            }
                            val isQuote = normStyle.contains("quote")
                            when {
                                headingLevel > 0 -> {
                                    flushListIfAny()
                                    outline.add(OutlineItem(title = plain, targetIndex = blocks.size, level = headingLevel - 1))
                                    blocks.add(RichBlock.Heading(headingLevel, annotated, plain))
                                }
                                isListItem -> listBuffer.add(annotated)
                                else -> {
                                    flushListIfAny()
                                    blocks.add(RichBlock.Paragraph(annotated, plain, isQuote = isQuote))
                                }
                            }
                            pLinks.forEach { (label, url) ->
                                blocks.add(RichBlock.HyperlinkBlock(label, url))
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        flushListIfAny()
    }

    private fun parseOdt(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "odt")
            ?: return DocumentOpenResult.Error("Could not read ODT file.")
        return try {
            ZipFile(tempFile).use { zip ->
                val contentEntry = zip.getEntry("content.xml")
                    ?: return DocumentOpenResult.Error("Invalid OpenDocument Text: missing content.xml")
                val mediaImages = mutableMapOf<String, ByteArray>()
                zip.entries().asSequence().forEach { e ->
                    if (!e.isDirectory && e.name.startsWith("Pictures/") && e.size in 1..(8 * 1024 * 1024)) {
                        mediaImages[e.name] = zip.getInputStream(e).use { it.readBytes() }
                    }
                }

                val xml = zip.getInputStream(contentEntry).bufferedReader(Charsets.UTF_8).readText()
                val blocks = mutableListOf<RichBlock>()
                val outline = mutableListOf<OutlineItem>()

                val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
                parser.setInput(StringReader(xml))
                var inP = false
                var isHeading = false
                var headingLvl = 2
                var inTable = false
                val tableRows = mutableListOf<MutableList<String>>()
                var curRow = mutableListOf<String>()
                var inCell = false
                var inList = false
                val listItems = mutableListOf<AnnotatedString>()
                val sb = StringBuilder()

                fun flushList() {
                    if (listItems.isNotEmpty()) {
                        blocks.add(RichBlock.BulletList(listItems.toList()))
                        listItems.clear()
                    }
                }

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (event) {
                        XmlPullParser.START_TAG -> when (tag) {
                            "table" -> { flushList(); inTable = true; tableRows.clear() }
                            "table-row" -> if (inTable) curRow = mutableListOf()
                            "table-cell" -> if (inTable) { inCell = true; sb.clear() }
                            "list" -> inList = true
                            "h" -> if (!inTable) {
                                flushList()
                                inP = true; isHeading = true
                                headingLvl = parser.getAttributeValue(null, "text:outline-level")?.toIntOrNull()?.coerceIn(1, 4) ?: 2
                                sb.clear()
                            }
                            "p" -> if (!inTable) {
                                inP = true; isHeading = false; sb.clear()
                            } else if (inCell && sb.isNotEmpty()) {
                                sb.append(" ")
                            }
                            "s" -> sb.append(' ')
                            "tab" -> sb.append("    ")
                            "line-break" -> sb.append('\n')
                            "image" -> {
                                val href = parser.getAttributeValue(null, "xlink:href")
                                if (!href.isNullOrBlank()) {
                                    blocks.add(RichBlock.ImageBlock(mediaKey = href))
                                }
                            }
                        }
                        XmlPullParser.TEXT -> if (inP || inCell) sb.append(parser.text ?: "")
                        XmlPullParser.END_TAG -> when (tag) {
                            "table-cell" -> if (inTable && inCell) {
                                curRow.add(sb.toString().trim()); inCell = false
                            }
                            "table-row" -> if (inTable && curRow.isNotEmpty()) tableRows.add(curRow)
                            "table" -> if (inTable) {
                                inTable = false
                                if (tableRows.isNotEmpty()) blocks.add(RichBlock.TableBlock(tableRows.map { it.toList() }))
                            }
                            "list" -> { flushList(); inList = false }
                            "h", "p" -> if (!inTable && inP) {
                                val text = sb.toString().trim()
                                if (text.isNotEmpty()) {
                                    when {
                                        isHeading -> {
                                            outline.add(OutlineItem(text, blocks.size, headingLvl - 1))
                                            blocks.add(RichBlock.Heading(headingLvl, AnnotatedString(text), text))
                                        }
                                        inList -> listItems.add(AnnotatedString(text))
                                        else -> blocks.add(RichBlock.Paragraph(AnnotatedString(text), text))
                                    }
                                }
                                inP = false
                            }
                        }
                    }
                    event = parser.next()
                }
                flushList()

                val plainText = blocks.joinToString("\n") { blockPlainText(it) }
                val stats = DocumentIntelligence.computeStats(
                    text = plainText,
                    pageCount = maxOf(1, blocks.size / 18),
                    tableCount = blocks.count { it is RichBlock.TableBlock },
                    imageCount = mediaImages.size
                )
                buildSuccessSession(
                    source = source,
                    metadata = DocumentMetadata(pageCount = stats.pageCount, stats = stats),
                    content = DocumentContent.RichDocumentContent(
                        blocks = blocks,
                        outline = outline,
                        mediaImages = mediaImages,
                        rawPlainText = plainText
                    )
                )
            }
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to parse ODT: ${t.message}")
        } finally {
            tempFile.delete()
        }
    }

    private fun parseLegacyDoc(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source)
            ?: return DocumentOpenResult.Error("Unable to read DOC file.")
        val (paragraphs, hasMacros) = Ole2BinaryParser.extractLegacyDocParagraphs(bytes)
        if (paragraphs.isEmpty()) {
            return DocumentOpenResult.Error(
                "This legacy binary .doc file uses complex fast-saved or encrypted records that could not be decoded cleanly.",
                DocumentFormat.DOC
            )
        }
        val blocks = paragraphs.map { RichBlock.Paragraph(AnnotatedString(it), it) }
        val plainText = paragraphs.joinToString("\n")
        val stats = DocumentIntelligence.computeStats(plainText, maxOf(1, blocks.size / 20))
        return buildSuccessSession(
            source = source,
            metadata = DocumentMetadata(
                pageCount = stats.pageCount,
                hasMacrosStripped = hasMacros,
                stats = stats,
                extraAttributes = mapOf("Parser" to "OLE2 Piece-Table (UTF-16LE / CP1252, Macros Disabled)")
            ),
            content = DocumentContent.RichDocumentContent(blocks = blocks, rawPlainText = plainText)
        )
    }

    private fun parseRtf(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source)
            ?: return DocumentOpenResult.Error("Unable to read RTF file.")
        val raw = String(bytes, Charsets.ISO_8859_1)
        val paragraphs = decodeRtfToParagraphs(raw)
        val blocks = paragraphs.map { (text, bold, italic) ->
            val styled = buildAnnotatedString {
                val s = length
                append(text)
                addStyle(
                    SpanStyle(
                        fontWeight = if (bold) FontWeight.Bold else null,
                        fontStyle = if (italic) FontStyle.Italic else null
                    ),
                    s, length
                )
            }
            RichBlock.Paragraph(styled, text)
        }
        val plainText = paragraphs.joinToString("\n") { it.first }
        val stats = DocumentIntelligence.computeStats(plainText, maxOf(1, blocks.size / 20))
        return buildSuccessSession(
            source = source,
            metadata = DocumentMetadata(pageCount = stats.pageCount, stats = stats),
            content = DocumentContent.RichDocumentContent(blocks = blocks, rawPlainText = plainText)
        )
    }

    private fun decodeRtfToParagraphs(rtf: String): List<Triple<String, Boolean, Boolean>> {
        val result = mutableListOf<Triple<String, Boolean, Boolean>>()
        val current = StringBuilder()
        var bold = false; var italic = false; var curBold = false; var curItalic = false
        var skipDepth = 0; var depth = 0; var i = 0; var ucSkip = 1
        val skipDestinations = setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "header", "footer", "themedata", "datastore")

        while (i < rtf.length) {
            when (val c = rtf[i]) {
                '{' -> { depth++; i++ }
                '}' -> {
                    if (skipDepth == depth) skipDepth = 0
                    depth = (depth - 1).coerceAtLeast(0)
                    i++
                }
                '\\' -> {
                    i++
                    if (i >= rtf.length) break
                    val next = rtf[i]
                    if (next == '\'' && i + 2 < rtf.length) {
                        val hex = rtf.substring(i + 1, i + 3).toIntOrNull(16)
                        if (hex != null && skipDepth == 0) current.append(hex.toChar())
                        i += 3
                    } else if (next == '\\' || next == '{' || next == '}') {
                        if (skipDepth == 0) current.append(next); i++
                    } else if (next == '*') {
                        if (skipDepth == 0) skipDepth = depth; i++
                    } else if (next == '~') {
                        if (skipDepth == 0) current.append(' '); i++
                    } else {
                        val wordStart = i
                        while (i < rtf.length && rtf[i].isLetter()) i++
                        val word = rtf.substring(wordStart, i)
                        val paramStart = i
                        if (i < rtf.length && (rtf[i] == '-' || rtf[i].isDigit())) {
                            i++; while (i < rtf.length && rtf[i].isDigit()) i++
                        }
                        val param = rtf.substring(paramStart, i)
                        if (i < rtf.length && rtf[i] == ' ') i++

                        if (word in skipDestinations && skipDepth == 0) {
                            skipDepth = depth
                        } else if (skipDepth == 0) {
                            when (word) {
                                "uc" -> ucSkip = param.toIntOrNull()?.coerceIn(0, 4) ?: 1
                                "u" -> {
                                    val code = param.toIntOrNull()
                                    if (code != null) {
                                        val ch = if (code < 0) (code + 65536).toChar() else code.toChar()
                                        current.append(ch)
                                    }
                                    repeat(ucSkip) {
                                        if (i < rtf.length && rtf[i] != '{' && rtf[i] != '}') i++
                                    }
                                }
                                "par", "line", "row" -> {
                                    val txt = current.toString().trim()
                                    if (txt.isNotEmpty()) result.add(Triple(txt, curBold, curItalic))
                                    current.clear(); curBold = bold; curItalic = italic
                                }
                                "cell" -> current.append(" | ")
                                "tab" -> current.append("    ")
                                "b" -> { bold = param != "0"; if (current.isEmpty()) curBold = bold }
                                "i" -> { italic = param != "0"; if (current.isEmpty()) curItalic = italic }
                            }
                        }
                    }
                }
                '\r', '\n' -> i++
                else -> { if (skipDepth == 0) current.append(c); i++ }
            }
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) result.add(Triple(tail, curBold, curItalic))
        return result
    }

    private fun parseRelationships(zip: ZipFile, path: String): Map<String, Pair<String, String>> {
        val entry = zip.getEntry(path) ?: return emptyMap()
        val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        val map = mutableMapOf<String, Pair<String, String>>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.name?.endsWith("Relationship") == true) {
                    val id = parser.getAttributeValue(null, "Id") ?: ""
                    val type = parser.getAttributeValue(null, "Type") ?: ""
                    val target = parser.getAttributeValue(null, "Target") ?: ""
                    if (id.isNotBlank()) map[id] = type to target
                }
                ev = parser.next()
            }
        }
        return map
    }

    private fun parseCoreProperties(zip: ZipFile): Map<String, String> {
        val entry = zip.getEntry("docProps/core.xml") ?: return emptyMap()
        val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        val map = mutableMapOf<String, String>()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var curTag = ""; var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> curTag = parser.name?.substringAfter(':') ?: ""
                    XmlPullParser.TEXT -> {
                        val v = parser.text?.trim().orEmpty()
                        if (v.isNotEmpty() && curTag in listOf("title", "creator", "subject")) map[curTag] = v
                    }
                    XmlPullParser.END_TAG -> curTag = ""
                }
                ev = parser.next()
            }
        }
        return map
    }

    private fun extractSimpleXmlText(xml: String): String {
        val sb = StringBuilder()
        runCatching {
            val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.TEXT) {
                    val t = parser.text ?: ""
                    if (t.isNotBlank()) sb.append(t).append(' ')
                }
                ev = parser.next()
            }
        }
        return sb.toString().trim()
    }

    private fun blockPlainText(block: RichBlock): String = when (block) {
        is RichBlock.Heading -> block.plainText
        is RichBlock.Paragraph -> block.plainText
        is RichBlock.BulletList -> block.items.joinToString("\n") { it.text }
        is RichBlock.TableBlock -> block.rows.joinToString("\n") { it.joinToString(" | ") }
        is RichBlock.CodeBlock -> block.code
        is RichBlock.ImageBlock -> block.caption
        is RichBlock.HyperlinkBlock -> "${block.label} (${block.url})"
        RichBlock.Divider -> "---"
    }

    private fun buildSuccessSession(
        source: DocumentSource,
        metadata: DocumentMetadata,
        content: DocumentContent.RichDocumentContent
    ): DocumentOpenResult.Success {
        val session = DocumentSession(
            source = source,
            metadata = metadata,
            content = content,
            searchProvider = { query ->
                content.blocks.mapIndexedNotNull { idx, block ->
                    val text = blockPlainText(block)
                    if (text.contains(query, ignoreCase = true)) {
                        val pos = text.indexOf(query, ignoreCase = true)
                        val snippet = text.substring((pos - 30).coerceAtLeast(0), (pos + query.length + 55).coerceAtMost(text.length))
                        SearchHit(sectionIndex = idx, sectionLabel = "Section ${idx + 1}", snippet = snippet)
                    } else null
                }
            }
        )
        return DocumentOpenResult.Success(session)
    }
}
