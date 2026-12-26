package com.example.engine.modules

import android.content.Context
import com.example.engine.DocumentFormat
import com.example.engine.DocumentOpenResult
import com.example.engine.DocumentSource
import java.io.File
import java.io.InputStream
import java.util.UUID

interface DocumentRendererModule {
    fun supports(format: DocumentFormat): Boolean
    suspend fun open(
        context: Context,
        source: DocumentSource,
        password: String? = null
    ): DocumentOpenResult
}

object EngineIoUtils {
    private const val MAX_SINGLE_READ_BYTES = 128L * 1024 * 1024 // 128 MB guard

    fun copyToTempFile(context: Context, source: DocumentSource, extHint: String = source.extension): File? {
        val tempDir = File(context.cacheDir, "folio_tmp").apply { mkdirs() }
        val safeExt = extHint.filter { it.isLetterOrDigit() }.ifBlank { "bin" }
        val outFile = File(tempDir, "doc_${UUID.randomUUID()}.$safeExt")
        return runCatching {
            openSourceStream(context, source)?.use { input ->
                outFile.outputStream().use { output ->
                    val buffer = ByteArray(16384)
                    var total = 0L
                    var read = input.read(buffer)
                    while (read != -1) {
                        total += read
                        if (total > MAX_SINGLE_READ_BYTES) {
                            throw IllegalStateException("File exceeds 128 MB memory-safe streaming limit.")
                        }
                        output.write(buffer, 0, read)
                        read = input.read(buffer)
                    }
                }
            } ?: return null
            outFile
        }.getOrElse {
            outFile.delete()
            null
        }
    }

    fun openSourceStream(context: Context, source: DocumentSource): InputStream? {
        return runCatching {
            if (source.isSampleAsset && !source.sampleAssetName.isNullOrBlank()) {
                val sampleFile = File(File(context.filesDir, "samples"), source.sampleAssetName)
                if (sampleFile.exists()) {
                    sampleFile.inputStream()
                } else {
                    context.assets.open("samples/${source.sampleAssetName}")
                }
            } else {
                context.contentResolver.openInputStream(source.uri)
            }
        }.getOrNull()
    }

    fun readBytesBounded(context: Context, source: DocumentSource, maxBytes: Int = 32 * 1024 * 1024): ByteArray? {
        return runCatching {
            openSourceStream(context, source)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16384)
                var total = 0
                var n = input.read(buf)
                while (n != -1) {
                    total += n
                    if (total > maxBytes) break
                    out.write(buf, 0, n)
                    n = input.read(buf)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }
}
