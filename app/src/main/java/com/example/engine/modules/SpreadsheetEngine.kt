package com.example.engine.modules

import android.content.Context
import com.example.engine.DocumentContent
import com.example.engine.DocumentFormat
import com.example.engine.DocumentIntelligence
import com.example.engine.DocumentMetadata
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSession
import com.example.engine.DocumentSource
import com.example.engine.SearchHit
import com.example.engine.SpreadsheetCell
import com.example.engine.SpreadsheetSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipFile

class SpreadsheetEngine : DocumentRendererModule {
    override fun supports(format: DocumentFormat): Boolean = format in listOf(
        DocumentFormat.XLSX,
        DocumentFormat.XLS,
        DocumentFormat.XLSB,
        DocumentFormat.ODS,
        DocumentFormat.CSV,
        DocumentFormat.TSV,
        DocumentFormat.DIF,
        DocumentFormat.SYLK
    )

    override suspend fun open(
        context: Context,
        source: DocumentSource,
        password: String?
    ): DocumentOpenResult = withContext(Dispatchers.IO) {
        when (source.format) {
            DocumentFormat.XLSX -> parseXlsx(context, source)
            DocumentFormat.XLS -> parseXls(context, source)
            DocumentFormat.XLSB -> parseXlsbSummary(context, source)
            DocumentFormat.ODS -> parseOds(context, source)
            DocumentFormat.CSV -> parseDelimited(context, source, autoDetectDelimiter = true, defaultDelimiter = ',')
            DocumentFormat.TSV -> parseDelimited(context, source, autoDetectDelimiter = false, defaultDelimiter = '\t')
            DocumentFormat.DIF -> parseDif(context, source)
            DocumentFormat.SYLK -> parseSylk(context, source)
            else -> DocumentOpenResult.Error("Unsupported spreadsheet format.")
        }
    }

    private fun parseXlsx(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "xlsx")
            ?: return DocumentOpenResult.Error("Could not read XLSX file.")
        return try {
            ZipFile(tempFile).use { zip ->
                val hasMacros = zip.getEntry("xl/vbaProject.bin") != null
                val sharedStrings = zip.getEntry("xl/sharedStrings.xml")?.let { entry ->
                    parseSharedStrings(zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText())
                } ?: emptyList()

                val styles = zip.getEntry("xl/styles.xml")?.let { entry ->
                    parseStylesXml(zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText())
                } ?: XlsxStyles()

                val sheetEntries = parseWorkbookSheetTargets(zip)
                val sheets = mutableListOf<SpreadsheetSheet>()
                val notes = mutableListOf<String>()
                if (hasMacros) {
                    notes.add("Excel macros (xl/vbaProject.bin) are disabled and never executed.")
                }

                for ((sheetName, sheetPath) in sheetEntries) {
                    val entry = zip.getEntry(sheetPath) ?: continue
                    val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
                    sheets.add(parseWorksheetXml(sheetName, xml, sharedStrings, styles))
                }

                if (sheets.isEmpty()) {
                    return DocumentOpenResult.Error("No readable worksheets found in workbook.")
                }
                buildSuccessSession(
                    source = source,
                    sheets = sheets,
                    notes = notes,
                    hasMacros = hasMacros
                )
            }
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to parse XLSX: ${t.message}")
        } finally {
            tempFile.delete()
        }
    }

    private fun parseSharedStrings(xml: String): List<String> {
        val list = mutableListOf<String>()
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(StringReader(xml))
        var inSi = false
        var inT = false
        val sb = StringBuilder()
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> when (tag) {
                    "si" -> {
                        inSi = true
                        sb.clear()
                    }
                    "t" -> if (inSi) inT = true
                }
                XmlPullParser.TEXT -> if (inT) sb.append(parser.text ?: "")
                XmlPullParser.END_TAG -> when (tag) {
                    "t" -> inT = false
                    "si" -> {
                        list.add(sb.toString())
                        inSi = false
                    }
                }
            }
            ev = parser.next()
        }
        return list
    }

    private fun parseWorkbookSheetTargets(zip: ZipFile): List<Pair<String, String>> {
        val wbEntry = zip.getEntry("xl/workbook.xml") ?: return emptyList()
        val rels = mutableMapOf<String, String>()
        zip.getEntry("xl/_rels/workbook.xml.rels")?.let { relEntry ->
            val relXml = zip.getInputStream(relEntry).bufferedReader(Charsets.UTF_8).readText()
            val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(relXml)) }
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name?.endsWith("Relationship") == true) {
                    val id = p.getAttributeValue(null, "Id") ?: ""
                    val target = p.getAttributeValue(null, "Target") ?: ""
                    if (id.isNotBlank() && target.isNotBlank()) {
                        val normalized = normalizeZipPath(baseDir = "xl", target = target)
                        rels[id] = normalized
                    }
                }
                ev = p.next()
            }
        }

        val wbXml = zip.getInputStream(wbEntry).bufferedReader(Charsets.UTF_8).readText()
        val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(wbXml)) }
        val result = mutableListOf<Pair<String, String>>()
        var ev = p.eventType
        var fallbackIdx = 1
        while (ev != XmlPullParser.END_DOCUMENT) {
            val tag = p.name?.substringAfter(':') ?: ""
            if (ev == XmlPullParser.START_TAG && tag == "sheet") {
                val name = p.getAttributeValue(null, "name") ?: "Sheet $fallbackIdx"
                val rId = p.getAttributeValue(null, "r:id") ?: p.getAttributeValue(null, "id")
                val path = rId?.let { rels[it] } ?: "xl/worksheets/sheet$fallbackIdx.xml"
                result.add(name to path)
                fallbackIdx++
            }
            ev = p.next()
        }
        return result
    }

    private data class CellXfStyle(
        val numFmtId: Int = 0,
        val isBold: Boolean = false,
        val fillHex: String? = null
    )

    private data class XlsxStyles(
        val customNumFmts: Map<Int, String> = emptyMap(),
        val xfs: List<CellXfStyle> = emptyList()
    )

    private fun parseStylesXml(xml: String): XlsxStyles {
        val customNumFmts = mutableMapOf<Int, String>()
        val fontBoldList = mutableListOf<Boolean>()
        val fillHexList = mutableListOf<String?>()
        val xfs = mutableListOf<CellXfStyle>()

        runCatching {
            val p = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
            var inFonts = false
            var inFont = false
            var curFontBold = false
            var inFills = false
            var inFill = false
            var curFillHex: String? = null
            var inCellXfs = false

            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                val tag = p.name?.substringAfter(':') ?: ""
                when (ev) {
                    XmlPullParser.START_TAG -> when (tag) {
                        "numFmt" -> {
                            val id = p.getAttributeValue(null, "numFmtId")?.toIntOrNull()
                            val code = p.getAttributeValue(null, "formatCode")
                            if (id != null && !code.isNullOrBlank()) customNumFmts[id] = code
                        }
                        "fonts" -> inFonts = true
                        "font" -> if (inFonts) {
                            inFont = true
                            curFontBold = false
                        }
                        "b" -> if (inFont) {
                            val v = p.getAttributeValue(null, "val")
                            curFontBold = v == null || v != "0" && !v.equals("false", true)
                        }
                        "fills" -> inFills = true
                        "fill" -> if (inFills) {
                            inFill = true
                            curFillHex = null
                        }
                        "fgColor" -> if (inFill) {
                            val rgb = p.getAttributeValue(null, "rgb")
                            if (!rgb.isNullOrBlank() && rgb.length >= 6) {
                                val hex = if (rgb.length == 8) rgb.substring(2) else rgb
                                if (!hex.equals("000000", true) && !hex.equals("FFFFFF", true)) {
                                    curFillHex = "#${hex.uppercase()}"
                                }
                            }
                        }
                        "cellXfs" -> inCellXfs = true
                        "xf" -> if (inCellXfs) {
                            val numFmtId = p.getAttributeValue(null, "numFmtId")?.toIntOrNull() ?: 0
                            val fontId = p.getAttributeValue(null, "fontId")?.toIntOrNull() ?: 0
                            val fillId = p.getAttributeValue(null, "fillId")?.toIntOrNull() ?: 0
                            xfs.add(
                                CellXfStyle(
                                    numFmtId = numFmtId,
                                    isBold = fontBoldList.getOrElse(fontId) { false },
                                    fillHex = if (fillId >= 2) fillHexList.getOrNull(fillId) else null
                                )
                            )
                        }
                    }
                    XmlPullParser.END_TAG -> when (tag) {
                        "font" -> if (inFont) {
                            fontBoldList.add(curFontBold)
                            inFont = false
                        }
                        "fonts" -> inFonts = false
                        "fill" -> if (inFill) {
                            fillHexList.add(curFillHex)
                            inFill = false
                        }
                        "fills" -> inFills = false
                        "cellXfs" -> inCellXfs = false
                    }
                }
                ev = p.next()
            }
        }
        return XlsxStyles(customNumFmts, xfs)
    }

    private fun parseWorksheetXml(
        sheetName: String,
        xml: String,
        sharedStrings: List<String>,
        styles: XlsxStyles
    ): SpreadsheetSheet {
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
        val cellMap = mutableMapOf<Pair<Int, Int>, SpreadsheetCell>()
        val mergedRefs = mutableListOf<String>()
        var frozenRows = 0
        var frozenCols = 0

        var currentRow = 0
        var currentCol = 0
        var currentType = ""
        var currentStyleIdx = -1
        var currentRef = ""
        var inV = false
        var inF = false
        var inIs = false
        var inT = false
        val vBuf = StringBuilder()
        val fBuf = StringBuilder()
        val isBuf = StringBuilder()

        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (ev) {
                XmlPullParser.START_TAG -> when (tag) {
                    "pane" -> {
                        val ySplit = parser.getAttributeValue(null, "ySplit")?.toDoubleOrNull()?.toInt() ?: 0
                        val xSplit = parser.getAttributeValue(null, "xSplit")?.toDoubleOrNull()?.toInt() ?: 0
                        val state = parser.getAttributeValue(null, "state") ?: ""
                        if (state.contains("frozen", true)) {
                            frozenRows = ySplit
                            frozenCols = xSplit
                        }
                    }
                    "row" -> {
                        val rAttr = parser.getAttributeValue(null, "r")?.toIntOrNull()
                        currentRow = if (rAttr != null) rAttr - 1 else currentRow
                        currentCol = 0
                    }
                    "c" -> {
                        currentRef = parser.getAttributeValue(null, "r") ?: ""
                        currentType = parser.getAttributeValue(null, "t") ?: ""
                        currentStyleIdx = parser.getAttributeValue(null, "s")?.toIntOrNull() ?: -1
                        if (currentRef.isNotBlank()) {
                            val (r, c) = parseCellRef(currentRef)
                            currentRow = r
                            currentCol = c
                        }
                        vBuf.clear()
                        fBuf.clear()
                        isBuf.clear()
                    }
                    "v" -> inV = true
                    "f" -> inF = true
                    "is" -> inIs = true
                    "t" -> if (inIs) inT = true
                    "mergeCell" -> {
                        parser.getAttributeValue(null, "ref")?.let { mergedRefs.add(it) }
                    }
                }
                XmlPullParser.TEXT -> {
                    val txt = parser.text ?: ""
                    if (inV) vBuf.append(txt)
                    if (inF) fBuf.append(txt)
                    if (inT) isBuf.append(txt)
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "v" -> inV = false
                    "f" -> inF = false
                    "t" -> inT = false
                    "is" -> inIs = false
                    "c" -> {
                        if (currentRow < 1500 && currentCol < 80) {
                            val rawV = vBuf.toString()
                            val formula = fBuf.toString().takeIf { it.isNotBlank() }?.let { "=$it" }
                            val xf = styles.xfs.getOrNull(currentStyleIdx)
                            val display = when (currentType) {
                                "s" -> {
                                    val idx = rawV.toIntOrNull()
                                    if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else rawV
                                }
                                "inlineStr" -> isBuf.toString()
                                "b" -> if (rawV == "1") "TRUE" else "FALSE"
                                "str" -> rawV
                                else -> formatNumericByStyle(rawV, xf?.numFmtId ?: 0, styles.customNumFmts)
                            }
                            val isNum = currentType !in listOf("s", "inlineStr", "str", "b") &&
                                rawV.toDoubleOrNull() != null &&
                                !isDateFormat(xf?.numFmtId ?: 0, styles.customNumFmts)
                            cellMap[currentRow to currentCol] = SpreadsheetCell(
                                row = currentRow,
                                col = currentCol,
                                displayValue = display,
                                formula = formula,
                                isHeader = currentRow == 0,
                                isNumeric = isNum,
                                isBold = currentRow == 0 || (xf?.isBold == true),
                                backgroundColorHex = xf?.fillHex
                            )
                        }
                        currentCol++
                    }
                }
            }
            ev = parser.next()
        }

        // Apply merged cell spans and mark covered cells
        var maxMergeRow = 0
        var maxMergeCol = 0
        for (ref in mergedRefs) {
            val parts = ref.split(':')
            if (parts.size == 2) {
                val (r1, c1) = parseCellRef(parts[0])
                val (r2, c2) = parseCellRef(parts[1])
                val minR = minOf(r1, r2).coerceIn(0, 1499)
                val maxR = maxOf(r1, r2).coerceIn(0, 1499)
                val minC = minOf(c1, c2).coerceIn(0, 79)
                val maxC = maxOf(c1, c2).coerceIn(0, 79)
                maxMergeRow = maxOf(maxMergeRow, maxR)
                maxMergeCol = maxOf(maxMergeCol, maxC)
                val topLeft = cellMap[minR to minC] ?: SpreadsheetCell(minR, minC, "", isHeader = minR == 0)
                cellMap[minR to minC] = topLeft.copy(
                    colSpan = (maxC - minC + 1).coerceAtLeast(1),
                    rowSpan = (maxR - minR + 1).coerceAtLeast(1)
                )
                for (r in minR..maxR) {
                    for (c in minC..maxC) {
                        if (r != minR || c != minC) {
                            val existing = cellMap[r to c] ?: SpreadsheetCell(r, c, "", isHeader = r == 0)
                            cellMap[r to c] = existing.copy(isCoveredByMerge = true)
                        }
                    }
                }
            }
        }

        val maxRow = maxOf(cellMap.keys.maxOfOrNull { it.first } ?: 0, maxMergeRow).coerceIn(0, 1499)
        val maxCol = maxOf(cellMap.keys.maxOfOrNull { it.second } ?: 0, maxMergeCol).coerceIn(0, 79)
        val grid = (0..maxRow).map { r ->
            (0..maxCol).map { c ->
                cellMap[r to c] ?: SpreadsheetCell(r, c, "", isHeader = r == 0)
            }
        }
        return SpreadsheetSheet(
            name = sheetName,
            rowCount = maxRow + 1,
            colCount = maxCol + 1,
            rows = grid,
            frozenRows = frozenRows,
            frozenCols = frozenCols,
            mergedInfo = mergedRefs
        )
    }

    private fun isDateFormat(numFmtId: Int, custom: Map<Int, String>): Boolean {
        if (numFmtId in 14..22 || numFmtId in 45..47) return true
        val code = custom[numFmtId]?.lowercase() ?: return false
        val stripped = code.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\[[^]]*]"), "")
        return (stripped.contains('y') || stripped.contains('d') || stripped.contains("mm")) && !stripped.contains("0.0")
    }

    private fun formatNumericByStyle(raw: String, numFmtId: Int, custom: Map<Int, String>): String {
        val num = raw.toDoubleOrNull() ?: return raw
        if (isDateFormat(numFmtId, custom) && num in 1.0..100000.0) {
            return runCatching {
                val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                    clear()
                    set(1899, Calendar.DECEMBER, 30)
                    add(Calendar.DATE, num.toInt())
                }
                SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.format(cal.time)
            }.getOrDefault(raw)
        }
        val code = custom[numFmtId].orEmpty()
        return when {
            numFmtId in listOf(9, 10) || code.contains('%') -> {
                if (numFmtId == 9) String.format(Locale.US, "%.0f%%", num * 100.0)
                else String.format(Locale.US, "%.2f%%", num * 100.0)
            }
            numFmtId in listOf(2, 4) -> String.format(Locale.US, "%,.2f", num)
            numFmtId in listOf(5, 6, 7, 8, 44) || code.contains('$') -> String.format(Locale.US, "$%,.2f", num)
            else -> if (raw.endsWith(".0")) raw.removeSuffix(".0") else raw
        }
    }

    private fun normalizeZipPath(baseDir: String, target: String): String {
        val raw = if (target.startsWith("/")) {
            target.trimStart('/')
        } else {
            val clean = target.removePrefix("./")
            if (baseDir.isEmpty() || clean.startsWith("$baseDir/")) clean else "$baseDir/$clean"
        }
        val stack = ArrayDeque<String>()
        for (part in raw.split('/')) {
            when (part) {
                "", "." -> {}
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(part)
            }
        }
        return stack.joinToString("/")
    }

    private fun parseCellRef(ref: String): Pair<Int, Int> {
        var col = 0
        var rowStr = ""
        for (ch in ref) {
            if (ch.isLetter()) {
                col = col * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else if (ch.isDigit()) {
                rowStr += ch
            }
        }
        val row = (rowStr.toIntOrNull() ?: 1) - 1
        return row.coerceAtLeast(0) to (col - 1).coerceAtLeast(0)
    }

    private fun parseXls(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source)
            ?: return DocumentOpenResult.Error("Unable to read XLS file.")
        val (extracted, hasMacros) = Ole2BinaryParser.extractLegacyXlsSheets(bytes)
        if (extracted.isEmpty()) {
            return DocumentOpenResult.Error(
                "Could not extract worksheets from this legacy .xls file (may be encrypted or pre-BIFF8).",
                DocumentFormat.XLS
            )
        }
        val sheets = extracted.map { (name, rows) ->
            val maxC = (rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
            val cells = rows.mapIndexed { rIdx, row ->
                (0 until maxC).map { cIdx ->
                    val v = row.getOrElse(cIdx) { "" }
                    SpreadsheetCell(
                        row = rIdx,
                        col = cIdx,
                        displayValue = v,
                        isHeader = rIdx == 0,
                        isNumeric = v.toDoubleOrNull() != null
                    )
                }
            }
            SpreadsheetSheet(name = name, rowCount = cells.size, colCount = maxC, rows = cells)
        }
        val notes = buildList {
            add("Parsed via OLE2 BIFF8 extractor.")
            if (hasMacros) add("Macros detected and disabled for safety.")
        }
        return buildSuccessSession(source, sheets, notes, hasMacros)
    }

    private fun parseXlsbSummary(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "xlsb")
            ?: return DocumentOpenResult.Error("Unable to read XLSB file.")
        return try {
            ZipFile(tempFile).use { zip ->
                val entries = zip.entries().toList().map { it.name }
                val sheetEntries = entries.filter { it.startsWith("xl/worksheets/") }
                val rows = listOf(
                    listOf(
                        SpreadsheetCell(0, 0, "Package Component", isHeader = true, isBold = true),
                        SpreadsheetCell(0, 1, "Status / Details", isHeader = true, isBold = true)
                    ),
                    listOf(
                        SpreadsheetCell(1, 0, "Format"),
                        SpreadsheetCell(1, 1, "Excel Binary Workbook (.xlsb / BIFF12)")
                    ),
                    listOf(
                        SpreadsheetCell(2, 0, "Worksheet Streams"),
                        SpreadsheetCell(2, 1, "${sheetEntries.size} binary worksheet(s) detected")
                    ),
                    listOf(
                        SpreadsheetCell(3, 0, "Limitation"),
                        SpreadsheetCell(3, 1, "BIFF12 binary cell streams are not decoded natively; export to .xlsx for full grid rendering.")
                    )
                )
                buildSuccessSession(
                    source = source,
                    sheets = listOf(SpreadsheetSheet("Workbook Info", rows.size, 2, rows)),
                    notes = listOf("XLSB uses proprietary BIFF12 binary records; metadata and structure are shown."),
                    hasMacros = entries.any { it.contains("vbaProject", true) }
                )
            }
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to inspect XLSB: ${t.message}")
        } finally {
            tempFile.delete()
        }
    }

    private fun parseOds(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "ods")
            ?: return DocumentOpenResult.Error("Unable to read ODS file.")
        return try {
            ZipFile(tempFile).use { zip ->
                val contentEntry = zip.getEntry("content.xml")
                    ?: return DocumentOpenResult.Error("Invalid ODS: missing content.xml")
                val xml = zip.getInputStream(contentEntry).bufferedReader(Charsets.UTF_8).readText()
                val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(StringReader(xml)) }
                val sheets = mutableListOf<SpreadsheetSheet>()
                var currentSheetName = "Sheet 1"
                val rowsBuffer = mutableListOf<List<SpreadsheetCell>>()
                var currentRowCells = mutableListOf<SpreadsheetCell>()
                var inTable = false
                var inRow = false
                var inCell = false
                var cellRepeat = 1
                var cellFormula: String? = null
                val cellText = StringBuilder()

                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (ev) {
                        XmlPullParser.START_TAG -> when (tag) {
                            "table" -> {
                                inTable = true
                                currentSheetName = parser.getAttributeValue(null, "table:name") ?: "Sheet ${sheets.size + 1}"
                                rowsBuffer.clear()
                            }
                            "table-row" -> if (inTable && rowsBuffer.size < 1500) {
                                inRow = true
                                currentRowCells = mutableListOf()
                            }
                            "table-cell" -> if (inRow && currentRowCells.size < 80) {
                                inCell = true
                                cellRepeat = (parser.getAttributeValue(null, "table:number-columns-repeated")?.toIntOrNull() ?: 1).coerceIn(1, 20)
                                cellFormula = parser.getAttributeValue(null, "table:formula")?.removePrefix("of:")
                                cellText.clear()
                            }
                        }
                        XmlPullParser.TEXT -> if (inCell) cellText.append(parser.text ?: "")
                        XmlPullParser.END_TAG -> when (tag) {
                            "table-cell" -> if (inCell) {
                                val v = cellText.toString().trim()
                                val rIdx = rowsBuffer.size
                                repeat(cellRepeat) {
                                    if (currentRowCells.size < 80) {
                                        val cIdx = currentRowCells.size
                                        currentRowCells.add(
                                            SpreadsheetCell(
                                                row = rIdx,
                                                col = cIdx,
                                                displayValue = v,
                                                formula = cellFormula,
                                                isHeader = rIdx == 0,
                                                isNumeric = v.toDoubleOrNull() != null
                                            )
                                        )
                                    }
                                }
                                inCell = false
                            }
                            "table-row" -> if (inRow) {
                                if (currentRowCells.any { it.displayValue.isNotBlank() } || rowsBuffer.isEmpty()) {
                                    rowsBuffer.add(currentRowCells)
                                }
                                inRow = false
                            }
                            "table" -> if (inTable) {
                                val maxCols = (rowsBuffer.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
                                val normalized = rowsBuffer.mapIndexed { rIdx, r ->
                                    if (r.size == maxCols) r else r + (r.size until maxCols).map { cIdx ->
                                        SpreadsheetCell(rIdx, cIdx, "", isHeader = rIdx == 0)
                                    }
                                }
                                sheets.add(SpreadsheetSheet(currentSheetName, normalized.size, maxCols, normalized))
                                inTable = false
                            }
                        }
                    }
                    ev = parser.next()
                }
                if (sheets.isEmpty()) return DocumentOpenResult.Error("No worksheets found in ODS.")
                buildSuccessSession(source, sheets, emptyList(), false)
            }
        } catch (t: Throwable) {
            DocumentOpenResult.Error("Failed to parse ODS: ${t.message}")
        } finally {
            tempFile.delete()
        }
    }

    private fun parseDelimited(
        context: Context,
        source: DocumentSource,
        autoDetectDelimiter: Boolean,
        defaultDelimiter: Char
    ): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source)
            ?: return DocumentOpenResult.Error("Unable to read delimited spreadsheet.")
        val (text, encoding) = decodeBytesWithFallback(bytes)
        val delimiter = if (autoDetectDelimiter) detectDelimiter(text) else defaultDelimiter
        val parsedRows = parseCsvLines(text, delimiter, maxRows = 2000)
        val maxCols = (parsedRows.maxOfOrNull { it.size } ?: 1).coerceIn(1, 100)
        val cellRows = parsedRows.mapIndexed { rIdx, row ->
            (0 until maxCols).map { cIdx ->
                val v = row.getOrElse(cIdx) { "" }
                SpreadsheetCell(
                    row = rIdx,
                    col = cIdx,
                    displayValue = v,
                    isHeader = rIdx == 0,
                    isBold = rIdx == 0,
                    isNumeric = v.replace(",", "").toDoubleOrNull() != null
                )
            }
        }
        val delimLabel = when (delimiter) {
            ';' -> "Semicolon (;)"
            '\t' -> "Tab (\\t)"
            '|' -> "Pipe (|)"
            else -> "Comma (,)"
        }
        val sheet = SpreadsheetSheet(
            name = source.displayName.substringBeforeLast('.'),
            rowCount = cellRows.size,
            colCount = maxCols,
            rows = cellRows,
            frozenRows = if (cellRows.size > 1) 1 else 0
        )
        return buildSuccessSession(
            source = source,
            sheets = listOf(sheet),
            notes = listOf("Delimiter: $delimLabel • Encoding: $encoding"),
            hasMacros = false,
            encoding = encoding
        )
    }

    private fun decodeBytesWithFallback(bytes: ByteArray): Pair<String, String> {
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
            String(bytes, Charset.forName("ISO-8859-1")) to "ISO-8859-1"
        } else {
            utf8 to "UTF-8"
        }
    }

    private fun detectDelimiter(text: String): Char {
        val sampleLines = text.lineSequence().filter { it.isNotBlank() }.take(8).toList()
        if (sampleLines.isEmpty()) return ','
        val candidates = listOf(',', ';', '\t', '|')
        return candidates.maxByOrNull { d ->
            val counts = sampleLines.map { line ->
                var inQ = false
                var cnt = 0
                for (ch in line) {
                    if (ch == '"') inQ = !inQ
                    else if (!inQ && ch == d) cnt++
                }
                cnt
            }
            val nonZero = counts.count { it > 0 }
            val total = counts.sum()
            if (nonZero == 0) 0 else nonZero * 100 + total
        } ?: ','
    }

    private fun parseCsvLines(text: String, delimiter: Char, maxRows: Int): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length && rows.size < maxRows) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == delimiter -> {
                    currentRow.add(field.toString().trim())
                    field.clear()
                }
                c == '\n' -> {
                    currentRow.add(field.toString().trim())
                    field.clear()
                    if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow)
                    currentRow = mutableListOf()
                }
                c == '\r' -> {}
                else -> field.append(c)
            }
            i++
        }
        if ((field.isNotEmpty() || currentRow.isNotEmpty()) && rows.size < maxRows) {
            currentRow.add(field.toString().trim())
            rows.add(currentRow)
        }
        return rows
    }

    private fun parseDif(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source)
            ?: return DocumentOpenResult.Error("Unable to read DIF file.")
        val lines = String(bytes, Charsets.UTF_8).lines()
        val rows = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val l = lines[i].trim()
            if (l == "-1,0" && i + 1 < lines.size) {
                val next = lines[i + 1].trim()
                if (next == "BOT") {
                    if (current.isNotEmpty()) rows.add(current)
                    current = mutableListOf()
                } else if (next == "EOD") {
                    if (current.isNotEmpty()) rows.add(current)
                    break
                }
                i += 2
            } else if (l.startsWith("0,") && i + 1 < lines.size) {
                val num = l.substringAfter(',').trim()
                current.add(num)
                i += 2
            } else if (l.startsWith("1,") && i + 1 < lines.size) {
                current.add(lines[i + 1].trim().removeSurrounding("\""))
                i += 2
            } else {
                i++
            }
        }
        val maxCols = (rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
        val cellRows = rows.mapIndexed { r, row ->
            (0 until maxCols).map { c ->
                val v = row.getOrElse(c) { "" }
                SpreadsheetCell(r, c, v, isHeader = r == 0, isNumeric = v.toDoubleOrNull() != null)
            }
        }
        return buildSuccessSession(source, listOf(SpreadsheetSheet("DIF Table", cellRows.size, maxCols, cellRows)), emptyList(), false)
    }

    private fun parseSylk(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source)
            ?: return DocumentOpenResult.Error("Unable to read SYLK file.")
        val lines = String(bytes, Charsets.UTF_8).lines()
        val map = mutableMapOf<Pair<Int, Int>, String>()
        var curR = 0
        var curC = 0
        for (line in lines) {
            if (!line.startsWith("C;")) continue
            val parts = line.split(';')
            var value: String? = null
            for (p in parts.drop(1)) {
                when {
                    p.startsWith("Y") -> curR = (p.drop(1).toIntOrNull() ?: 1) - 1
                    p.startsWith("X") -> curC = (p.drop(1).toIntOrNull() ?: 1) - 1
                    p.startsWith("K") -> value = p.drop(1).removeSurrounding("\"")
                }
            }
            if (value != null && curR >= 0 && curC >= 0) {
                map[curR to curC] = value
            }
        }
        val maxR = (map.keys.maxOfOrNull { it.first } ?: 0).coerceIn(0, 1000)
        val maxC = (map.keys.maxOfOrNull { it.second } ?: 0).coerceIn(0, 60)
        val grid = (0..maxR).map { r ->
            (0..maxC).map { c ->
                val v = map[r to c] ?: ""
                SpreadsheetCell(r, c, v, isHeader = r == 0, isNumeric = v.toDoubleOrNull() != null)
            }
        }
        return buildSuccessSession(source, listOf(SpreadsheetSheet("SYLK Sheet", grid.size, maxC + 1, grid)), emptyList(), false)
    }

    private fun buildSuccessSession(
        source: DocumentSource,
        sheets: List<SpreadsheetSheet>,
        notes: List<String>,
        hasMacros: Boolean,
        encoding: String? = null
    ): DocumentOpenResult.Success {
        val flatText = sheets.joinToString("\n") { s ->
            s.rows.take(200).joinToString("\n") { r -> r.joinToString(" ") { it.displayValue } }
        }
        val warnings = if (hasMacros) listOf("Macros detected and stripped for safety") else emptyList()
        val stats = DocumentIntelligence.computeStats(
            text = flatText,
            pageCount = sheets.size,
            tableCount = sheets.size,
            warnings = warnings
        )
        val session = DocumentSession(
            source = source,
            metadata = DocumentMetadata(
                pageCount = sheets.size,
                hasMacrosStripped = hasMacros,
                encoding = encoding,
                stats = stats,
                extraAttributes = mapOf(
                    "Worksheets" to sheets.size.toString(),
                    "Total Rows" to sheets.sumOf { it.rowCount }.toString(),
                    "Merged Ranges" to sheets.sumOf { it.mergedInfo.size }.toString()
                )
            ),
            content = DocumentContent.SpreadsheetContent(sheets = sheets, notes = notes),
            searchProvider = { query ->
                val hits = mutableListOf<SearchHit>()
                sheets.forEachIndexed { sIdx, sheet ->
                    sheet.rows.forEach { row ->
                        row.forEach { cell ->
                            if (cell.displayValue.contains(query, ignoreCase = true)) {
                                val colLetter = colIndexToLetter(cell.col)
                                hits.add(
                                    SearchHit(
                                        sectionIndex = sIdx,
                                        sectionLabel = "${sheet.name} • $colLetter${cell.row + 1}",
                                        snippet = cell.displayValue
                                    )
                                )
                            }
                        }
                    }
                }
                hits.take(150)
            }
        )
        return DocumentOpenResult.Success(session)
    }

    companion object {
        fun colIndexToLetter(index: Int): String {
            var n = index + 1
            val sb = StringBuilder()
            while (n > 0) {
                val rem = (n - 1) % 26
                sb.append(('A' + rem))
                n = (n - 1) / 26
            }
            return sb.reverse().toString()
        }
    }
}
