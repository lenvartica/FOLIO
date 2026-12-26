package com.example.engine.modules

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.nio.charset.Charset
import java.util.zip.ZipFile

class TextAndCodeEngine : DocumentRendererModule {
    override fun supports(format: DocumentFormat): Boolean = format in listOf(
        DocumentFormat.PLAIN_TEXT,
        DocumentFormat.MARKDOWN,
        DocumentFormat.CONFIG_CODE,
        DocumentFormat.JSON,
        DocumentFormat.XML,
        DocumentFormat.HTML,
        DocumentFormat.XPS
    )

    override suspend fun open(
        context: Context,
        source: DocumentSource,
        password: String?
    ): DocumentOpenResult = withContext(Dispatchers.IO) {
        if (source.format == DocumentFormat.XPS) {
            return@withContext parseXps(context, source)
        }

        val bytes = EngineIoUtils.readBytesBounded(context, source, 16 * 1024 * 1024)
            ?: return@withContext DocumentOpenResult.Error("Unable to read text document.")

        val (decodedText, encodingName) = decodeWithCharsetFallback(bytes)
        when (source.format) {
            DocumentFormat.MARKDOWN -> parseMarkdown(source, decodedText, encodingName)
            DocumentFormat.HTML -> parseHtmlOrMhtml(source, decodedText, encodingName)
            DocumentFormat.JSON -> parseJson(source, decodedText, encodingName)
            DocumentFormat.XML -> parseXml(source, decodedText, encodingName)
            DocumentFormat.CONFIG_CODE -> parseConfigCode(source, decodedText, encodingName)
            else -> parsePlainText(source, decodedText, encodingName)
        }
    }

    private fun decodeWithCharsetFallback(bytes: ByteArray): Pair<String, String> {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE) to "UTF-16LE"
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE) to "UTF-16BE"
        }
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8) to "UTF-8 (BOM)"
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        return if (utf8.contains('\uFFFD')) {
            String(bytes, Charset.forName("ISO-8859-1")) to "ISO-8859-1 (Fallback)"
        } else {
            utf8 to "UTF-8"
        }
    }

    private fun parseMarkdown(source: DocumentSource, text: String, encoding: String): DocumentOpenResult {
        val lines = text.lines()
        val blocks = mutableListOf<RichBlock>()
        val outline = mutableListOf<OutlineItem>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> i++
                trimmed.startsWith("```") -> {
                    val lang = trimmed.removePrefix("```").trim()
                    val codeLines = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        codeLines.add(lines[i])
                        i++
                    }
                    i++
                    blocks.add(RichBlock.CodeBlock(lang.ifBlank { "code" }, codeLines.joinToString("\n")))
                }
                trimmed == "---" || trimmed == "***" -> {
                    blocks.add(RichBlock.Divider)
                    i++
                }
                trimmed.startsWith("#") -> {
                    val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 4)
                    val headingText = trimmed.drop(level).trim()
                    if (headingText.isNotEmpty()) {
                        outline.add(OutlineItem(headingText, blocks.size, level - 1))
                        blocks.add(RichBlock.Heading(level, parseInlineMarkdown(headingText), headingText))
                    }
                    i++
                }
                trimmed.startsWith(">") -> {
                    val quoteLines = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        quoteLines.add(lines[i].trim().removePrefix(">").trim())
                        i++
                    }
                    val q = quoteLines.joinToString(" ")
                    blocks.add(RichBlock.Paragraph(parseInlineMarkdown(q), q, isQuote = true))
                }
                trimmed.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().contains("---") -> {
                    val tableRows = mutableListOf<List<String>>()
                    tableRows.add(splitMdTableRow(trimmed))
                    i += 2 // skip separator line
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        tableRows.add(splitMdTableRow(lines[i].trim()))
                        i++
                    }
                    blocks.add(RichBlock.TableBlock(tableRows))
                }
                trimmed.matches(Regex("^([-*+]|\\d+\\.)\\s+.*")) -> {
                    val ordered = trimmed.first().isDigit()
                    val items = mutableListOf<AnnotatedString>()
                    while (i < lines.size && lines[i].trim().matches(Regex("^([-*+]|\\d+\\.)\\s+.*"))) {
                        val itemRaw = lines[i].trim()
                            .replaceFirst(Regex("^([-*+]|\\d+\\.)\\s+"), "")
                            .replaceFirst("[x] ", "☑ ")
                            .replaceFirst("[X] ", "☑ ")
                            .replaceFirst("[ ] ", "☐ ")
                        items.add(parseInlineMarkdown(itemRaw))
                        i++
                    }
                    blocks.add(RichBlock.BulletList(items, ordered = ordered))
                }
                else -> {
                    val paraLines = mutableListOf<String>()
                    while (i < lines.size) {
                        val cur = lines[i].trim()
                        if (cur.isEmpty() || cur.startsWith("#") || cur.startsWith("```") ||
                            cur.startsWith(">") || cur == "---" || cur.matches(Regex("^([-*+]|\\d+\\.)\\s+.*"))
                        ) break
                        paraLines.add(cur)
                        i++
                    }
                    val p = paraLines.joinToString(" ")
                    blocks.add(RichBlock.Paragraph(parseInlineMarkdown(p), p))
                }
            }
        }

        val highlightedLines = lines.take(4000).map { AnnotatedString(it) }
        val highlighted = highlightPlainLines(lines)
        val stats = DocumentIntelligence.computeStats(
            text = text,
            pageCount = maxOf(1, lines.size / 40),
            tableCount = blocks.count { it is RichBlock.TableBlock }
        )
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    pageCount = maxOf(1, lines.size / 40),
                    encoding = encoding,
                    stats = stats,
                    extraAttributes = mapOf("Lines" to lines.size.toString(), "Headings" to outline.size.toString())
                ),
                content = DocumentContent.TextCodeContent(
                    lines = lines,
                    highlightedLines = highlightedLines,
                    highlightedText = highlighted,
                    isMarkdown = true,
                    markdownBlocks = blocks,
                    outline = outline,
                    languageLabel = "Markdown"
                ),
                searchProvider = { q -> searchLines(lines, q) }
            )
        )
    }

    private fun parseHtmlOrMhtml(source: DocumentSource, raw: String, encoding: String): DocumentOpenResult {
        val htmlBody = if (source.extension.lowercase() in listOf("mhtml", "mht")) {
            extractHtmlFromMhtml(raw)
        } else raw
        val blocks = HtmlContentParser.htmlToRichBlocks(htmlBody)
        val plain = HtmlContentParser.blocksToPlainText(blocks)
        val stats = DocumentIntelligence.computeStats(
            text = plain,
            pageCount = maxOf(1, blocks.size / 18),
            tableCount = blocks.count { it is RichBlock.TableBlock },
            imageCount = blocks.count { it is RichBlock.ImageBlock }
        )
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    pageCount = maxOf(1, blocks.size / 18),
                    encoding = encoding,
                    stats = stats,
                    extraAttributes = mapOf("Security" to "Sanitized offline (scripts & remote loads blocked)")
                ),
                content = DocumentContent.RichDocumentContent(
                    blocks = blocks,
                    rawPlainText = plain
                ),
                searchProvider = { q ->
                    blocks.mapIndexedNotNull { idx, b ->
                        val t = HtmlContentParser.blocksToPlainText(listOf(b))
                        if (t.contains(q, ignoreCase = true)) SearchHit(idx, "Block ${idx + 1}", t.take(100)) else null
                    }
                }
            )
        )
    }

    private fun extractHtmlFromMhtml(mhtml: String): String {
        val boundaryMatch = Regex("(?i)boundary=\"?([^\"\\r\\n;]+)\"?").find(mhtml)
        val boundary = boundaryMatch?.groupValues?.get(1) ?: return mhtml
        val parts = mhtml.split("--$boundary")
        val htmlPart = parts.firstOrNull { it.contains("text/html", ignoreCase = true) } ?: return mhtml
        val body = htmlPart.substringAfter("\r\n\r\n", htmlPart.substringAfter("\n\n", htmlPart))
        return body.replace("=\r\n", "").replace("=\n", "").replace("=3D", "=")
    }

    private fun parseJson(source: DocumentSource, raw: String, encoding: String): DocumentOpenResult {
        val jsonFormatter = Json { prettyPrint = true; ignoreUnknownKeys = true }
        val formatted = if (source.extension.lowercase() in listOf("jsonl", "ndjson")) {
            raw.lines().filter { it.isNotBlank() }.joinToString("\n") { line ->
                runCatching {
                    val el = jsonFormatter.parseToJsonElement(line)
                    jsonFormatter.encodeToString(JsonElement.serializer(), el)
                }.getOrDefault(line)
            }
        } else {
            runCatching {
                val el = jsonFormatter.parseToJsonElement(raw)
                jsonFormatter.encodeToString(JsonElement.serializer(), el)
            }.getOrDefault(raw)
        }
        val lines = formatted.lines()
        val hlLines = lines.take(4000).map { highlightJsonLine(it) }
        val highlighted = highlightJson(lines)
        val stats = DocumentIntelligence.computeStats(formatted, maxOf(1, lines.size / 45))
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    pageCount = maxOf(1, lines.size / 45),
                    encoding = encoding,
                    stats = stats,
                    extraAttributes = mapOf("Lines" to lines.size.toString(), "Format" to source.extension.uppercase())
                ),
                content = DocumentContent.TextCodeContent(
                    lines = lines,
                    highlightedLines = hlLines,
                    highlightedText = highlighted,
                    languageLabel = source.extension.uppercase().ifBlank { "JSON" }
                ),
                searchProvider = { q -> searchLines(lines, q) }
            )
        )
    }

    private fun parseXml(source: DocumentSource, raw: String, encoding: String): DocumentOpenResult {
        val pretty = prettyPrintXml(raw)
        val lines = pretty.lines()
        val hlLines = lines.take(4000).map { highlightXmlLine(it) }
        val highlighted = highlightXml(lines)
        val stats = DocumentIntelligence.computeStats(pretty, maxOf(1, lines.size / 45))
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    pageCount = maxOf(1, lines.size / 45),
                    encoding = encoding,
                    stats = stats,
                    extraAttributes = mapOf("Lines" to lines.size.toString())
                ),
                content = DocumentContent.TextCodeContent(
                    lines = lines,
                    highlightedLines = hlLines,
                    highlightedText = highlighted,
                    languageLabel = "XML"
                ),
                searchProvider = { q -> searchLines(lines, q) }
            )
        )
    }

    private fun parseConfigCode(source: DocumentSource, raw: String, encoding: String): DocumentOpenResult {
        val lines = raw.lines()
        val hlLines = lines.take(4000).map { highlightConfigLine(it) }
        val highlighted = highlightConfig(lines)
        val stats = DocumentIntelligence.computeStats(raw, maxOf(1, lines.size / 45))
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    pageCount = maxOf(1, lines.size / 45),
                    encoding = encoding,
                    stats = stats,
                    extraAttributes = mapOf("Lines" to lines.size.toString())
                ),
                content = DocumentContent.TextCodeContent(
                    lines = lines,
                    highlightedLines = hlLines,
                    highlightedText = highlighted,
                    languageLabel = source.extension.uppercase()
                ),
                searchProvider = { q -> searchLines(lines, q) }
            )
        )
    }

    private fun parsePlainText(source: DocumentSource, raw: String, encoding: String): DocumentOpenResult {
        val lines = raw.lines()
        val hlLines = lines.take(4000).map { AnnotatedString(it) }
        val highlighted = highlightPlainLines(lines)
        val stats = DocumentIntelligence.computeStats(raw, maxOf(1, lines.size / 45))
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    pageCount = maxOf(1, lines.size / 45),
                    encoding = encoding,
                    stats = stats,
                    extraAttributes = mapOf("Lines" to lines.size.toString())
                ),
                content = DocumentContent.TextCodeContent(
                    lines = lines,
                    highlightedLines = hlLines,
                    highlightedText = highlighted,
                    languageLabel = source.extension.uppercase().ifBlank { "TXT" }
                ),
                searchProvider = { q -> searchLines(lines, q) }
            )
        )
    }

    private fun prettyPrintXml(raw: String): String {
        return runCatching {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val p = factory.newPullParser().apply { setInput(StringReader(raw)) }
            val sb = StringBuilder()
            var depth = 0
            var pendingText = ""
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        if (pendingText.isNotBlank()) {
                            sb.append(pendingText.trim())
                            pendingText = ""
                        }
                        if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append('\n')
                        sb.append("  ".repeat(depth)).append('<').append(p.name)
                        for (i in 0 until p.attributeCount) {
                            sb.append(' ').append(p.getAttributeName(i))
                                .append("=\"").append(p.getAttributeValue(i)).append('"')
                        }
                        sb.append('>')
                        depth++
                    }
                    XmlPullParser.TEXT -> {
                        pendingText += p.text.orEmpty()
                    }
                    XmlPullParser.END_TAG -> {
                        depth = (depth - 1).coerceAtLeast(0)
                        val txt = pendingText.trim()
                        pendingText = ""
                        if (txt.isNotEmpty()) {
                            sb.append(txt).append("</").append(p.name).append('>')
                        } else {
                            if (sb.isNotEmpty() && !sb.endsWith("\n") && !sb.endsWith(">")) sb.append('\n')
                            if (sb.endsWith(">")) sb.append('\n').append("  ".repeat(depth))
                            sb.append("</").append(p.name).append('>')
                        }
                    }
                }
                ev = p.next()
            }
            sb.toString().ifBlank { raw }
        }.getOrDefault(raw)
    }

    private fun parseXps(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "xps")
            ?: return DocumentOpenResult.Error("Unable to open XPS/OXPS file.")
        return try {
            ZipFile(tempFile).use { zip ->
                val fpages = zip.entries().toList()
                    .filter { it.name.endsWith(".fpage", ignoreCase = true) }
                    .sortedBy { it.name }
                val blocks = mutableListOf<RichBlock>()
                fpages.forEachIndexed { idx, entry ->
                    val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
                    val glyphs = extractXpsGlyphs(xml)
                    blocks.add(RichBlock.Heading(2, AnnotatedString("Page ${idx + 1}"), "Page ${idx + 1}"))
                    if (glyphs.isNotBlank()) {
                        blocks.add(RichBlock.Paragraph(AnnotatedString(glyphs), glyphs))
                    }
                }
                if (blocks.isEmpty()) return DocumentOpenResult.Error("No readable FixedPage entries in XPS document.")
                val plain = HtmlContentParser.blocksToPlainText(blocks)
                DocumentOpenResult.Success(
                    DocumentSession(
                        source = source,
                        metadata = DocumentMetadata(pageCount = maxOf(1, fpages.size)),
                        content = DocumentContent.RichDocumentContent(blocks = blocks, rawPlainText = plain),
                        searchProvider = { q ->
                            blocks.mapIndexedNotNull { idx, b ->
                                val t = HtmlContentParser.blocksToPlainText(listOf(b))
                                if (t.contains(q, ignoreCase = true)) SearchHit(idx, "Page", t.take(100)) else null
                            }
                        }
                    )
                )
            }
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to parse XPS/OXPS: ${t.message}")
        } finally {
            tempFile.delete()
        }
    }

    private fun extractXpsGlyphs(xml: String): String {
        val sb = StringBuilder()
        runCatching {
            val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name?.endsWith("Glyphs") == true) {
                    val u = p.getAttributeValue(null, "UnicodeString")
                    if (!u.isNullOrBlank()) sb.append(u).append(' ')
                }
                ev = p.next()
            }
        }
        return sb.toString().trim()
    }

    private fun parseInlineMarkdown(text: String): AnnotatedString {
        return buildAnnotatedString {
            var i = 0
            while (i < text.length) {
                when {
                    text.startsWith("~~", i) -> {
                        val end = text.indexOf("~~", i + 2)
                        if (end > i + 2) {
                            val s = length
                            append(text.substring(i + 2, end))
                            addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), s, length)
                            i = end + 2
                        } else {
                            append(text[i]); i++
                        }
                    }
                    text.startsWith("**", i) -> {
                        val end = text.indexOf("**", i + 2)
                        if (end > i + 2) {
                            val s = length
                            append(text.substring(i + 2, end))
                            addStyle(SpanStyle(fontWeight = FontWeight.Bold), s, length)
                            i = end + 2
                        } else {
                            append(text[i]); i++
                        }
                    }
                    text[i] == '*' || text[i] == '_' -> {
                        val marker = text[i]
                        val end = text.indexOf(marker, i + 1)
                        if (end > i + 1) {
                            val s = length
                            append(text.substring(i + 1, end))
                            addStyle(SpanStyle(fontStyle = FontStyle.Italic), s, length)
                            i = end + 1
                        } else {
                            append(text[i]); i++
                        }
                    }
                    text[i] == '`' -> {
                        val end = text.indexOf('`', i + 1)
                        if (end > i + 1) {
                            val s = length
                            append(text.substring(i + 1, end))
                            addStyle(
                                SpanStyle(
                                    fontFamily = FontFamily.Monospace,
                                    background = Color(0x222563EB)
                                ),
                                s,
                                length
                            )
                            i = end + 1
                        } else {
                            append(text[i]); i++
                        }
                    }
                    text[i] == '[' -> {
                        val closeBracket = text.indexOf(']', i + 1)
                        if (closeBracket > i && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                            val closeParen = text.indexOf(')', closeBracket + 2)
                            if (closeParen > closeBracket) {
                                val label = text.substring(i + 1, closeBracket)
                                val s = length
                                append(label)
                                addStyle(
                                    SpanStyle(
                                        color = Color(0xFF2563EB),
                                        textDecoration = TextDecoration.Underline
                                    ),
                                    s,
                                    length
                                )
                                i = closeParen + 1
                                continue
                            }
                        }
                        append(text[i]); i++
                    }
                    else -> {
                        append(text[i]); i++
                    }
                }
            }
        }
    }

    private fun splitMdTableRow(row: String): List<String> =
        row.trim().trim('|').split('|').map { it.trim() }

    private fun highlightPlainLines(lines: List<String>): AnnotatedString =
        AnnotatedString(lines.take(4000).joinToString("\n"))

    private val jsonKeyRegex = Regex("\"([^\"\\\\]|\\\\.)*\"(?=\\s*:)")
    private val jsonStrRegex = Regex(":\\s*(\"([^\"\\\\]|\\\\.)*\")")
    private val jsonNumBoolRegex = Regex(":\\s*(-?\\d+(?:\\.\\d+)?|true|false|null)")
    private val xmlTagRegex = Regex("</?[A-Za-z0-9:_-]+|/?>")
    private val xmlAttrRegex = Regex("\\s([A-Za-z0-9:_-]+)=")

    private fun highlightJsonLine(line: String): AnnotatedString = buildAnnotatedString {
        append(line)
        jsonKeyRegex.findAll(line).forEach {
            addStyle(SpanStyle(color = Color(0xFF2563EB), fontWeight = FontWeight.Medium), it.range.first, it.range.last + 1)
        }
        jsonStrRegex.findAll(line).forEach { m ->
            m.groups[1]?.let { g ->
                addStyle(SpanStyle(color = Color(0xFF059669)), g.range.first, g.range.last + 1)
            }
        }
        jsonNumBoolRegex.findAll(line).forEach { m ->
            m.groups[1]?.let { g ->
                addStyle(SpanStyle(color = Color(0xFFD97706)), g.range.first, g.range.last + 1)
            }
        }
    }

    private fun highlightXmlLine(line: String): AnnotatedString = buildAnnotatedString {
        append(line)
        xmlTagRegex.findAll(line).forEach {
            addStyle(SpanStyle(color = Color(0xFF2563EB), fontWeight = FontWeight.Medium), it.range.first, it.range.last + 1)
        }
        xmlAttrRegex.findAll(line).forEach { m ->
            m.groups[1]?.let { g ->
                addStyle(SpanStyle(color = Color(0xFF7C3AED)), g.range.first, g.range.last + 1)
            }
        }
    }

    private fun highlightConfigLine(line: String): AnnotatedString = buildAnnotatedString {
        val trimmed = line.trimStart()
        append(line)
        when {
            trimmed.startsWith("#") || trimmed.startsWith(";") -> {
                addStyle(SpanStyle(color = Color(0xFF64748B), fontStyle = FontStyle.Italic), 0, length)
            }
            trimmed.startsWith("[") && trimmed.endsWith("]") -> {
                addStyle(SpanStyle(color = Color(0xFF7C3AED), fontWeight = FontWeight.Bold), 0, length)
            }
            else -> {
                val sep = line.indexOfAny(charArrayOf(':', '='))
                if (sep > 0) {
                    addStyle(SpanStyle(color = Color(0xFF2563EB), fontWeight = FontWeight.Medium), 0, sep)
                    addStyle(SpanStyle(color = Color(0xFF059669)), sep + 1, length)
                }
            }
        }
    }

    private fun highlightJson(lines: List<String>): AnnotatedString = buildAnnotatedString {
        lines.take(4000).forEachIndexed { idx, line ->
            append(highlightJsonLine(line))
            if (idx < lines.lastIndex) append("\n")
        }
    }

    private fun highlightXml(lines: List<String>): AnnotatedString = buildAnnotatedString {
        lines.take(4000).forEachIndexed { idx, line ->
            append(highlightXmlLine(line))
            if (idx < lines.lastIndex) append("\n")
        }
    }

    private fun highlightConfig(lines: List<String>): AnnotatedString = buildAnnotatedString {
        lines.take(4000).forEachIndexed { idx, line ->
            append(highlightConfigLine(line))
            if (idx < lines.lastIndex) append("\n")
        }
    }

    private fun searchLines(lines: List<String>, query: String): List<SearchHit> {
        return lines.mapIndexedNotNull { idx, line ->
            if (line.contains(query, ignoreCase = true)) {
                SearchHit(idx, "Line ${idx + 1}", line.trim().take(110))
            } else null
        }.take(200)
    }
}
