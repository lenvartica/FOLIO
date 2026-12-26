package com.example.engine.modules

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset

/**
 * Enhanced pure-Kotlin OLE2 Compound File Binary Format (CFBF) reader and legacy binary Office
 * (.doc, .xls, .ppt) safe text & record extractor. Includes Word 97-2003 piece-table (UTF-16LE +
 * Windows-1252) extraction and BIFF8 Excel LABEL/MULRK/FORMULA records. Never executes macros.
 */
object Ole2BinaryParser {

    private const val END_OF_CHAIN = -2
    private const val FREE_SECT = -1

    data class OleEntry(
        val name: String,
        val type: Int,
        val startSector: Int,
        val size: Long
    )

    fun extractOleStreams(bytes: ByteArray): Map<String, ByteArray> {
        if (bytes.size < 512) return emptyMap()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes[0] != 0xD0.toByte() || bytes[1] != 0xCF.toByte() ||
            bytes[2] != 0x11.toByte() || bytes[3] != 0xE0.toByte()
        ) return emptyMap()

        val sectorShift = buf.getShort(30).toInt() and 0xFFFF
        val sectorSize = 1 shl sectorShift.coerceIn(9, 12)
        val miniSectorShift = buf.getShort(32).toInt() and 0xFFFF
        val miniSectorSize = 1 shl miniSectorShift.coerceIn(6, 9)
        val firstDirSector = buf.getInt(48)
        val miniStreamCutoff = buf.getInt(56)
        val firstMiniFatSector = buf.getInt(60)
        val firstDifatSector = buf.getInt(68)
        val numDifatSectors = buf.getInt(72)

        val fatSectors = mutableListOf<Int>()
        for (i in 0 until 109) {
            val sec = buf.getInt(76 + i * 4)
            if (sec >= 0) fatSectors.add(sec)
        }
        // Follow extended DIFAT chain for larger files
        var difatSec = firstDifatSector
        var difatGuard = 0
        while (difatSec >= 0 && difatGuard < numDifatSectors.coerceAtMost(200)) {
            difatGuard++
            val off = (difatSec + 1) * sectorSize
            if (off + sectorSize > bytes.size) break
            val entriesPerSec = (sectorSize / 4) - 1
            for (i in 0 until entriesPerSec) {
                val sec = buf.getInt(off + i * 4)
                if (sec >= 0) fatSectors.add(sec)
            }
            difatSec = buf.getInt(off + entriesPerSec * 4)
        }

        val fat = mutableListOf<Int>()
        for (sec in fatSectors) {
            val off = (sec + 1) * sectorSize
            if (off + sectorSize <= bytes.size) {
                for (j in 0 until sectorSize / 4) fat.add(buf.getInt(off + j * 4))
            }
        }

        fun readChain(startSector: Int, expectedSize: Int = Int.MAX_VALUE): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            var sec = startSector
            var hops = 0
            while (sec >= 0 && sec != END_OF_CHAIN && sec != FREE_SECT && hops < 25000) {
                hops++
                val off = (sec + 1) * sectorSize
                if (off < 0 || off + sectorSize > bytes.size) break
                val toWrite = minOf(sectorSize, expectedSize - out.size())
                if (toWrite <= 0) break
                out.write(bytes, off, toWrite)
                sec = if (sec < fat.size) fat[sec] else END_OF_CHAIN
            }
            return out.toByteArray()
        }

        val dirBytes = readChain(firstDirSector)
        val entries = mutableListOf<OleEntry>()
        var rootStreamBytes = ByteArray(0)
        var dirOffset = 0
        while (dirOffset + 128 <= dirBytes.size) {
            val dBuf = ByteBuffer.wrap(dirBytes, dirOffset, 128).order(ByteOrder.LITTLE_ENDIAN)
            val nameLen = dBuf.getShort(64).toInt() and 0xFFFF
            val type = dBuf.get(66).toInt() and 0xFF
            val startSec = dBuf.getInt(116)
            val size = dBuf.getInt(120).toLong() and 0xFFFFFFFFL
            val rawNameLen = (nameLen - 2).coerceIn(0, 62)
            val name = if (rawNameLen > 0) String(dirBytes, dirOffset, rawNameLen, Charsets.UTF_16LE) else ""
            entries.add(OleEntry(name, type, startSec, size))
            if (type == 5 && startSec >= 0) {
                rootStreamBytes = readChain(startSec, size.toInt().coerceAtMost(24 * 1024 * 1024))
            }
            dirOffset += 128
        }

        val miniFatBytes = if (firstMiniFatSector >= 0) readChain(firstMiniFatSector) else ByteArray(0)
        val miniFat = IntArray(miniFatBytes.size / 4)
        if (miniFatBytes.isNotEmpty()) {
            val mBuf = ByteBuffer.wrap(miniFatBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in miniFat.indices) miniFat[i] = mBuf.getInt(i * 4)
        }

        fun readMiniChain(startMiniSec: Int, size: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            var sec = startMiniSec
            var hops = 0
            while (sec >= 0 && sec != END_OF_CHAIN && hops < 30000 && out.size() < size) {
                hops++
                val off = sec * miniSectorSize
                if (off < 0 || off + miniSectorSize > rootStreamBytes.size) break
                val toWrite = minOf(miniSectorSize, size - out.size())
                out.write(rootStreamBytes, off, toWrite)
                sec = if (sec < miniFat.size) miniFat[sec] else END_OF_CHAIN
            }
            return out.toByteArray()
        }

        val result = linkedMapOf<String, ByteArray>()
        for (entry in entries) {
            if (entry.type == 2 && entry.name.isNotBlank() && entry.size > 0 && entry.size <= 24 * 1024 * 1024) {
                val data = if (entry.size < miniStreamCutoff && rootStreamBytes.isNotEmpty()) {
                    readMiniChain(entry.startSector, entry.size.toInt())
                } else {
                    readChain(entry.startSector, entry.size.toInt())
                }
                result[entry.name] = data
            }
        }
        return result
    }

    /**
     * Parses Word 97-2003 FIB + Table stream piece table (CLX/PlcPcd) so real UTF-16LE and
     * Windows-1252 DOC text renders accurately, with graceful stream fallback.
     */
    fun extractLegacyDocParagraphs(bytes: ByteArray): Pair<List<String>, Boolean> {
        val streams = extractOleStreams(bytes)
        val hasMacros = streams.keys.any { it.contains("Macros", true) || it.contains("VBA", true) }
        val wordDoc = streams["WordDocument"] ?: return emptyList<String>() to hasMacros

        // Attempt piece-table extraction first (Word 97+)
        if (wordDoc.size >= 0x01AA) {
            val buf = ByteBuffer.wrap(wordDoc).order(ByteOrder.LITTLE_ENDIAN)
            val flags = buf.getShort(0x000A).toInt() and 0xFFFF
            val use1Table = (flags and 0x0200) != 0
            val tableStream = streams[if (use1Table) "1Table" else "0Table"]
                ?: streams["1Table"] ?: streams["0Table"]
            val fcClx = runCatching { buf.getInt(0x01A2) }.getOrDefault(-1)
            val lcbClx = runCatching { buf.getInt(0x01A6) }.getOrDefault(0)
            if (tableStream != null && fcClx >= 0 && lcbClx > 8 && fcClx + lcbClx <= tableStream.size) {
                val pieceText = extractFromPieceTable(wordDoc, tableStream, fcClx, lcbClx)
                if (pieceText.isNotEmpty()) return pieceText to hasMacros
            }

            // Secondary fallback: fcMin..fcMac range
            val fcMin = runCatching { buf.getInt(0x0018) }.getOrDefault(0)
            val fcMac = runCatching { buf.getInt(0x001C) }.getOrDefault(0)
            if (fcMin in 512 until wordDoc.size && fcMac in (fcMin + 1)..wordDoc.size) {
                val slice = wordDoc.copyOfRange(fcMin, fcMac)
                val paras = extractReadableTextRuns(slice)
                if (paras.isNotEmpty()) return paras to hasMacros
            }
        }

        val combined = streams.entries
            .filter { !it.key.contains("Macros", true) && !it.key.contains("VBA", true) }
            .flatMap { extractReadableTextRuns(it.value) }
        return combined to hasMacros
    }

    private fun extractFromPieceTable(wordDoc: ByteArray, table: ByteArray, fcClx: Int, lcbClx: Int): List<String> {
        var pos = fcClx
        val end = (fcClx + lcbClx).coerceAtMost(table.size)
        val tBuf = ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN)
        while (pos < end) {
            val clxt = table[pos].toInt() and 0xFF
            if (clxt == 0x01) { // Prc
                if (pos + 3 > end) break
                val cbGrpprl = tBuf.getShort(pos + 1).toInt() and 0xFFFF
                pos += 3 + cbGrpprl
            } else if (clxt == 0x02) { // Pcdt
                if (pos + 5 > end) break
                val lcb = tBuf.getInt(pos + 1)
                val pStart = pos + 5
                if (lcb < 12 || pStart + lcb > end) break
                val nPieces = (lcb - 4) / 12
                if (nPieces <= 0 || nPieces > 50000) break
                val cps = IntArray(nPieces + 1) { i -> tBuf.getInt(pStart + i * 4) }
                val pcdBase = pStart + (nPieces + 1) * 4
                val sb = StringBuilder()
                val win1252 = Charset.forName("windows-1252")
                for (i in 0 until nPieces) {
                    val charCount = (cps[i + 1] - cps[i]).coerceIn(0, 500_000)
                    val fcRaw = tBuf.getInt(pcdBase + i * 8 + 2)
                    val isCompressed = (fcRaw and 0x40000000) != 0
                    val fc = fcRaw and 0x3FFFFFFF
                    if (isCompressed) {
                        val byteOffset = fc / 2
                        if (byteOffset in 0 until wordDoc.size) {
                            val len = minOf(charCount, wordDoc.size - byteOffset)
                            sb.append(String(wordDoc, byteOffset, len, win1252))
                        }
                    } else {
                        if (fc in 0 until wordDoc.size) {
                            val len = minOf(charCount * 2, wordDoc.size - fc)
                            if (len >= 2) sb.append(String(wordDoc, fc, len - (len % 2), Charsets.UTF_16LE))
                        }
                    }
                }
                return sb.toString()
                    .replace('\r', '\n')
                    .replace('\u0007', '\t')
                    .replace('\u000B', '\n')
                    .replace('\u000C', '\n')
                    .replace(Regex("[\\u0000-\\u0008\\u000E-\\u001F]"), "")
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
            } else break
        }
        return emptyList()
    }

    fun extractLegacyPptSlides(bytes: ByteArray): Pair<List<List<String>>, Boolean> {
        val streams = extractOleStreams(bytes)
        val hasMacros = streams.keys.any { it.contains("VBA", true) }
        val pptStream = streams["PowerPoint Document"] ?: return emptyList<List<String>>() to hasMacros
        val slides = mutableListOf<MutableList<String>>()
        var currentSlide = mutableListOf<String>()
        var offset = 0
        val buf = ByteBuffer.wrap(pptStream).order(ByteOrder.LITTLE_ENDIAN)
        while (offset + 8 <= pptStream.size) {
            val verInst = buf.getShort(offset).toInt() and 0xFFFF
            val ver = verInst and 0x0F
            val recType = buf.getShort(offset + 2).toInt() and 0xFFFF
            val recLen = buf.getInt(offset + 4)
            if (recLen < 0 || offset + 8 + recLen > pptStream.size) break
            when (recType) {
                0x03EE -> {
                    if (currentSlide.isNotEmpty()) {
                        slides.add(currentSlide)
                        currentSlide = mutableListOf()
                    }
                }
                0x0FA0 -> if (recLen > 0) {
                    val txt = String(pptStream, offset + 8, recLen, Charsets.UTF_16LE).replace('\r', '\n').trim()
                    if (txt.isNotBlank()) currentSlide.add(txt)
                }
                0x0FA8 -> if (recLen > 0) {
                    val txt = String(pptStream, offset + 8, recLen, Charset.forName("windows-1252")).replace('\r', '\n').trim()
                    if (txt.isNotBlank()) currentSlide.add(txt)
                }
            }
            offset += if (ver == 0x0F) 8 else 8 + recLen
        }
        if (currentSlide.isNotEmpty()) slides.add(currentSlide)
        return slides to hasMacros
    }

    fun extractLegacyXlsSheets(bytes: ByteArray): Pair<List<Pair<String, List<List<String>>>>, Boolean> {
        val streams = extractOleStreams(bytes)
        val hasMacros = streams.keys.any { it.contains("VBA", true) || it.contains("Macros", true) }
        val wb = streams["Workbook"] ?: streams["Book"] ?: return emptyList<Pair<String, List<List<String>>>>() to hasMacros
        val buf = ByteBuffer.wrap(wb).order(ByteOrder.LITTLE_ENDIAN)

        val sheetNames = mutableListOf<String>()
        val sstStrings = mutableListOf<String>()
        val sheetCells = mutableListOf<MutableMap<Pair<Int, Int>, String>>()

        var offset = 0
        var activeSheetIdx = -1
        while (offset + 4 <= wb.size) {
            val recId = buf.getShort(offset).toInt() and 0xFFFF
            val recLen = buf.getShort(offset + 2).toInt() and 0xFFFF
            val dataStart = offset + 4
            if (dataStart + recLen > wb.size) break

            when (recId) {
                0x0809 -> { // BOF
                    val bofType = if (recLen >= 4) buf.getShort(dataStart + 2).toInt() and 0xFFFF else 0
                    if (bofType == 0x0010) {
                        activeSheetIdx++
                        while (sheetCells.size <= activeSheetIdx) sheetCells.add(mutableMapOf())
                    }
                }
                0x0085 -> if (recLen >= 8) {
                    val cch = wb[dataStart + 6].toInt() and 0xFF
                    val flags = wb[dataStart + 7].toInt() and 0xFF
                    val isUnicode = (flags and 0x01) != 0
                    val nameBytes = if (isUnicode) cch * 2 else cch
                    if (8 + nameBytes <= recLen) {
                        sheetNames.add(String(wb, dataStart + 8, nameBytes, if (isUnicode) Charsets.UTF_16LE else Charsets.ISO_8859_1))
                    }
                }
                0x00FC -> parseBiff8Sst(wb, dataStart, recLen, sstStrings)
                0x00FD -> if (activeSheetIdx >= 0 && recLen >= 10) { // LABEL_SST
                    val r = buf.getShort(dataStart).toInt() and 0xFFFF
                    val c = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    val sstIdx = buf.getInt(dataStart + 6)
                    sheetCells[activeSheetIdx][r to c] = sstStrings.getOrElse(sstIdx) { "" }
                }
                0x0204 -> if (activeSheetIdx >= 0 && recLen >= 9) { // LABEL
                    val r = buf.getShort(dataStart).toInt() and 0xFFFF
                    val c = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    val cch = buf.getShort(dataStart + 6).toInt() and 0xFFFF
                    val flags = wb[dataStart + 8].toInt() and 0xFF
                    val isUni = (flags and 0x01) != 0
                    val nb = if (isUni) cch * 2 else cch
                    if (9 + nb <= recLen) {
                        sheetCells[activeSheetIdx][r to c] = String(wb, dataStart + 9, nb, if (isUni) Charsets.UTF_16LE else Charsets.ISO_8859_1)
                    }
                }
                0x0203 -> if (activeSheetIdx >= 0 && recLen >= 14) { // NUMBER
                    val r = buf.getShort(dataStart).toInt() and 0xFFFF
                    val c = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    sheetCells[activeSheetIdx][r to c] = formatNum(buf.getDouble(dataStart + 6))
                }
                0x0006 -> if (activeSheetIdx >= 0 && recLen >= 14) { // FORMULA cached numeric
                    val r = buf.getShort(dataStart).toInt() and 0xFFFF
                    val c = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    val marker = buf.getShort(dataStart + 12).toInt() and 0xFFFF
                    if (marker != 0xFFFF) {
                        sheetCells[activeSheetIdx][r to c] = formatNum(buf.getDouble(dataStart + 6))
                    }
                }
                0x027E -> if (activeSheetIdx >= 0 && recLen >= 10) { // RK
                    val r = buf.getShort(dataStart).toInt() and 0xFFFF
                    val c = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    sheetCells[activeSheetIdx][r to c] = decodeRk(buf.getInt(dataStart + 6))
                }
                0x00BD -> if (activeSheetIdx >= 0 && recLen >= 6) { // MULRK
                    val r = buf.getShort(dataStart).toInt() and 0xFFFF
                    val firstCol = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    val numRks = (recLen - 6) / 6
                    for (k in 0 until numRks) {
                        val rk = buf.getInt(dataStart + 4 + k * 6 + 2)
                        sheetCells[activeSheetIdx][r to (firstCol + k)] = decodeRk(rk)
                    }
                }
            }
            offset = dataStart + recLen
        }

        val out = sheetCells.mapIndexed { idx, map ->
            val name = sheetNames.getOrElse(idx) { "Sheet ${idx + 1}" }
            val maxR = (map.keys.maxOfOrNull { it.first } ?: 0).coerceAtMost(800)
            val maxC = (map.keys.maxOfOrNull { it.second } ?: 0).coerceAtMost(60)
            name to (0..maxR).map { r -> (0..maxC).map { c -> map[r to c] ?: "" } }
        }
        return out to hasMacros
    }

    private fun formatNum(d: Double): String =
        if (d.isFinite() && d % 1.0 == 0.0 && kotlin.math.abs(d) < 1e12) d.toLong().toString() else d.toString()

    private fun parseBiff8Sst(wb: ByteArray, start: Int, len: Int, out: MutableList<String>) {
        if (len < 8) return
        val buf = ByteBuffer.wrap(wb, start, len).order(ByteOrder.LITTLE_ENDIAN)
        val totalUnique = buf.getInt(4).coerceIn(0, 15000)
        var pos = 8
        for (i in 0 until totalUnique) {
            if (pos + 3 > len) break
            val cch = buf.getShort(pos).toInt() and 0xFFFF
            val flags = wb[start + pos + 2].toInt() and 0xFF
            pos += 3
            val isUnicode = (flags and 0x01) != 0
            val hasExt = (flags and 0x04) != 0
            val hasRich = (flags and 0x08) != 0
            val richRuns = if (hasRich && pos + 2 <= len) {
                val r = buf.getShort(pos).toInt() and 0xFFFF; pos += 2; r
            } else 0
            val extLen = if (hasExt && pos + 4 <= len) {
                val e = buf.getInt(pos); pos += 4; e
            } else 0
            val byteLen = if (isUnicode) cch * 2 else cch
            if (pos + byteLen > len) break
            out.add(String(wb, start + pos, byteLen, if (isUnicode) Charsets.UTF_16LE else Charsets.ISO_8859_1))
            pos += byteLen + richRuns * 4 + extLen
        }
    }

    private fun decodeRk(rk: Int): String {
        val isDiv100 = (rk and 0x01) != 0
        val isInt = (rk and 0x02) != 0
        val value = if (isInt) (rk shr 2).toDouble() else java.lang.Double.longBitsToDouble((rk and -4).toLong() shl 32)
        return formatNum(if (isDiv100) value / 100.0 else value)
    }

    private fun extractReadableTextRuns(data: ByteArray): List<String> {
        val sb = StringBuilder()
        for (b in data) {
            val ch = b.toInt() and 0xFF
            when {
                ch == 0x0D || ch == 0x0A -> sb.append('\n')
                ch == 0x09 -> sb.append('\t')
                ch in 0x20..0x7E -> sb.append(ch.toChar())
                else -> if (sb.isNotEmpty() && sb.last() != '\n') sb.append(' ')
            }
        }
        return sb.toString().lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { line -> line.length >= 3 && line.count { it.isLetterOrDigit() } >= 2 }
    }
}
