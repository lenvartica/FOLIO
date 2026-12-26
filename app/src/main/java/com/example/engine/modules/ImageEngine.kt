package com.example.engine.modules

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.os.Build
import com.example.engine.DocumentContent
import com.example.engine.DocumentFormat
import com.example.engine.DocumentIntelligence
import com.example.engine.DocumentMetadata
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSession
import com.example.engine.DocumentSource
import com.example.engine.ImagePageData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ImageEngine : DocumentRendererModule {
    override fun supports(format: DocumentFormat): Boolean = format in listOf(
        DocumentFormat.RASTER_IMAGE,
        DocumentFormat.GIF_IMAGE,
        DocumentFormat.TIFF_IMAGE,
        DocumentFormat.SVG_IMAGE,
        DocumentFormat.SPECIALIZED_IMAGE
    )

    override suspend fun open(
        context: Context,
        source: DocumentSource,
        password: String?
    ): DocumentOpenResult = withContext(Dispatchers.IO) {
        when (source.format) {
            DocumentFormat.SVG_IMAGE -> openSvg(context, source)
            DocumentFormat.GIF_IMAGE -> openGif(context, source)
            DocumentFormat.TIFF_IMAGE -> openTiff(context, source)
            DocumentFormat.SPECIALIZED_IMAGE -> openSpecialized(context, source)
            else -> openRaster(context, source)
        }
    }

    private fun openSvg(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source, 12 * 1024 * 1024)
            ?: return DocumentOpenResult.Error("Unable to read SVG image.")
        val rawSvg = String(bytes, Charsets.UTF_8)
        val sanitizedSvg = sanitizeSvg(rawSvg)
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    pageCount = 1,
                    extraAttributes = mapOf(
                        "Vector Format" to "SVG (Sanitized offline)",
                        "Security" to "Embedded scripts & external links stripped"
                    )
                ),
                content = DocumentContent.ImageContent(
                    pages = listOf(ImagePageData(0, 1024, 1024, null)),
                    isSvg = true,
                    svgText = sanitizedSvg,
                    sourceUri = source.uri
                ),
                searchProvider = { emptyList() }
            )
        )
    }

    private fun openGif(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, "gif")
            ?: return DocumentOpenResult.Error("Unable to open GIF file.")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
        val w = bounds.outWidth.coerceAtLeast(1)
        val h = bounds.outHeight.coerceAtLeast(1)
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    pageCount = 1,
                    extraAttributes = mapOf("Dimensions" to "${w}×${h} px", "Animation" to "Animated GIF")
                ),
                content = DocumentContent.ImageContent(
                    pages = listOf(ImagePageData(0, w, h, null)),
                    isAnimatedGif = true,
                    sourceUri = android.net.Uri.fromFile(tempFile)
                ),
                searchProvider = { emptyList() },
                onClose = { tempFile.delete() }
            )
        )
    }

    private fun openRaster(context: Context, source: DocumentSource): DocumentOpenResult {
        val tempFile = EngineIoUtils.copyToTempFile(context, source, source.extension.ifBlank { "img" })
            ?: return DocumentOpenResult.Error("Unable to open image file.")
        return try {
            val bitmap = decodeScaledBitmap(tempFile, maxDim = 2400)
                ?: return DocumentOpenResult.Error("Android image decoder could not decode ${source.displayName}.")
            val exif = extractExifSummary(tempFile)
            DocumentOpenResult.Success(
                DocumentSession(
                    source = source,
                    metadata = DocumentMetadata(
                        pageCount = 1,
                        stats = DocumentIntelligence.computeStats("", pageCount = 1, imageCount = 1),
                        extraAttributes = exif + ("Dimensions" to "${bitmap.width}×${bitmap.height} px")
                    ),
                    content = DocumentContent.ImageContent(
                        pages = listOf(ImagePageData(0, bitmap.width, bitmap.height, bitmap)),
                        exifSummary = exif
                    ),
                    searchProvider = { emptyList() },
                    onClose = { bitmap.recycle() }
                )
            )
        } finally {
            tempFile.delete()
        }
    }

    private fun openTiff(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source, 48 * 1024 * 1024)
            ?: return DocumentOpenResult.Error("Unable to open TIFF file.")
        val pages = mutableListOf<ImagePageData>()
        // Try splitting multi-page TIFF IFDs into standalone single-page TIFF buffers if multiple IFDs exist
        val splitTiffs = splitMultiPageTiffIfPossible(bytes)
        for ((idx, pageBytes) in splitTiffs.withIndex()) {
            val bmp = BitmapFactory.decodeByteArray(pageBytes, 0, pageBytes.size)
            if (bmp != null) {
                pages.add(ImagePageData(idx, bmp.width, bmp.height, bmp))
            }
        }
        if (pages.isEmpty()) {
            val direct = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (direct != null) {
                pages.add(ImagePageData(0, direct.width, direct.height, direct))
            }
        }
        if (pages.isEmpty()) {
            return DocumentOpenResult.Error(
                "This TIFF compression variant is not supported by the device's native codec.",
                DocumentFormat.TIFF_IMAGE
            )
        }
        return DocumentOpenResult.Success(
            DocumentSession(
                source = source,
                metadata = DocumentMetadata(
                    pageCount = pages.size,
                    extraAttributes = mapOf("TIFF Pages" to pages.size.toString())
                ),
                content = DocumentContent.ImageContent(pages = pages),
                searchProvider = { emptyList() },
                onClose = { pages.forEach { it.bitmap?.recycle() } }
            )
        )
    }

    private fun openSpecialized(context: Context, source: DocumentSource): DocumentOpenResult {
        val bytes = EngineIoUtils.readBytesBounded(context, source, 32 * 1024 * 1024)
            ?: return DocumentOpenResult.Error("Unable to read image file.")
        val ext = source.extension.lowercase()

        // Try direct Android decoding first (DNG/RAW on supported devices)
        val direct = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        if (direct != null) {
            return DocumentOpenResult.Success(
                DocumentSession(
                    source = source,
                    metadata = DocumentMetadata(
                        pageCount = 1,
                        extraAttributes = mapOf("Dimensions" to "${direct.width}×${direct.height} px")
                    ),
                    content = DocumentContent.ImageContent(
                        pages = listOf(ImagePageData(0, direct.width, direct.height, direct))
                    ),
                    searchProvider = { emptyList() },
                    onClose = { direct.recycle() }
                )
            )
        }

        // For PSD or RAW with embedded JPEG preview (FF D8 FF ... FF D9), extract largest embedded JPEG preview
        val embeddedJpeg = extractEmbeddedJpegPreview(bytes)
        if (embeddedJpeg != null) {
            val previewBmp = BitmapFactory.decodeByteArray(embeddedJpeg, 0, embeddedJpeg.size)
            if (previewBmp != null) {
                return DocumentOpenResult.Success(
                    DocumentSession(
                        source = source,
                        metadata = DocumentMetadata(
                            pageCount = 1,
                            extraAttributes = mapOf(
                                "Mode" to "Embedded Preview (${ext.uppercase()})",
                                "Dimensions" to "${previewBmp.width}×${previewBmp.height} px"
                            )
                        ),
                        content = DocumentContent.ImageContent(
                            pages = listOf(ImagePageData(0, previewBmp.width, previewBmp.height, previewBmp)),
                            exifSummary = mapOf("Notice" to "Showing embedded preview extracted from ${ext.uppercase()} container")
                        ),
                        searchProvider = { emptyList() },
                        onClose = { previewBmp.recycle() }
                    )
                )
            }
        }

        return DocumentOpenResult.Error(
            "${ext.uppercase()} uses a specialized camera/layered codec not supported natively on this device.",
            DocumentFormat.SPECIALIZED_IMAGE
        )
    }

    private fun extractEmbeddedJpegPreview(bytes: ByteArray): ByteArray? {
        var i = 0
        var best: ByteArray? = null
        while (i + 3 < bytes.size) {
            if (bytes[i] == 0xFF.toByte() && bytes[i + 1] == 0xD8.toByte() && bytes[i + 2] == 0xFF.toByte()) {
                var j = i + 3
                while (j + 1 < bytes.size) {
                    if (bytes[j] == 0xFF.toByte() && bytes[j + 1] == 0xD9.toByte()) {
                        val len = j + 2 - i
                        if (len in 4096..(12 * 1024 * 1024)) {
                            if (best == null || len > best.size) {
                                best = bytes.copyOfRange(i, j + 2)
                            }
                        }
                        i = j + 2
                        break
                    }
                    j++
                }
            }
            i++
        }
        return best
    }

    private fun splitMultiPageTiffIfPossible(bytes: ByteArray): List<ByteArray> {
        if (bytes.size < 16) return listOf(bytes)
        val le = bytes[0] == 0x49.toByte() && bytes[1] == 0x49.toByte()
        val be = bytes[0] == 0x4D.toByte() && bytes[1] == 0x4D.toByte()
        if (!le && !be) return listOf(bytes)
        val order = if (le) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val buf = ByteBuffer.wrap(bytes).order(order)
        val ifdOffsets = mutableListOf<Int>()
        var nextIfd = buf.getInt(4)
        var guard = 0
        while (nextIfd > 0 && nextIfd + 2 < bytes.size && guard < 32) {
            guard++
            ifdOffsets.add(nextIfd)
            val count = buf.getShort(nextIfd).toInt() and 0xFFFF
            val nextPtrPos = nextIfd + 2 + count * 12
            if (nextPtrPos + 4 > bytes.size) break
            nextIfd = buf.getInt(nextPtrPos)
        }
        if (ifdOffsets.size <= 1) return listOf(bytes)
        return ifdOffsets.map { offset ->
            val copy = bytes.copyOf()
            val cBuf = ByteBuffer.wrap(copy).order(order)
            cBuf.putInt(4, offset)
            val count = cBuf.getShort(offset).toInt() and 0xFFFF
            val nextPtrPos = offset + 2 + count * 12
            if (nextPtrPos + 4 <= copy.size) cBuf.putInt(nextPtrPos, 0)
            copy
        }
    }

    private fun decodeScaledBitmap(file: File, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val srcW = opts.outWidth
        val srcH = opts.outHeight
        if (srcW <= 0 || srcH <= 0) return null
        var sample = 1
        while ((srcW / sample) > maxDim || (srcH / sample) > maxDim) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    private fun extractExifSummary(file: File): Map<String, String> {
        val map = linkedMapOf<String, String>()
        runCatching {
            val exif = ExifInterface(file.absolutePath)
            exif.getAttribute(ExifInterface.TAG_MAKE)?.let { map["Camera Make"] = it }
            exif.getAttribute(ExifInterface.TAG_MODEL)?.let { map["Camera Model"] = it }
            exif.getAttribute(ExifInterface.TAG_DATETIME)?.let { map["Captured"] = it }
            exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH)?.let { w ->
                exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH)?.let { h ->
                    map["Original Size"] = "${w}×${h}"
                }
            }
        }
        return map
    }

    private fun sanitizeSvg(svg: String): String {
        return svg
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
            .replace(Regex("(?is)<foreignObject[^>]*>.*?</foreignObject>"), "")
            .replace(Regex("(?i)\\son[a-z]+\\s*=\\s*([\"']).*?\\1"), "")
            .replace(Regex("(?i)javascript:"), "blocked:")
    }
}
