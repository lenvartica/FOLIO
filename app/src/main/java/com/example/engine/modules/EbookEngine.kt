package com.example.engine.modules

import android.content.Context
import android.util.Base64
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.Color
import com.example.engine.DocumentContent
import com.example.engine.DocumentFormat
import com.example.engine.DocumentIntelligence
import com.example.engine.DocumentMetadata
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSession
import com.example.engine.DocumentSource
import com.example.engine.EbookChapter
import com.example.engine.RichBlock
import com.example.engine.SearchHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

class EbookEngine : DocumentRendererModule {
    override fun supports(format: DocumentFormat): Boolean = format in listOf(
        DocumentFormat.EPUB,
        DocumentFormat.FB2,
        DocumentFormat.COMIC_BOOK,
        DocumentFormat.MOBI_AZW
    )

    override suspend fun open(
        context: Context,
        source: DocumentSource,
        password: String?
    ): DocumentOpenResult = withContext(Dispatchers.IO) {
        when (source.format) {
            DocumentFormat.EPUB -> parseEpub(context, source)
            DocumentFormat.FB2 -> parseFb2(context, source)
            DocumentFormat.COMIC_BOOK -> parseComicArchive(context, source)
            DocumentFormat.MOBI_AZW -> parseMobiOrPalm(context, source)
            else -> DocumentOpenResult.Error("Unsupported e-book format.")
        }
    }

    private fun parseEpub(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "epub")
            ?: return DocumentOpenResult.Error("Unable to open EPUB file.")
        return try {
            ZipFile(tempFile).use { zip ->
                // Respect DRM: check META-INF/encryption.xml for DRM-encrypted content
                zip.getEntry("META-INF/encryption.xml")?.let { encEntry ->
                    val encXml = zip.getInputStream(encEntry).bufferedReader().readText()
                    if (encXml.contains("EncryptedData", ignoreCase = true) &&
                        !encXml.contains("http://ns.adobe.com/pdf/enc#RC", ignoreCase = true) &&
                        !encXml.contains("http://www.idpf.org/2008/embedding", ignoreCase = true)
                    ) {
                        return DocumentOpenResult.Error(
                            "This EPUB is protected by Digital Rights Management (DRM). Folio respects copyright protections and does not bypass DRM.",
                            DocumentFormat.EPUB
                        )
                    }
                }

                val containerXml = zip.getEntry("META-INF/container.xml")
                    ?.let { zip.getInputStream(it).bufferedReader(Charsets.UTF_8).readText() }
                    ?: return DocumentOpenResult.Error("Invalid EPUB: missing META-INF/container.xml")

                val opfPath = extractOpfPath(containerXml)
                    ?: zip.entries().toList().firstOrNull { it.name.endsWith(".opf", true) }?.name
                    ?: return DocumentOpenResult.Error("Invalid EPUB: package OPF file not found.")

                val opfDir = if ('/' in opfPath) opfPath.substringBeforeLast('/') + "/" else ""
                val opfXml = zip.getEntry(opfPath)?.let { zip.getInputStream(it).bufferedReader(Charsets.UTF_8).readText() }
                    ?: return DocumentOpenResult.Error("Invalid EPUB: cannot read OPF.")

                val opfInfo = parseOpf(opfXml)
                val mediaImages = mutableMapOf<String, ByteArray>()
                var coverBytes: ByteArray? = null

                for ((id, hrefAndType) in opfInfo.manifest) {
                    val (href, mediaType) = hrefAndType
                    if (mediaType.startsWith("image/") || href.lowercase().substringAfterLast('.') in listOf("jpg", "jpeg", "png", "webp", "gif")) {
                        val fullPath = resolvePath(opfDir, href)
                        val entry = zip.getEntry(fullPath)
                        if (entry != null && entry.size in 1..(6 * 1024 * 1024)) {
                            val bytes = zip.getInputStream(entry).use { it.readBytes() }
                            mediaImages[fullPath] = bytes
                            mediaImages[href] = bytes
                            if (id == opfInfo.coverId || href.contains("cover", true)) {
                                if (coverBytes == null || id == opfInfo.coverId) coverBytes = bytes
                            }
                        }
                    }
                }

                val tocTitles = parseTocTitles(zip, opfDir, opfInfo)
                val chapters = mutableListOf<EbookChapter>()
                val spinePaths = opfInfo.spineIds.mapNotNull { id -> opfInfo.manifest[id]?.first }
                    .ifEmpty {
                        opfInfo.manifest.values.filter { it.second.contains("html") || it.first.endsWith("xhtml", true) || it.first.endsWith("html", true) }
                            .map { it.first }
                    }

                spinePaths.forEachIndexed { idx, href ->
                    val fullPath = resolvePath(opfDir, href)
                    val entry = zip.getEntry(fullPath) ?: return@forEachIndexed
                    val html = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
                    val chapterDir = if ('/' in fullPath) fullPath.substringBeforeLast('/') + "/" else ""
                    val blocks = HtmlContentParser.htmlToRichBlocks(html, resolvePrefix = chapterDir)
                    val plain = HtmlContentParser.blocksToPlainText(blocks)
                    if (plain.isNotBlank() || blocks.isNotEmpty()) {
                        val decodedHref = runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href)
                        val chTitle = tocTitles[href] ?: tocTitles[decodedHref] ?: tocTitles[fullPath]
                            ?: (blocks.firstOrNull { it is RichBlock.Heading } as? RichBlock.Heading)?.plainText
                            ?: "Chapter ${chapters.size + 1}"
                        chapters.add(
                            EbookChapter(
                                index = chapters.size,
                                title = chTitle,
                                blocks = blocks,
                                plainText = plain
                            )
                        )
                    }
                }

                if (chapters.isEmpty()) {
                    return DocumentOpenResult.Error("No readable chapters found inside EPUB.")
                }

                val bookTitle = opfInfo.title ?: source.displayName.substringBeforeLast('.')
                buildSuccessSession(
                    source = source,
                    title = bookTitle,
                    author = opfInfo.author,
                    coverBytes = coverBytes,
                    chapters = chapters,
                    mediaImages = mediaImages,
                    language = opfInfo.language
                )
            }
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to open EPUB: ${t.message}")
        } finally {
            tempFile.delete()
        }
    }

    private fun parseFb2(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source)
            ?: return DocumentOpenResult.Error("Unable to read FB2 file.")
        return try {
            val xml = String(bytes, Charsets.UTF_8)
            val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var title: String? = null
            var authorFirst = ""
            var authorLast = ""
            val binaries = mutableMapOf<String, ByteArray>()
            val chapters = mutableListOf<EbookChapter>()

            var inBookTitle = false
            var inFirstName = false
            var inLastName = false
            var inBinary = false
            var binaryId = ""
            val binaryBuf = StringBuilder()

            var sectionDepth = 0
            var curSectionTitle = ""
            var inTitle = false
            var inP = false
            val pBuf = StringBuilder()
            val curBlocks = mutableListOf<RichBlock>()

            fun flushChapter() {
                if (curBlocks.isNotEmpty()) {
                    val plain = HtmlContentParser.blocksToPlainText(curBlocks)
                    chapters.add(
                        EbookChapter(
                            index = chapters.size,
                            title = curSectionTitle.ifBlank { "Section ${chapters.size + 1}" },
                            blocks = curBlocks.toList(),
                            plainText = plain
                        )
                    )
                    curBlocks.clear()
                    curSectionTitle = ""
                }
            }

            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                val tag = parser.name?.substringAfter(':') ?: ""
                when (ev) {
                    XmlPullParser.START_TAG -> when (tag) {
                        "book-title" -> inBookTitle = true
                        "first-name" -> inFirstName = true
                        "last-name" -> inLastName = true
                        "binary" -> {
                            inBinary = true
                            binaryId = parser.getAttributeValue(null, "id") ?: ""
                            binaryBuf.clear()
                        }
                        "section" -> {
                            if (sectionDepth == 0) flushChapter()
                            sectionDepth++
                        }
                        "title" -> if (sectionDepth > 0) inTitle = true
                        "p", "subtitle", "v" -> if (sectionDepth > 0) {
                            inP = true
                            pBuf.clear()
                        }
                        "image" -> if (sectionDepth > 0) {
                            val href = (parser.getAttributeValue(null, "l:href")
                                ?: parser.getAttributeValue(null, "xlink:href")
                                ?: parser.getAttributeValue(null, "href"))?.trimStart('#')
                            if (!href.isNullOrBlank()) {
                                curBlocks.add(RichBlock.ImageBlock(mediaKey = href))
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        val t = parser.text ?: ""
                        when {
                            inBookTitle -> title = (title ?: "") + t
                            inFirstName -> authorFirst += t
                            inLastName -> authorLast += t
                            inBinary -> binaryBuf.append(t)
                            inP -> pBuf.append(t)
                        }
                    }
                    XmlPullParser.END_TAG -> when (tag) {
                        "book-title" -> inBookTitle = false
                        "first-name" -> inFirstName = false
                        "last-name" -> inLastName = false
                        "binary" -> {
                            if (binaryId.isNotBlank()) {
                                runCatching { Base64.decode(binaryBuf.toString(), Base64.DEFAULT) }
                                    .getOrNull()?.let { binaries[binaryId] = it }
                            }
                            inBinary = false
                        }
                        "p", "subtitle", "v" -> if (inP) {
                            val txt = pBuf.toString().trim()
                            if (txt.isNotEmpty()) {
                                if (inTitle) {
                                    curSectionTitle = if (curSectionTitle.isBlank()) txt else "$curSectionTitle — $txt"
                                    curBlocks.add(RichBlock.Heading(2, AnnotatedString(txt), txt))
                                } else {
                                    curBlocks.add(RichBlock.Paragraph(AnnotatedString(txt), txt))
                                }
                            }
                            inP = false
                        }
                        "title" -> inTitle = false
                        "section" -> {
                            sectionDepth = (sectionDepth - 1).coerceAtLeast(0)
                            if (sectionDepth == 0) flushChapter()
                        }
                    }
                }
                ev = parser.next()
            }
            flushChapter()

            if (chapters.isEmpty()) return DocumentOpenResult.Error("No readable sections found in FB2 file.")
            val fullAuthor = "$authorFirst $authorLast".trim().takeIf { it.isNotBlank() }
            val cover = binaries.entries.firstOrNull { it.key.contains("cover", true) }?.value
                ?: binaries.values.firstOrNull()

            buildSuccessSession(
                source = source,
                title = title?.trim() ?: source.displayName.substringBeforeLast('.'),
                author = fullAuthor,
                coverBytes = cover,
                chapters = chapters,
                mediaImages = binaries
            )
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to parse FB2: ${t.message}")
        }
    }

    private fun parseComicArchive(context: Context, source: DocumentSource): DocumentOpenResult {
        val ext = source.extension.lowercase()
        val tempFile = EngineIoUtils.copyToTempFile(context, source, ext.ifBlank { "cbz" })
            ?: return DocumentOpenResult.Error("Unable to open comic archive.")
        return try {
            val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
            val pagePairs = mutableListOf<Pair<String, ByteArray>>()
            val maxPages = 250
            var totalBytes = 0L
            val maxTotalBytes = 96L * 1024 * 1024

            when (ext) {
                "cbt" -> {
                    TarArchiveInputStream(tempFile.inputStream().buffered()).use { tar ->
                        var entry = tar.nextEntry
                        while (entry != null && pagePairs.size < maxPages && totalBytes < maxTotalBytes) {
                            val name = entry.name
                            val eExt = name.substringAfterLast('.', "").lowercase()
                            if (!entry.isDirectory && eExt in imageExts && entry.size in 1..(12 * 1024 * 1024)) {
                                val bytes = tar.readBytes()
                                totalBytes += bytes.size
                                pagePairs.add(name to bytes)
                            }
                            entry = tar.nextEntry
                        }
                    }
                }
                "cb7" -> {
                    SevenZFile.builder().setFile(tempFile).get().use { sz ->
                        var entry = sz.nextEntry
                        while (entry != null && pagePairs.size < maxPages && totalBytes < maxTotalBytes) {
                            val name = entry.name
                            val eExt = name.substringAfterLast('.', "").lowercase()
                            if (!entry.isDirectory && eExt in imageExts && entry.size in 1..(12 * 1024 * 1024)) {
                                val out = ByteArrayOutputStream()
                                val buf = ByteArray(16384)
                                var r = sz.read(buf)
                                while (r > 0) {
                                    out.write(buf, 0, r)
                                    r = sz.read(buf)
                                }
                                val bytes = out.toByteArray()
                                totalBytes += bytes.size
                                pagePairs.add(name to bytes)
                            }
                            entry = sz.nextEntry
                        }
                    }
                }
                else -> {
                    ZipFile(tempFile).use { zip ->
                        val entries = zip.entries().toList()
                            .filter { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase() in imageExts }
                            .sortedBy { it.name.lowercase() }
                            .take(maxPages)
                        for (e in entries) {
                            if (totalBytes >= maxTotalBytes) break
                            if (e.size in 1..(12 * 1024 * 1024)) {
                                val bytes = zip.getInputStream(e).use { it.readBytes() }
                                totalBytes += bytes.size
                                pagePairs.add(e.name to bytes)
                            }
                        }
                    }
                }
            }

            val sorted = pagePairs.sortedBy { it.first.lowercase() }
            if (sorted.isEmpty()) {
                return DocumentOpenResult.Error("No supported comic image pages found in archive.")
            }
            val title = source.displayName.substringBeforeLast('.')
            val pages = sorted.map { it.second }
            val session = DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    title = title,
                    pageCount = pages.size,
                    extraAttributes = mapOf("Pages" to pages.size.toString(), "Format" to ext.uppercase())
                ),
                content = DocumentContent.EbookContent(
                    title = title,
                    author = null,
                    coverImageBytes = pages.firstOrNull(),
                    chapters = emptyList(),
                    isComicPages = true,
                    comicPages = pages
                ),
                searchProvider = { emptyList() }
            )
            DocumentOpenResult.Success(session)
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to open comic archive: ${t.message}")
        } finally {
            tempFile.delete()
        }
    }

    private fun parseMobiOrPalm(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source, 24 * 1024 * 1024)
            ?: return DocumentOpenResult.Error("Unable to read e-book file.")
        if (bytes.size < 96) return DocumentOpenResult.Error("Invalid PalmDOC/MOBI file.")
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val bookName = String(bytes, 0, 32, Charsets.ISO_8859_1).trim('\u0000', ' ')
        val recordCount = buf.getShort(76).toInt() and 0xFFFF
        if (recordCount < 2 || 78 + recordCount * 8 > bytes.size) {
            return DocumentOpenResult.Error("Invalid PalmDB record table.")
        }
        val offsets = IntArray(recordCount) { idx -> buf.getInt(78 + idx * 8) }
        val r0Start = offsets[0]
        val r0End = offsets.getOrElse(1) { bytes.size }.coerceAtMost(bytes.size)
        if (r0Start + 16 > r0End) return DocumentOpenResult.Error("Corrupted PalmDOC header.")

        val compression = buf.getShort(r0Start).toInt() and 0xFFFF
        val textRecordCount = (buf.getShort(r0Start + 8).toInt() and 0xFFFF).coerceIn(1, recordCount - 1)
        val encryptionType = buf.getShort(r0Start + 12).toInt() and 0xFFFF

        if (encryptionType != 0) {
            return DocumentOpenResult.Error(
                "This Kindle/Palm e-book is DRM-encrypted. Folio respects publisher DRM and does not decrypt protected books.",
                source.format
            )
        }

        val textOut = ByteArrayOutputStream()
        for (i in 1..textRecordCount) {
            val start = offsets[i]
            val end = offsets.getOrElse(i + 1) { bytes.size }.coerceAtMost(bytes.size)
            if (start >= end || start < 0) continue
            val recBytes = bytes.copyOfRange(start, end)
            when (compression) {
                1 -> textOut.write(recBytes)
                2 -> textOut.write(decompressPalmDocLz77(recBytes))
                else -> {
                    return DocumentOpenResult.Error(
                        "HUFF/CDIC compressed MOBI/AZW3 streams are not supported natively; convert to EPUB for full rendering.",
                        source.format
                    )
                }
            }
            if (textOut.size() > 8 * 1024 * 1024) break
        }

        val rawText = String(textOut.toByteArray(), Charsets.UTF_8)
        val blocks = if (rawText.contains("<html", true) || rawText.contains("<p", true)) {
            HtmlContentParser.htmlToRichBlocks(rawText)
        } else {
            rawText.split(Regex("\n\\s*\n")).mapNotNull { p ->
                val clean = p.trim()
                if (clean.isNotEmpty()) RichBlock.Paragraph(AnnotatedString(clean), clean) else null
            }
        }
        val plain = HtmlContentParser.blocksToPlainText(blocks)
        val chapter = EbookChapter(0, bookName.ifBlank { source.displayName }, blocks, plain)
        return buildSuccessSession(
            source = source,
            title = bookName.ifBlank { source.displayName.substringBeforeLast('.') },
            author = null,
            coverBytes = null,
            chapters = listOf(chapter),
            mediaImages = emptyMap()
        )
    }

    private fun decompressPalmDocLz77(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < input.size) {
            val b = input[i].toInt() and 0xFF
            i++
            when {
                b == 0 -> out.write(0)
                b in 1..8 -> {
                    val count = minOf(b, input.size - i)
                    out.write(input, i, count)
                    i += count
                }
                b in 0x09..0x7F -> out.write(b)
                b in 0x80..0xBF -> {
                    if (i >= input.size) break
                    val next = input[i].toInt() and 0xFF
                    i++
                    val combined = (b shl 8) or next
                    val distance = (combined shr 3) and 0x07FF
                    val length = (combined and 0x07) + 3
                    val cur = out.toByteArray()
                    val startIdx = cur.size - distance
                    if (distance > 0 && startIdx >= 0) {
                        for (k in 0 until length) {
                            val srcPos = startIdx + k
                            val byteVal = if (srcPos < cur.size) cur[srcPos].toInt() else {
                                val temp = out.toByteArray()
                                temp.getOrElse(temp.size - distance) { 0x20 }.toInt()
                            }
                            out.write(byteVal)
                        }
                    }
                }
                else -> {
                    out.write(' '.code)
                    out.write(b xor 0x80)
                }
            }
        }
        return out.toByteArray()
    }

    private data class OpfInfo(
        val title: String? = null,
        val author: String? = null,
        val language: String? = null,
        val coverId: String? = null,
        val ncxId: String? = null,
        val navHref: String? = null,
        val manifest: Map<String, Pair<String, String>> = emptyMap(),
        val spineIds: List<String> = emptyList()
    )

    private fun extractOpfPath(containerXml: String): String? {
        runCatching {
            val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(containerXml)) }
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name?.substringAfter(':') == "rootfile") {
                    val path = p.getAttributeValue(null, "full-path")
                    if (!path.isNullOrBlank()) return path
                }
                ev = p.next()
            }
        }
        return null
    }

    private fun parseOpf(xml: String): OpfInfo {
        var title: String? = null
        var author: String? = null
        var language: String? = null
        var coverId: String? = null
        var ncxId: String? = null
        var navHref: String? = null
        val manifest = linkedMapOf<String, Pair<String, String>>()
        val spine = mutableListOf<String>()
        var curTag = ""

        runCatching {
            val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                val tag = p.name?.substringAfter(':') ?: ""
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        curTag = tag
                        when (tag) {
                            "meta" -> if (p.getAttributeValue(null, "name") == "cover") {
                                coverId = p.getAttributeValue(null, "content")
                            }
                            "item" -> {
                                val id = p.getAttributeValue(null, "id") ?: ""
                                val href = p.getAttributeValue(null, "href") ?: ""
                                val mt = p.getAttributeValue(null, "media-type") ?: ""
                                val props = p.getAttributeValue(null, "properties") ?: ""
                                if (id.isNotBlank() && href.isNotBlank()) {
                                    manifest[id] = href to mt
                                    if (props.contains("cover-image")) coverId = id
                                    if (props.split(' ').contains("nav")) navHref = href
                                }
                            }
                            "spine" -> ncxId = p.getAttributeValue(null, "toc")
                            "itemref" -> p.getAttributeValue(null, "idref")?.let { spine.add(it) }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        val txt = p.text?.trim().orEmpty()
                        if (txt.isNotEmpty()) {
                            when (curTag) {
                                "title" -> if (title == null) title = txt
                                "creator" -> if (author == null) author = txt
                                "language" -> if (language == null) language = txt
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> curTag = ""
                }
                ev = p.next()
            }
        }
        return OpfInfo(title, author, language, coverId, ncxId, navHref, manifest, spine)
    }

    private fun parseTocTitles(zip: ZipFile, opfDir: String, opf: OpfInfo): Map<String, String> {
        val titles = mutableMapOf<String, String>()
        // EPUB3 nav.xhtml first
        val navHref = opf.navHref
        if (!navHref.isNullOrBlank()) {
            val navPath = resolvePath(opfDir, navHref)
            val navDir = if ('/' in navPath) navPath.substringBeforeLast('/') + "/" else ""
            zip.getEntry(navPath)?.let { entry ->
                val navXml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
                val linkRegex = Regex("(?is)<a\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>")
                for (m in linkRegex.findAll(navXml)) {
                    val rawHref = m.groupValues[1].substringBefore('#')
                    val label = HtmlContentParser.decodeHtmlEntities(
                        m.groupValues[2].replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
                    )
                    if (rawHref.isNotBlank() && label.isNotBlank()) {
                        titles[rawHref] = label
                        titles[resolvePath(navDir, rawHref)] = label
                    }
                }
            }
        }

        // EPUB2 toc.ncx fallback / supplement
        val ncxHref = opf.ncxId?.let { opf.manifest[it]?.first }
            ?: opf.manifest.values.firstOrNull { it.first.endsWith(".ncx", true) }?.first
        if (!ncxHref.isNullOrBlank()) {
            val ncxPath = resolvePath(opfDir, ncxHref)
            val ncxDir = if ('/' in ncxPath) ncxPath.substringBeforeLast('/') + "/" else opfDir
            zip.getEntry(ncxPath)?.let { entry ->
                val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
                runCatching {
                    val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
                    var inNavLabel = false
                    var inText = false
                    var currentLabel = ""
                    var ev = p.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        val tag = p.name?.substringAfter(':') ?: ""
                        when (ev) {
                            XmlPullParser.START_TAG -> when (tag) {
                                "navLabel" -> {
                                    inNavLabel = true
                                    currentLabel = ""
                                }
                                "text" -> if (inNavLabel) inText = true
                                "content" -> {
                                    val src = p.getAttributeValue(null, "src")?.substringBefore('#')
                                    if (!src.isNullOrBlank() && currentLabel.isNotBlank()) {
                                        titles.putIfAbsent(src, currentLabel)
                                        titles.putIfAbsent(resolvePath(ncxDir, src), currentLabel)
                                    }
                                }
                            }
                            XmlPullParser.TEXT -> if (inText) currentLabel += (p.text ?: "")
                            XmlPullParser.END_TAG -> when (tag) {
                                "text" -> inText = false
                                "navLabel" -> {
                                    currentLabel = currentLabel.trim()
                                    inNavLabel = false
                                }
                            }
                        }
                        ev = p.next()
                    }
                }
            }
        }
        return titles
    }

    private fun resolvePath(baseDir: String, relative: String): String {
        val noFrag = relative.substringBefore('#')
        val decoded = runCatching { URLDecoder.decode(noFrag, "UTF-8") }.getOrDefault(noFrag)
        val combined = if (decoded.startsWith("/")) {
            decoded.trimStart('/')
        } else if (baseDir.isEmpty() || decoded.startsWith(baseDir)) {
            decoded
        } else {
            "$baseDir$decoded"
        }
        val stack = ArrayDeque<String>()
        for (part in combined.split('/')) {
            when (part) {
                "", "." -> {}
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(part)
            }
        }
        return stack.joinToString("/")
    }

    private fun buildSuccessSession(
        source: DocumentSource,
        title: String,
        author: String?,
        coverBytes: ByteArray?,
        chapters: List<EbookChapter>,
        mediaImages: Map<String, ByteArray>,
        language: String? = null
    ): DocumentOpenResult.Success {
        val allText = chapters.joinToString("\n") { it.plainText }
        val tableCount = chapters.sumOf { ch -> ch.blocks.count { it is RichBlock.TableBlock } }
        val stats = DocumentIntelligence.computeStats(
            text = allText,
            pageCount = chapters.size,
            tableCount = tableCount,
            imageCount = mediaImages.size
        )
        val session = DocumentSession(
            source = source,
            metadata = DocumentMetadata(
                title = title,
                author = author,
                pageCount = chapters.size,
                stats = stats,
                extraAttributes = buildMap {
                    put("Chapters", chapters.size.toString())
                    if (!language.isNullOrBlank()) put("Language", language)
                }
            ),
            content = DocumentContent.EbookContent(
                title = title,
                author = author,
                coverImageBytes = coverBytes,
                chapters = chapters,
                mediaImages = mediaImages
            ),
            searchProvider = { query ->
                chapters.mapNotNull { ch ->
                    if (ch.plainText.contains(query, ignoreCase = true)) {
                        val pos = ch.plainText.indexOf(query, ignoreCase = true)
                        val snippet = ch.plainText.substring(
                            (pos - 30).coerceAtLeast(0),
                            (pos + query.length + 60).coerceAtMost(ch.plainText.length)
                        ).replace('\n', ' ')
                        SearchHit(ch.index, ch.title, snippet)
                    } else null
                }
            }
        )
        return DocumentOpenResult.Success(session)
    }
}

object HtmlContentParser {
    private val SCRIPT_STYLE_REGEX = Regex("(?is)<(script|style|head|iframe|object|embed|noscript)[^>]*>.*?</\\1>")
    private val COMMENT_REGEX = Regex("(?s)<!--.*?-->")
    private val ON_EVENT_REGEX = Regex("(?i)\\son[a-z]+\\s*=\\s*([\"']).*?\\1")
    private val JS_URI_REGEX = Regex("(?i)javascript:")
    private val TOKEN_REGEX = Regex("(?is)<(/?)([a-zA-Z0-9:_-]+)([^>]*?)(/?)>|([^<]+)")
    private val ATTR_SRC_REGEX = Regex("(?i)(?:src|xlink:href)\\s*=\\s*[\"']([^\"']+)[\"']")
    private val ATTR_HREF_REGEX = Regex("(?i)href\\s*=\\s*[\"']([^\"']+)[\"']")
    private val NUMERIC_ENTITY_HEX = Regex("(?i)&#x([0-9a-f]+);")
    private val NUMERIC_ENTITY_DEC = Regex("&#(\\d+);")

    fun sanitizeHtml(html: String): String {
        return html
            .replace(SCRIPT_STYLE_REGEX, "")
            .replace(COMMENT_REGEX, "")
            .replace(ON_EVENT_REGEX, "")
            .replace(JS_URI_REGEX, "blocked:")
    }

    fun htmlToRichBlocks(rawHtml: String, resolvePrefix: String = ""): List<RichBlock> {
        val clean = sanitizeHtml(rawHtml)
        val blocks = mutableListOf<RichBlock>()

        val blockStack = ArrayDeque<String>()
        var boldDepth = 0
        var italicDepth = 0
        var underlineDepth = 0
        var codeDepth = 0
        var linkDepth = 0
        var listOrderedStack = ArrayDeque<Boolean>()

        var inTable = false
        val tableRows = mutableListOf<List<String>>()
        var curRow = mutableListOf<String>()
        var curCell = StringBuilder()
        var inCell = false

        var inPre = false
        val preBuf = StringBuilder()

        var listItems = mutableListOf<AnnotatedString>()
        var currentBuilder = AnnotatedString.Builder()
        var currentPlain = StringBuilder()

        fun flushInlineBlock(tag: String?) {
            val txt = currentPlain.toString().replace(Regex("\\s+"), " ").trim()
            if (txt.isEmpty()) {
                currentBuilder = AnnotatedString.Builder()
                currentPlain = StringBuilder()
                return
            }
            val built = currentBuilder.toAnnotatedString()
            when {
                tag != null && tag.length == 2 && tag[0] == 'h' && tag[1] in '1'..'6' -> {
                    val lvl = (tag[1] - '0').coerceIn(1, 4)
                    blocks.add(RichBlock.Heading(lvl, built, txt))
                }
                tag == "blockquote" -> blocks.add(RichBlock.Paragraph(built, txt, isQuote = true))
                tag == "li" -> listItems.add(built)
                else -> blocks.add(RichBlock.Paragraph(built, txt))
            }
            currentBuilder = AnnotatedString.Builder()
            currentPlain = StringBuilder()
        }

        fun flushListIfAny() {
            if (listItems.isNotEmpty()) {
                blocks.add(RichBlock.BulletList(listItems.toList(), ordered = listOrderedStack.lastOrNull() == true))
                listItems = mutableListOf()
            }
        }

        fun appendStyled(rawText: String) {
            val decoded = decodeHtmlEntities(rawText)
            if (inPre) {
                preBuf.append(decoded)
                return
            }
            if (inCell) {
                curCell.append(decoded)
                return
            }
            val normalized = decoded.replace(Regex("\\s+"), " ")
            if (normalized.isEmpty()) return
            if (normalized == " " && currentPlain.isEmpty()) return
            if (normalized == " " && currentPlain.endsWith(" ")) return

            val style = SpanStyle(
                fontWeight = if (boldDepth > 0) FontWeight.Bold else null,
                fontStyle = if (italicDepth > 0) FontStyle.Italic else null,
                textDecoration = when {
                    underlineDepth > 0 || linkDepth > 0 -> TextDecoration.Underline
                    else -> null
                },
                fontFamily = if (codeDepth > 0) FontFamily.Monospace else null,
                color = if (linkDepth > 0) Color(0xFF2563EB) else Color.Unspecified,
                background = if (codeDepth > 0) Color(0x1E2563EB) else Color.Unspecified
            )
            val start = currentBuilder.length
            currentBuilder.append(normalized)
            if (boldDepth > 0 || italicDepth > 0 || underlineDepth > 0 || codeDepth > 0 || linkDepth > 0) {
                currentBuilder.addStyle(style, start, currentBuilder.length)
            }
            currentPlain.append(normalized)
        }

        for (match in TOKEN_REGEX.findAll(clean)) {
            val textNode = match.groups[5]?.value
            if (textNode != null) {
                appendStyled(textNode)
                continue
            }
            val isClosing = match.groups[1]?.value == "/"
            val tag = match.groups[2]?.value?.lowercase()?.substringAfter(':') ?: continue
            val attrs = match.groups[3]?.value.orEmpty()
            val isSelfClosing = match.groups[4]?.value == "/" || tag in setOf("br", "hr", "img")

            when (tag) {
                "b", "strong" -> boldDepth = (boldDepth + if (isClosing) -1 else 1).coerceAtLeast(0)
                "i", "em" -> italicDepth = (italicDepth + if (isClosing) -1 else 1).coerceAtLeast(0)
                "u" -> underlineDepth = (underlineDepth + if (isClosing) -1 else 1).coerceAtLeast(0)
                "code", "tt", "kbd" -> codeDepth = (codeDepth + if (isClosing) -1 else 1).coerceAtLeast(0)
                "a" -> {
                    linkDepth = (linkDepth + if (isClosing) -1 else 1).coerceAtLeast(0)
                    if (!isClosing && !isSelfClosing) {
                        val href = ATTR_HREF_REGEX.find(attrs)?.groupValues?.get(1)
                        if (!href.isNullOrBlank() && href.startsWith("http", true)) {
                            // Keep inline link styling; user can open standalone links in rich docs
                        }
                    }
                }
                "br" -> {
                    if (inPre) preBuf.append('\n')
                    else if (inCell) curCell.append(' ')
                    else {
                        currentBuilder.append('\n')
                        currentPlain.append('\n')
                    }
                }
                "hr" -> {
                    flushInlineBlock(blockStack.lastOrNull())
                    flushListIfAny()
                    blocks.add(RichBlock.Divider)
                }
                "img", "image" -> {
                    val src = ATTR_SRC_REGEX.find(attrs)?.groupValues?.get(1)
                    if (!src.isNullOrBlank() && !src.startsWith("http", true) && !src.startsWith("data:", true)) {
                        flushInlineBlock(blockStack.lastOrNull())
                        val resolved = normalizeRelativeAsset(resolvePrefix, src)
                        blocks.add(RichBlock.ImageBlock(mediaKey = resolved))
                    }
                }
                "pre" -> {
                    if (!isClosing) {
                        flushInlineBlock(blockStack.lastOrNull())
                        flushListIfAny()
                        inPre = true
                        preBuf.clear()
                    } else if (inPre) {
                        val code = preBuf.toString().trim('\n', '\r')
                        if (code.isNotEmpty()) blocks.add(RichBlock.CodeBlock("code", code))
                        inPre = false
                    }
                }
                "table" -> {
                    if (!isClosing) {
                        flushInlineBlock(blockStack.lastOrNull())
                        flushListIfAny()
                        inTable = true
                        tableRows.clear()
                    } else if (inTable) {
                        if (tableRows.isNotEmpty()) {
                            blocks.add(RichBlock.TableBlock(tableRows.toList()))
                        }
                        inTable = false
                    }
                }
                "tr" -> if (inTable) {
                    if (!isClosing) curRow = mutableListOf()
                    else if (curRow.isNotEmpty()) tableRows.add(curRow.toList())
                }
                "td", "th" -> if (inTable) {
                    if (!isClosing) {
                        inCell = true
                        curCell = StringBuilder()
                    } else if (inCell) {
                        curRow.add(curCell.toString().replace(Regex("\\s+"), " ").trim())
                        inCell = false
                    }
                }
                "ul", "ol" -> {
                    if (!isClosing) {
                        flushInlineBlock(blockStack.lastOrNull())
                        flushListIfAny()
                        listOrderedStack.addLast(tag == "ol")
                    } else {
                        flushInlineBlock("li")
                        flushListIfAny()
                        if (listOrderedStack.isNotEmpty()) listOrderedStack.removeLast()
                    }
                }
                "li" -> {
                    if (!isClosing) {
                        flushInlineBlock("li")
                        blockStack.addLast("li")
                    } else {
                        flushInlineBlock("li")
                        if (blockStack.lastOrNull() == "li") blockStack.removeLast()
                    }
                }
                "h1", "h2", "h3", "h4", "h5", "h6", "p", "blockquote" -> {
                    if (!isClosing) {
                        flushInlineBlock(blockStack.lastOrNull())
                        flushListIfAny()
                        blockStack.addLast(tag)
                    } else {
                        flushInlineBlock(tag)
                        if (blockStack.lastOrNull() == tag) blockStack.removeLast()
                    }
                }
                "div", "section", "article", "header", "footer", "main" -> {
                    if (isClosing) {
                        flushInlineBlock(blockStack.lastOrNull())
                    }
                }
            }
        }
        flushInlineBlock(blockStack.lastOrNull())
        flushListIfAny()

        if (blocks.isEmpty()) {
            val fallback = decodeHtmlEntities(clean.replace(Regex("<[^>]+>"), "\n"))
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            fallback.forEach { blocks.add(RichBlock.Paragraph(AnnotatedString(it), it)) }
        }
        return blocks
    }

    private fun normalizeRelativeAsset(baseDir: String, src: String): String {
        val raw = if (src.startsWith("/")) src.trimStart('/') else "$baseDir$src"
        val stack = ArrayDeque<String>()
        for (p in raw.split('/')) {
            when (p) {
                "", "." -> {}
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(p)
            }
        }
        return stack.joinToString("/")
    }

    fun blocksToPlainText(blocks: List<RichBlock>): String = blocks.joinToString("\n") { b ->
        when (b) {
            is RichBlock.Heading -> b.plainText
            is RichBlock.Paragraph -> b.plainText
            is RichBlock.BulletList -> b.items.joinToString("\n") { it.text }
            is RichBlock.TableBlock -> b.rows.joinToString("\n") { it.joinToString(" | ") }
            is RichBlock.CodeBlock -> b.code
            is RichBlock.ImageBlock -> b.caption
            is RichBlock.HyperlinkBlock -> "${b.label} (${b.url})"
            RichBlock.Divider -> "---"
        }
    }

    fun decodeHtmlEntities(input: String): String {
        var result = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&rdquo;", "”")
            .replace("&ldquo;", "“")
            .replace("&hellip;", "…")
            .replace("&copy;", "©")
            .replace("&reg;", "®")
            .replace("&trade;", "™")
            .replace("&bull;", "•")
        result = NUMERIC_ENTITY_HEX.replace(result) { m ->
            val cp = m.groupValues[1].toIntOrNull(16)
            if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else m.value
        }
        result = NUMERIC_ENTITY_DEC.replace(result) { m ->
            val cp = m.groupValues[1].toIntOrNull()
            if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else m.value
        }
        return result
    }
}
