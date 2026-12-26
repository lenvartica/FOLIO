package com.example.engine.modules

import android.content.Context
import com.example.engine.DocumentContent
import com.example.engine.DocumentFormat
import com.example.engine.DocumentIntelligence
import com.example.engine.DocumentMetadata
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSession
import com.example.engine.DocumentSource
import com.example.engine.PresentationSlide
import com.example.engine.SearchHit
import com.example.engine.SlideElement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.util.zip.ZipFile

class PresentationEngine : DocumentRendererModule {
    override fun supports(format: DocumentFormat): Boolean =
        format in listOf(DocumentFormat.PPTX, DocumentFormat.PPT, DocumentFormat.ODP)

    override suspend fun open(
        context: Context,
        source: DocumentSource,
        password: String?
    ): DocumentOpenResult = withContext(Dispatchers.IO) {
        when (source.format) {
            DocumentFormat.PPTX -> parsePptx(context, source)
            DocumentFormat.ODP -> parseOdp(context, source)
            DocumentFormat.PPT -> parseLegacyPpt(context, source)
            else -> DocumentOpenResult.Error("Unsupported presentation format.")
        }
    }

    private fun parsePptx(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "pptx")
            ?: return DocumentOpenResult.Error("Unable to read PPTX file.")
        return try {
            ZipFile(tempFile).use { zip ->
                val hasMacros = zip.getEntry("ppt/vbaProject.bin") != null
                val (slideWidthPt, slideHeightPt, orderedSlidePaths) = parsePptxOrderAndSize(zip)
                val slidePaths = orderedSlidePaths.ifEmpty {
                    zip.entries().toList()
                        .filter { it.name.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
                        .sortedBy { it.name.filter(Char::isDigit).toIntOrNull() ?: 0 }
                        .map { it.name }
                }

                val slides = slidePaths.mapIndexed { idx, path ->
                    val xml = zip.getEntry(path)?.let { zip.getInputStream(it).bufferedReader(Charsets.UTF_8).readText() }
                        ?: ""
                    val fileName = path.substringAfterLast('/')
                    val rels = parseSlideRels(zip, "ppt/slides/_rels/$fileName.rels")
                    val notesPath = rels.values.firstOrNull { it.contains("notesSlides/") }
                    val notes = notesPath?.let { np ->
                        zip.getEntry(np)?.let { extractXmlTextRuns(zip.getInputStream(it).bufferedReader().readText()) }
                    }.orEmpty()

                    parsePptxSlideXml(idx, xml, zip, rels, slideWidthPt, slideHeightPt, notes)
                }

                if (slides.isEmpty()) return DocumentOpenResult.Error("No slides found in PPTX presentation.")

                buildSuccessSession(
                    source = source,
                    slides = slides,
                    widthPt = slideWidthPt,
                    heightPt = slideHeightPt,
                    hasMacros = hasMacros
                )
            }
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to parse PPTX: ${t.message}")
        } finally {
            tempFile.delete()
        }
    }

    private fun parsePptxOrderAndSize(zip: ZipFile): Triple<Float, Float, List<String>> {
        var widthPt = 960f
        var heightPt = 540f
        val rels = parseSlideRels(zip, "ppt/_rels/presentation.xml.rels")
        val ordered = mutableListOf<String>()

        zip.getEntry("ppt/presentation.xml")?.let { entry ->
            val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
            val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                val tag = p.name?.substringAfter(':') ?: ""
                if (ev == XmlPullParser.START_TAG) {
                    if (tag == "sldSz") {
                        val cx = p.getAttributeValue(null, "cx")?.toFloatOrNull()
                        val cy = p.getAttributeValue(null, "cy")?.toFloatOrNull()
                        if (cx != null && cy != null && cx > 0f && cy > 0f) {
                            widthPt = cx / 12700f
                            heightPt = cy / 12700f
                        }
                    } else if (tag == "sldId") {
                        val rId = p.getAttributeValue(null, "r:id") ?: p.getAttributeValue(null, "id")
                        val target = rId?.let { rels[it] }
                        if (!target.isNullOrBlank()) ordered.add(target)
                    }
                }
                ev = p.next()
            }
        }
        return Triple(widthPt, heightPt, ordered)
    }

    private fun parseSlideRels(zip: ZipFile, relPath: String): Map<String, String> {
        val entry = zip.getEntry(relPath) ?: return emptyMap()
        val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        // Owner dir: "ppt/slides/_rels/slide1.xml.rels" -> "ppt/slides", "ppt/_rels/presentation.xml.rels" -> "ppt"
        val ownerDir = relPath.substringBefore("/_rels/", "ppt")
        val map = mutableMapOf<String, String>()
        runCatching {
            val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name?.endsWith("Relationship") == true) {
                    val id = p.getAttributeValue(null, "Id") ?: ""
                    val target = p.getAttributeValue(null, "Target") ?: ""
                    if (id.isNotBlank() && target.isNotBlank() && !target.startsWith("http", true)) {
                        val raw = if (target.startsWith("/")) target.trimStart('/') else "$ownerDir/$target"
                        val stack = ArrayDeque<String>()
                        for (seg in raw.split('/')) {
                            when (seg) {
                                "", "." -> {}
                                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                                else -> stack.addLast(seg)
                            }
                        }
                        map[id] = stack.joinToString("/")
                    }
                }
                ev = p.next()
            }
        }
        return map
    }

    private fun parsePptxSlideXml(
        index: Int,
        xml: String,
        zip: ZipFile,
        rels: Map<String, String>,
        slideWidthPt: Float,
        slideHeightPt: Float,
        notes: String
    ): PresentationSlide {
        val elements = mutableListOf<SlideElement>()
        var bgHex: String? = null
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
        val widthEmu = slideWidthPt * 12700f
        val heightEmu = slideHeightPt * 12700f

        var inSp = false
        var inPic = false
        var inBg = false
        var inRPr = false
        var inTbl = false
        var inTr = false
        var inTc = false
        var inGraphicFrame = false
        var isTitleShape = false
        var xFrac = 0.06f
        var yFrac = 0.1f
        var wFrac = 0.88f
        var hFrac = 0.2f
        var textColorHex: String? = null
        var curBullet: String? = null
        var paraStarted = false
        val textBuf = StringBuilder()
        val tblRows = mutableListOf<List<String>>()
        var curTblRow = mutableListOf<String>()
        val tcBuf = StringBuilder()
        var inParagraph = false
        var picEmbedId: String? = null
        var inText = false

        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> when (tag) {
                    "bg" -> inBg = true
                    "rPr", "defRPr" -> inRPr = true
                    "srgbClr" -> {
                        val v = parser.getAttributeValue(null, "val")
                        if (!v.isNullOrBlank()) {
                            if (inBg && bgHex == null) bgHex = v
                            else if (inSp && inRPr && textColorHex == null) textColorHex = "#${v.uppercase()}"
                        }
                    }
                    "buChar" -> if (inSp) {
                        curBullet = parser.getAttributeValue(null, "char") ?: "•"
                    }
                    "buAutoNum" -> if (inSp) {
                        curBullet = "▪"
                    }
                    "sp" -> {
                        inSp = true
                        isTitleShape = false
                        textColorHex = null
                        xFrac = 0.06f
                        yFrac = (0.08f + elements.size * 0.14f).coerceAtMost(0.76f)
                        wFrac = 0.88f
                        hFrac = 0.18f
                        textBuf.clear()
                    }
                    "graphicFrame" -> {
                        inGraphicFrame = true
                        xFrac = 0.06f
                        yFrac = 0.22f
                        wFrac = 0.88f
                        hFrac = 0.5f
                    }
                    "tbl" -> if (inGraphicFrame || true) {
                        inTbl = true
                        tblRows.clear()
                    }
                    "tr" -> if (inTbl) {
                        inTr = true
                        curTblRow = mutableListOf()
                    }
                    "tc" -> if (inTr) {
                        inTc = true
                        tcBuf.clear()
                    }
                    "pic" -> {
                        inPic = true
                        picEmbedId = null
                        xFrac = 0.1f
                        yFrac = 0.2f
                        wFrac = 0.5f
                        hFrac = 0.45f
                    }
                    "ph" -> if (inSp) {
                        val phType = parser.getAttributeValue(null, "type") ?: ""
                        if (phType in listOf("title", "ctrTitle", "subTitle")) isTitleShape = true
                    }
                    "off" -> if ((inSp || inPic || inGraphicFrame) && !inTbl) {
                        val x = parser.getAttributeValue(null, "x")?.toFloatOrNull()
                        val y = parser.getAttributeValue(null, "y")?.toFloatOrNull()
                        if (x != null && widthEmu > 0) xFrac = (x / widthEmu).coerceIn(0f, 0.92f)
                        if (y != null && heightEmu > 0) yFrac = (y / heightEmu).coerceIn(0f, 0.92f)
                    }
                    "ext" -> if ((inSp || inPic || inGraphicFrame) && !inTbl) {
                        val cx = parser.getAttributeValue(null, "cx")?.toFloatOrNull()
                        val cy = parser.getAttributeValue(null, "cy")?.toFloatOrNull()
                        if (cx != null && widthEmu > 0) wFrac = (cx / widthEmu).coerceIn(0.1f, 1f)
                        if (cy != null && heightEmu > 0) hFrac = (cy / heightEmu).coerceIn(0.08f, 1f)
                    }
                    "blip" -> if (inPic) {
                        picEmbedId = parser.getAttributeValue(null, "r:embed")
                            ?: parser.getAttributeValue(null, "embed")
                    }
                    "p" -> {
                        if (inSp) {
                            inParagraph = true
                            curBullet = null
                            paraStarted = false
                        } else if (inTc) {
                            inParagraph = true
                        }
                    }
                    "t" -> if (inParagraph) inText = true
                }
                XmlPullParser.TEXT -> if (inText) {
                    val t = parser.text ?: ""
                    if (inTc) {
                        tcBuf.append(t)
                    } else if (inSp) {
                        if (!paraStarted && curBullet != null && t.isNotBlank()) {
                            textBuf.append(curBullet).append(' ')
                            paraStarted = true
                        }
                        textBuf.append(t)
                    }
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "bg" -> inBg = false
                    "rPr", "defRPr" -> inRPr = false
                    "t" -> inText = false
                    "p" -> {
                        if (inTc && tcBuf.isNotEmpty() && !tcBuf.endsWith(" ")) tcBuf.append(' ')
                        else if (inSp && inParagraph && textBuf.isNotEmpty() && !textBuf.endsWith("\n")) {
                            textBuf.append("\n")
                        }
                        inParagraph = false
                        curBullet = null
                    }
                    "tc" -> if (inTc) {
                        curTblRow.add(tcBuf.toString().trim())
                        inTc = false
                    }
                    "tr" -> if (inTr) {
                        if (curTblRow.isNotEmpty()) tblRows.add(curTblRow.toList())
                        inTr = false
                    }
                    "tbl" -> if (inTbl) {
                        if (tblRows.isNotEmpty()) {
                            elements.add(
                                SlideElement(
                                    text = tblRows.joinToString("\n") { it.joinToString(" | ") },
                                    xFraction = xFrac,
                                    yFraction = yFrac,
                                    widthFraction = wFrac,
                                    heightFraction = hFrac,
                                    tableRows = tblRows.toList()
                                )
                            )
                        }
                        inTbl = false
                    }
                    "graphicFrame" -> inGraphicFrame = false
                    "sp" -> {
                        val txt = textBuf.toString().trim()
                        if (txt.isNotEmpty()) {
                            elements.add(
                                SlideElement(
                                    text = txt,
                                    isTitle = isTitleShape || (elements.isEmpty() && txt.length < 100),
                                    xFraction = xFrac,
                                    yFraction = yFrac,
                                    widthFraction = wFrac,
                                    heightFraction = hFrac,
                                    textColorHex = textColorHex
                                )
                            )
                        }
                        inSp = false
                    }
                    "pic" -> {
                        val imgBytes = picEmbedId?.let { rels[it] }?.let { imgPath ->
                            zip.getEntry(imgPath)?.takeIf { it.size in 1..(6 * 1024 * 1024) }?.let { e ->
                                zip.getInputStream(e).use { it.readBytes() }
                            }
                        }
                        if (imgBytes != null) {
                            elements.add(
                                SlideElement(
                                    text = "",
                                    xFraction = xFrac,
                                    yFraction = yFrac,
                                    widthFraction = wFrac,
                                    heightFraction = hFrac,
                                    imageBytes = imgBytes
                                )
                            )
                        }
                        inPic = false
                    }
                }
            }
            ev = parser.next()
        }

        val slideTitle = elements.firstOrNull { it.isTitle }?.text?.lines()?.firstOrNull()
            ?: "Slide ${index + 1}"
        return PresentationSlide(
            index = index,
            title = slideTitle,
            elements = elements,
            backgroundHex = bgHex,
            notes = notes
        )
    }

    private fun parseOdp(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "odp")
            ?: return DocumentOpenResult.Error("Unable to read ODP file.")
        return try {
            ZipFile(tempFile).use { zip ->
                val entry = zip.getEntry("content.xml")
                    ?: return DocumentOpenResult.Error("Invalid ODP: missing content.xml")
                val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
                val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
                val slides = mutableListOf<PresentationSlide>()
                var inPage = false
                var pageName = ""
                var elements = mutableListOf<SlideElement>()
                var inFrame = false
                val textBuf = StringBuilder()

                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (ev) {
                        XmlPullParser.START_TAG -> when (tag) {
                            "page" -> {
                                inPage = true
                                pageName = parser.getAttributeValue(null, "draw:name") ?: "Slide ${slides.size + 1}"
                                elements = mutableListOf()
                            }
                            "frame" -> if (inPage) {
                                inFrame = true
                                textBuf.clear()
                            }
                            "image" -> if (inFrame) {
                                val href = parser.getAttributeValue(null, "xlink:href")
                                val bytes = href?.let { zip.getEntry(it) }?.let { e ->
                                    zip.getInputStream(e).use { it.readBytes() }
                                }
                                if (bytes != null) {
                                    elements.add(
                                        SlideElement(
                                            text = "",
                                            xFraction = 0.1f,
                                            yFraction = 0.25f,
                                            widthFraction = 0.8f,
                                            heightFraction = 0.55f,
                                            imageBytes = bytes
                                        )
                                    )
                                }
                            }
                        }
                        XmlPullParser.TEXT -> if (inFrame) {
                            val t = parser.text ?: ""
                            if (t.isNotBlank()) textBuf.append(t).append(' ')
                        }
                        XmlPullParser.END_TAG -> when (tag) {
                            "p" -> if (inFrame && textBuf.isNotEmpty()) textBuf.append('\n')
                            "frame" -> if (inFrame) {
                                val txt = textBuf.toString().trim()
                                if (txt.isNotEmpty()) {
                                    elements.add(
                                        SlideElement(
                                            text = txt,
                                            isTitle = elements.isEmpty(),
                                            xFraction = 0.06f,
                                            yFraction = (0.08f + elements.size * 0.18f).coerceAtMost(0.8f),
                                            widthFraction = 0.88f,
                                            heightFraction = 0.22f
                                        )
                                    )
                                }
                                inFrame = false
                            }
                            "page" -> if (inPage) {
                                slides.add(PresentationSlide(slides.size, pageName, elements))
                                inPage = false
                            }
                        }
                    }
                    ev = parser.next()
                }
                if (slides.isEmpty()) return DocumentOpenResult.Error("No slides found in ODP file.")
                buildSuccessSession(source, slides, 960f, 540f, false)
            }
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to parse ODP: ${t.message}")
        } finally {
            tempFile.delete()
        }
    }

    private fun parseLegacyPpt(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source)
            ?: return DocumentOpenResult.Error("Unable to read PPT file.")
        val (slideTexts, hasMacros) = Ole2BinaryParser.extractLegacyPptSlides(bytes)
        if (slideTexts.isEmpty()) {
            return DocumentOpenResult.Error(
                "Could not extract slides from this legacy .ppt file.",
                DocumentFormat.PPT
            )
        }
        val slides = slideTexts.mapIndexed { idx, texts ->
            val elements = texts.mapIndexed { eIdx, t ->
                SlideElement(
                    text = t,
                    isTitle = eIdx == 0,
                    xFraction = 0.06f,
                    yFraction = (0.08f + eIdx * 0.18f).coerceAtMost(0.82f),
                    widthFraction = 0.88f,
                    heightFraction = 0.2f
                )
            }
            PresentationSlide(
                index = idx,
                title = texts.firstOrNull()?.lines()?.firstOrNull() ?: "Slide ${idx + 1}",
                elements = elements
            )
        }
        return buildSuccessSession(source, slides, 960f, 540f, hasMacros)
    }

    private fun extractXmlTextRuns(xml: String): String {
        val sb = StringBuilder()
        runCatching {
            val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.TEXT) {
                    val t = p.text?.trim().orEmpty()
                    if (t.isNotEmpty()) sb.append(t).append(' ')
                }
                ev = p.next()
            }
        }
        return sb.toString().trim()
    }

    private fun buildSuccessSession(
        source: DocumentSource,
        slides: List<PresentationSlide>,
        widthPt: Float,
        heightPt: Float,
        hasMacros: Boolean
    ): DocumentOpenResult.Success {
        val allText = slides.joinToString("\n") { s ->
            (s.elements.map { it.text } + s.notes).joinToString(" ")
        }
        val tableCount = slides.sumOf { s -> s.elements.count { it.tableRows.isNotEmpty() } }
        val imgCount = slides.sumOf { s -> s.elements.count { it.imageBytes != null } }
        val stats = DocumentIntelligence.computeStats(
            text = allText,
            pageCount = slides.size,
            tableCount = tableCount,
            imageCount = imgCount,
            warnings = if (hasMacros) listOf("Macros disabled for security") else emptyList()
        )
        val session = DocumentSession(
            source = source,
            metadata = DocumentMetadata(
                pageCount = slides.size,
                hasMacrosStripped = hasMacros,
                stats = stats,
                extraAttributes = buildMap {
                    put("Slides", slides.size.toString())
                    put("Aspect", "${widthPt.toInt()}×${heightPt.toInt()} pt")
                    if (hasMacros) put("Macro Security", "Presentation macros disabled")
                }
            ),
            content = DocumentContent.PresentationContent(slides, widthPt, heightPt),
            searchProvider = { query ->
                slides.mapIndexedNotNull { idx, slide ->
                    val combined = (slide.elements.map { it.text } + slide.notes).joinToString(" ")
                    if (combined.contains(query, ignoreCase = true)) {
                        val pos = combined.indexOf(query, ignoreCase = true)
                        val snippet = combined.substring((pos - 28).coerceAtLeast(0), (pos + query.length + 52).coerceAtMost(combined.length))
                        SearchHit(idx, "Slide ${idx + 1}: ${slide.title}", snippet)
                    } else null
                }
            }
        )
        return DocumentOpenResult.Success(session)
    }
}
