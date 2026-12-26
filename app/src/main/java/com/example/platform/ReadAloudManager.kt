package com.example.platform

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class ReadAloudState(
    val isReady: Boolean = false,
    val isSpeaking: Boolean = false,
    val speechRate: Float = 1.0f,
    val currentChunkIndex: Int = 0,
    val totalChunks: Int = 0,
    val error: String? = null
)

class ReadAloudManager(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var chunks: List<String> = emptyList()
    private var onFinishedAll: (() -> Unit)? = null

    private val _state = MutableStateFlow(ReadAloudState())
    val state: StateFlow<ReadAloudState> = _state.asStateFlow()

    private fun ensureInitialized(onReady: () -> Unit) {
        if (tts != null && _state.value.isReady) {
            onReady()
            return
        }
        if (tts != null) {
            return
        }
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                tts?.setSpeechRate(_state.value.speechRate)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _state.value = _state.value.copy(isSpeaking = true, error = null)
                    }

                    override fun onDone(utteranceId: String?) {
                        val nextIdx = _state.value.currentChunkIndex + 1
                        if (nextIdx < chunks.size && _state.value.isSpeaking) {
                            speakChunk(nextIdx)
                        } else {
                            _state.value = _state.value.copy(isSpeaking = false, currentChunkIndex = 0)
                            onFinishedAll?.invoke()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _state.value = _state.value.copy(isSpeaking = false, error = "Read aloud interrupted.")
                    }
                })
                _state.value = _state.value.copy(isReady = true, error = null)
                onReady()
            } else {
                _state.value = _state.value.copy(isReady = false, error = "Text-to-Speech unavailable on this device.")
            }
        }
    }

    fun speak(text: String, onComplete: (() -> Unit)? = null) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        onFinishedAll = onComplete
        chunks = splitIntoChunks(clean, maxLen = 1800)
        _state.value = _state.value.copy(currentChunkIndex = 0, totalChunks = chunks.size, error = null)
        ensureInitialized {
            speakChunk(0)
        }
    }

    private fun speakChunk(index: Int) {
        val engine = tts ?: return
        if (index !in chunks.indices) return
        _state.value = _state.value.copy(currentChunkIndex = index, isSpeaking = true)
        val uttId = "folio_${UUID.randomUUID()}"
        engine.speak(chunks[index], TextToSpeech.QUEUE_FLUSH, null, uttId)
    }

    fun setRate(rate: Float) {
        val clamped = rate.coerceIn(0.6f, 2.2f)
        _state.value = _state.value.copy(speechRate = clamped)
        tts?.setSpeechRate(clamped)
    }

    fun stop() {
        tts?.stop()
        _state.value = _state.value.copy(isSpeaking = false, currentChunkIndex = 0)
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        _state.value = ReadAloudState()
    }

    private fun splitIntoChunks(text: String, maxLen: Int): List<String> {
        val out = mutableListOf<String>()
        var idx = 0
        while (idx < text.length) {
            val end = (idx + maxLen).coerceAtMost(text.length)
            var split = end
            if (end < text.length) {
                val period = text.lastIndexOf('.', end)
                val nl = text.lastIndexOf('\n', end)
                val best = maxOf(period, nl)
                if (best > idx + maxLen / 2) split = best + 1
            }
            out.add(text.substring(idx, split).trim())
            idx = split
        }
        return out.filter { it.isNotEmpty() }
    }
}
