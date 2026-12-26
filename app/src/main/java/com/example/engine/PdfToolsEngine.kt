package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.local.AnnotationEntity
import com.example.engine.modules.EngineIoUtils
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfToolsEngine {

    suspend fun mergePdfs(context: Context, sources: List<DocumentSource>): ByteArray? = withContext(Dispatchers.IO) {
        if (sources.isEmpty()) return@withContext null
        val tempFiles = mutableListOf<File>()
        try {
            val merger = PDFMergerUtility()
            val out = ByteArrayOutputStream()
            merger.destinationStream = out
            for (src in sources) {
                val tmp = EngineIoUtils.copyToTempFile(context, src, "pdf") ?: continue
                tempFiles.add(tmp)
                merger.addSource(tmp)
            }
            if (tempFiles.isEmpty()) return@withContext null
            merger.mergeDocuments(null)
            out.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            tempFiles.forEach { it.delete() }
        }
    }

    suspend fun splitOrExtractPages(
        context: Context,
        source: DocumentSource,
        pageIndices: List<Int>
    ): ByteArray? = withContext(Dispatchers.IO) {
        val temp = EngineIoUtils.copyToTempFile(context, source, "pdf") ?: return@withContext null
        try {
            PDDocument.load(temp).use { srcDoc ->
                PDDocument().use { dstDoc ->
                    for (idx in pageIndices) {
                        if (idx in 0 until srcDoc.numberOfPages) {
                            dstDoc.importPage(srcDoc.getPage(idx))
                        }
                    }
                    if (dstDoc.numberOfPages == 0) return@withContext null
                    val out = ByteArrayOutputStream()
                    dstDoc.save(out)
                    out.toByteArray()
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            temp.delete()
        }
    }

    suspend fun reorderOrDeletePages(
        context: Context,
        source: DocumentSource,
        newPageOrder: List<Int>
    ): ByteArray? = splitOrExtractPages(context, source, newPageOrder)

    suspend fun rotatePdfPages(
        context: Context,
        source: DocumentSource,
        degreesDelta: Int,
        targetPages: Set<Int>? = null
    ): ByteArray? = withContext(Dispatchers.IO) {
        val temp = EngineIoUtils.copyToTempFile(context, source, "pdf") ?: return@withContext null
        try {
            PDDocument.load(temp).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    if (targetPages == null || i in targetPages) {
                        val page = doc.getPage(i)
                        val newRot = ((page.rotation + degreesDelta) % 360 + 360) % 360
                        page.rotation = newRot
                    }
                }
                val out = ByteArrayOutputStream()
                doc.save(out)
                out.toByteArray()
            }
        } catch (_: Throwable) {
            null
        } finally {
            temp.delete()
        }
    }

    suspend fun addWatermarkAndPageNumbers(
        context: Context,
        source: DocumentSource,
        watermarkText: String,
        addPageNumbers: Boolean
    ): ByteArray? = withContext(Dispatchers.IO) {
        val temp = EngineIoUtils.copyToTempFile(context, source, "pdf") ?: return@withContext null
        try {
            PDDocument.load(temp).use { doc ->
                val font = PDType1Font.HELVETICA_BOLD
                val normalFont = PDType1Font.HELVETICA
                val total = doc.numberOfPages
                for (i in 0 until total) {
                    val page = doc.getPage(i)
                    val box = page.mediaBox ?: PDRectangle.LETTER
                    val w = box.width
                    val h = box.height
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        if (watermarkText.isNotBlank()) {
                            cs.saveGraphicsState()
                            val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.18f }
                            cs.setGraphicsStateParameters(gs)
                            cs.setNonStrokingColor(0.2f, 0.25f, 0.35f)
                            cs.beginText()
                            val wmSize = (minOf(w, h) / 10f).coerceIn(24f, 64f)
                            cs.setFont(font, wmSize)
                            cs.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(35.0), w * 0.2f, h * 0.38f))
                            cs.showText(watermarkText.take(40))
                            cs.endText()
                            cs.restoreGraphicsState()
                        }
                        if (addPageNumbers) {
                            val label = "Page ${i + 1} of $total"
                            cs.beginText()
                            cs.setNonStrokingColor(0.35f, 0.38f, 0.44f)
                            cs.setFont(normalFont, 10f)
                            cs.newLineAtOffset(w * 0.5f - (label.length * 2.5f), 22f)
                            cs.showText(label)
                            cs.endText()
                        }
                    }
                }
                val out = ByteArrayOutputStream()
                doc.save(out)
                out.toByteArray()
            }
        } catch (_: Throwable) {
            null
        } finally {
            temp.delete()
        }
    }

    suspend fun compressPdf(context: Context, source: DocumentSource): ByteArray? = withContext(Dispatchers.IO) {
        val temp = EngineIoUtils.copyToTempFile(context, source, "pdf") ?: return@withContext null
        try {
            val content = PDDocument.load(temp).use { doc ->
                val count = doc.numberOfPages
                val renderer = android.graphics.pdf.PdfRenderer(
                    android.os.ParcelFileDescriptor.open(temp, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                )
                val pdfDoc = PdfDocument()
                try {
                    for (i in 0 until minOf(count, renderer.pageCount)) {
                        renderer.openPage(i).use { p ->
                            val w = (p.width * 1.15f).toInt().coerceIn(480, 1100)
                            val h = ((p.height.toFloat() / p.width.coerceAtLeast(1)) * w).toInt().coerceIn(600, 1600)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
                            bmp.eraseColor(Color.WHITE)
                            p.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val jpegOut = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 62, jpegOut)
                            bmp.recycle()
                            val compressedBmp = android.graphics.BitmapFactory.decodeByteArray(jpegOut.toByteArray(), 0, jpegOut.size())
                            val pageInfo = PdfDocument.PageInfo.Builder(p.width.coerceAtLeast(1), p.height.coerceAtLeast(1), i + 1).create()
                            val outPage = pdfDoc.startPage(pageInfo)
                            if (compressedBmp != null) {
                                outPage.canvas.drawBitmap(compressedBmp, null, RectF(0f, 0f, pageInfo.pageWidth.toFloat(), pageInfo.pageHeight.toFloat()), null)
                                compressedBmp.recycle()
                            }
                            pdfDoc.finishPage(outPage)
                        }
                    }
                    val out = ByteArrayOutputStream()
                    pdfDoc.writeTo(out)
                    out.toByteArray()
                } finally {
                    pdfDoc.close()
                    renderer.close()
                }
            }
            content
        } catch (_: Throwable) {
            null
        } finally {
            temp.delete()
        }
    }

    suspend fun exportPdfToText(session: DocumentSession): String = withContext(Dispatchers.Default) {
        val c = session.content
        if (c is DocumentContent.PdfContent) {
            c.pageTexts.mapIndexed { idx, txt -> "=== Page ${idx + 1} ===\n${txt.trim()}" }.joinToString("\n\n")
        } else {
            session.extractPlainText(120_000)
        }
    }

    suspend fun exportPdfToHtml(session: DocumentSession): String = withContext(Dispatchers.Default) {
        val title = escapeHtml(session.metadata.title ?: session.source.displayName)
        val body = when (val c = session.content) {
            is DocumentContent.PdfContent -> c.pageTexts.mapIndexed { idx, txt ->
                "<section class=\"page\"><h2>Page ${idx + 1}</h2><p>${escapeHtml(txt).replace("\n", "<br/>")}</p></section>"
            }.joinToString("\n")
            else -> "<pre>${escapeHtml(session.extractPlainText(120_000))}</pre>"
        }
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="UTF-8"/>
          <title>$title</title>
          <style>
            body { font-family: -apple-system, BlinkMacSystemFont, sans-serif; max-width: 820px; margin: 2rem auto; padding: 0 1rem; color: #1e293b; line-height: 1.6; }
            .page { border: 1px solid #e2e8f0; border-radius: 10px; padding: 1.25rem; margin-bottom: 1.5rem; background: #ffffff; }
            h1 { color: #0f172a; }
            h2 { color: #2563eb; font-size: 1rem; margin-top: 0; }
            footer { color: #64748b; font-size: 0.85rem; margin-top: 2rem; }
          </style>
        </head>
        <body>
          <h1>$title</h1>
          $body
          <footer>Exported by Folio • $dateStr</footer>
        </body>
        </html>
        """.trimIndent()
    }

    suspend fun exportPageAsPng(session: DocumentSession, pageIndex: Int): ByteArray? = withContext(Dispatchers.IO) {
        val c = session.content as? DocumentContent.PdfContent ?: return@withContext null
        val bmp = c.renderPage(pageIndex, 1440, 0) ?: return@withContext null
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 96, out)
        bmp.recycle()
        out.toByteArray()
    }

    suspend fun imagesToPdf(bitmaps: List<Bitmap>): ByteArray? = withContext(Dispatchers.IO) {
        if (bitmaps.isEmpty()) return@withContext null
        val pdfDoc = PdfDocument()
        try {
            bitmaps.forEachIndexed { idx, bmp ->
                val pageW = 595 // A4 width pt
                val pageH = 842 // A4 height pt
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                val page = pdfDoc.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                val margin = 24f
                val availW = pageW - margin * 2
                val availH = pageH - margin * 2
                val scale = minOf(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val left = (pageW - drawW) / 2f
                val top = (pageH - drawH) / 2f
                canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), null)
                pdfDoc.finishPage(page)
            }
            val out = ByteArrayOutputStream()
            pdfDoc.writeTo(out)
            out.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            pdfDoc.close()
        }
    }

    suspend fun textDocumentToPdf(title: String, bodyText: String): ByteArray = withContext(Dispatchers.IO) {
        val doc = PDDocument()
        try {
            val pageRect = PDRectangle.A4
            val pageW = pageRect.width
            val pageH = pageRect.height
            val margin = 44f
            val usableW = pageW - margin * 2f
            val titleFont = PDType1Font.HELVETICA_BOLD
            val bodyFont = PDType1Font.HELVETICA
            val titleSize = 18f
            val bodySize = 10.5f
            val footerSize = 8.5f
            val lineHeight = 14.5f

            fun sanitizeWinAnsi(s: String): String {
                val sb = StringBuilder(s.length)
                for (ch in s) {
                    val mapped = when (ch) {
                        '\u2014', '\u2013' -> '-'
                        '\u2018', '\u2019' -> '\''
                        '\u201C', '\u201D' -> '"'
                        '\u2022' -> '*'
                        '\u2026' -> '.'
                        '\t' -> ' '
                        else -> if (ch.code in 32..126 || ch.code in 160..255) ch else ' '
                    }
                    sb.append(mapped)
                }
                return sb.toString()
            }

            fun textWidth(font: PDType1Font, size: Float, text: String): Float =
                runCatching { font.getStringWidth(text) / 1000f * size }.getOrDefault(text.length * size * 0.55f)

            val wrappedLines = mutableListOf<String>()
            for (rawPara in bodyText.ifBlank { "(Empty document)" }.lines()) {
                val para = sanitizeWinAnsi(rawPara)
                if (para.isBlank()) {
                    wrappedLines.add("")
                    continue
                }
                val words = para.split(" ")
                var cur = StringBuilder()
                for (w in words) {
                    val candidate = if (cur.isEmpty()) w else "$cur $w"
                    if (textWidth(bodyFont, bodySize, candidate) <= usableW) {
                        cur = StringBuilder(candidate)
                    } else {
                        if (cur.isNotEmpty()) wrappedLines.add(cur.toString())
                        cur = StringBuilder(w.take(90))
                    }
                }
                if (cur.isNotEmpty()) wrappedLines.add(cur.toString())
            }

            val safeTitle = sanitizeWinAnsi(title.take(70))
            var lineIdx = 0
            var pageNum = 1
            while (lineIdx < wrappedLines.size || pageNum == 1) {
                val page = PDPage(pageRect)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    var y = pageH - margin
                    if (pageNum == 1 && safeTitle.isNotBlank()) {
                        cs.beginText()
                        cs.setFont(titleFont, titleSize)
                        cs.setNonStrokingColor(15, 23, 42)
                        cs.newLineAtOffset(margin, y)
                        cs.showText(safeTitle)
                        cs.endText()
                        y -= 20f
                        cs.setStrokingColor(203, 213, 225)
                        cs.setLineWidth(1f)
                        cs.moveTo(margin, y)
                        cs.lineTo(pageW - margin, y)
                        cs.stroke()
                        y -= 20f
                    }
                    cs.beginText()
                    cs.setFont(bodyFont, bodySize)
                    cs.setNonStrokingColor(30, 41, 59)
                    cs.newLineAtOffset(margin, y)
                    while (lineIdx < wrappedLines.size && y > margin + 22f) {
                        val line = wrappedLines[lineIdx]
                        if (line.isNotEmpty()) {
                            cs.showText(line)
                        }
                        cs.newLineAtOffset(0f, -lineHeight)
                        y -= lineHeight
                        lineIdx++
                    }
                    cs.endText()

                    cs.beginText()
                    cs.setFont(bodyFont, footerSize)
                    cs.setNonStrokingColor(100, 116, 139)
                    cs.newLineAtOffset(margin, 24f)
                    cs.showText("Folio Export - Page $pageNum")
                    cs.endText()
                }
                pageNum++
                if (pageNum > 80) break
            }
            val out = ByteArrayOutputStream()
            doc.save(out)
            out.toByteArray()
        } finally {
            doc.close()
        }
    }

    suspend fun exportAnnotatedPdf(
        session: DocumentSession,
        annotations: List<AnnotationEntity>,
        rotationDegrees: Int = 0
    ): ByteArray? = withContext(Dispatchers.IO) {
        val pdfContent = session.content as? DocumentContent.PdfContent ?: return@withContext null
        val byPage = annotations.groupBy { it.pageIndex }
        val pdfDoc = PdfDocument()
        try {
            for (pIdx in 0 until pdfContent.pageCount) {
                val bmp = pdfContent.renderPage(pIdx, 1190, rotationDegrees) ?: continue
                val pageInfo = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, pIdx + 1).create()
                val page = pdfDoc.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawBitmap(bmp, 0f, 0f, null)
                val pageAnns = byPage[pIdx].orEmpty()
                for (ann in pageAnns) {
                    drawAnnotationOnCanvas(canvas, ann, bmp.width.toFloat(), bmp.height.toFloat())
                }
                bmp.recycle()
                pdfDoc.finishPage(page)
            }
            val out = ByteArrayOutputStream()
            pdfDoc.writeTo(out)
            out.toByteArray()
        } catch (_: Throwable) {
            null
        } finally {
            pdfDoc.close()
        }
    }

    private fun drawAnnotationOnCanvas(canvas: Canvas, ann: AnnotationEntity, w: Float, h: Float) {
        val baseColor = runCatching { Color.parseColor(ann.colorHex) }.getOrDefault(Color.YELLOW)
        val rect = RectF(ann.xFrac * w, ann.yFrac * h, (ann.xFrac + ann.wFrac) * w, (ann.yFrac + ann.hFrac) * h)
        when (ann.type) {
            "HIGHLIGHT" -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = baseColor
                    alpha = 110
                    style = Paint.Style.FILL
                }
                canvas.drawRoundRect(rect, 6f, 6f, p)
            }
            "UNDERLINE" -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = baseColor
                    strokeWidth = 4f
                }
                canvas.drawLine(rect.left, rect.bottom, rect.right, rect.bottom, p)
            }
            "STRIKE" -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = baseColor
                    strokeWidth = 4f
                }
                val midY = (rect.top + rect.bottom) / 2f
                canvas.drawLine(rect.left, midY, rect.right, midY, p)
            }
            "REDACT" -> {
                val p = Paint().apply {
                    color = Color.BLACK
                    style = Paint.Style.FILL
                }
                canvas.drawRect(rect, p)
            }
            "SHAPE_RECT" -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = baseColor
                    strokeWidth = 4f
                    style = Paint.Style.STROKE
                }
                canvas.drawRect(rect, p)
            }
            "SHAPE_ARROW" -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = baseColor
                    strokeWidth = 5f
                    style = Paint.Style.STROKE
                }
                canvas.drawLine(rect.left, rect.top, rect.right, rect.bottom, p)
            }
            "DRAW", "SIGNATURE" -> {
                val pts = parsePathPoints(ann.pathData)
                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts.first().first * w, pts.first().second * h)
                        for (k in 1 until pts.size) {
                            lineTo(pts[k].first * w, pts[k].second * h)
                        }
                    }
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (ann.type == "SIGNATURE") Color.parseColor("#0F172A") else baseColor
                        strokeWidth = if (ann.type == "SIGNATURE") 4.5f else 5f
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                    canvas.drawPath(path, p)
                }
            }
            "NOTE" -> {
                val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FEF08A") }
                val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#CA8A04")
                    strokeWidth = 2f
                    style = Paint.Style.STROKE
                }
                val noteRect = RectF(rect.left, rect.top, rect.left + w * 0.24f, rect.top + h * 0.08f)
                canvas.drawRoundRect(noteRect, 8f, 8f, bg)
                canvas.drawRoundRect(noteRect, 8f, 8f, border)
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#422006")
                    textSize = (w * 0.018f).coerceIn(12f, 22f)
                }
                canvas.drawText(ann.text.take(36), noteRect.left + 8f, noteRect.top + 26f, tp)
            }
        }
    }

    fun parsePathPoints(pathData: String): List<Pair<Float, Float>> {
        if (pathData.isBlank()) return emptyList()
        return pathData.split(';').mapNotNull { token ->
            val parts = token.split(',')
            if (parts.size == 2) {
                val x = parts[0].toFloatOrNull()
                val y = parts[1].toFloatOrNull()
                if (x != null && y != null) x to y else null
            } else null
        }
    }

    private fun escapeHtml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
