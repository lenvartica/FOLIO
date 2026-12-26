package com.example.ai

import android.graphics.Bitmap
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class StudyFlashcard(
    val question: String,
    val answer: String
)

@Serializable
data class StudyFlashcardDeck(
    val cards: List<StudyFlashcard> = emptyList()
)

enum class AiDocumentAction(val label: String, val shortDesc: String) {
    SUMMARIZE("Summarize", "Clear concise summary"),
    EXECUTIVE_SUMMARY("Executive Summary", "Leadership brief"),
    KEY_POINTS("Key Points", "Bulleted highlights"),
    ACTION_ITEMS("Action Items", "Tasks & next steps"),
    EXPLAIN_SIMPLY("Explain Simply", "Plain-language breakdown"),
    TERMINOLOGY("Key Terms", "Glossary & definitions"),
    GRAMMAR_CHECK("Grammar Check", "Clarity & tone review"),
    REWRITE("Rewrite", "Polish for readability"),
    TRANSLATE("Translate", "Choose target language"),
    STUDY_NOTES("Study Notes", "Structured revision notes"),
    REVISION_QUESTIONS("Quiz Questions", "Practice questions & answers"),
    FLASHCARDS("Flashcards", "Interactive flip deck")
}

data class AiChatMessage(
    val isUser: Boolean,
    val text: String,
    val isError: Boolean = false
)

class FolioAiService {
    companion object {
        private const val PRIMARY_MODEL = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
    }

    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val flashcardSchema = Schema.obj(
        mapOf(
            "cards" to Schema.array(
                Schema.obj(
                    mapOf(
                        "question" to Schema.string("Concise study question from the document"),
                        "answer" to Schema.string("Clear, accurate answer grounded in the document")
                    )
                ),
                description = "List of 6 to 10 flashcards derived strictly from the document"
            )
        )
    )

    private val flashcardModelPrimary: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = flashcardSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val flashcardModelFallback: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = flashcardSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    fun streamAction(
        action: AiDocumentAction,
        documentTitle: String,
        documentText: String,
        targetLanguage: String = "Swahili"
    ): Flow<String> {
        val safeText = documentText.take(22_000)
        val prompt = when (action) {
            AiDocumentAction.SUMMARIZE ->
                "Provide a concise, well-structured summary of the document \"$documentTitle\". Ground every point in the text below.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.EXECUTIVE_SUMMARY ->
                "Write an executive summary of \"$documentTitle\" with sections: Overview, Key Findings, Risks/Considerations, and Recommended Next Steps.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.KEY_POINTS ->
                "Extract the 7–12 most important key points from \"$documentTitle\" as clear bullet points.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.ACTION_ITEMS ->
                "Extract concrete action items, deadlines, owners (if stated), and decisions required from \"$documentTitle\".\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.EXPLAIN_SIMPLY ->
                "Explain the content of \"$documentTitle\" in simple, everyday language so a beginner can understand it easily.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.TERMINOLOGY ->
                "List the specialized terms, acronyms, or key concepts appearing in \"$documentTitle\" with clear definitions grounded in the context.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.GRAMMAR_CHECK ->
                "Review an excerpt of \"$documentTitle\" for grammar, spelling, clarity, and phrasing improvements. List specific issues and suggested corrections.\n\nDOCUMENT:\n${safeText.take(8000)}"
            AiDocumentAction.REWRITE ->
                "Rewrite the main content of \"$documentTitle\" in polished, crisp, professional prose while preserving all factual details.\n\nDOCUMENT:\n${safeText.take(8000)}"
            AiDocumentAction.TRANSLATE ->
                "Translate the following content from \"$documentTitle\" accurately into $targetLanguage. Preserve headings and formatting.\n\nDOCUMENT:\n${safeText.take(10000)}"
            AiDocumentAction.STUDY_NOTES ->
                "Create organized study notes from \"$documentTitle\" with headings, bullet summaries, definitions, and memory tips.\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.REVISION_QUESTIONS ->
                "Generate 8 insightful revision questions with brief model answers based strictly on \"$documentTitle\".\n\nDOCUMENT:\n$safeText"
            AiDocumentAction.FLASHCARDS ->
                "Generate flashcards for \"$documentTitle\".\n\nDOCUMENT:\n$safeText"
        }
        return streamPrompt(prompt)
    }

    fun streamDocumentChat(
        documentTitle: String,
        documentText: String,
        history: List<AiChatMessage>,
        question: String
    ): Flow<String> {
        val contextExcerpt = documentText.take(20_000)
        val historyBlock = history.filter { !it.isError }.takeLast(8).joinToString("\n") {
            val role = if (it.isUser) "User" else "Assistant"
            "$role: ${it.text.take(800)}"
        }
        val prompt = buildString {
            appendLine("You are reading the document titled \"$documentTitle\".")
            appendLine("Answer the user's question accurately and concisely using the document content below.")
            appendLine("If the document does not contain the answer, say so clearly.")
            appendLine()
            appendLine("DOCUMENT CONTENT:")
            appendLine(contextExcerpt)
            if (historyBlock.isNotBlank()) {
                appendLine()
                appendLine("RECENT CONVERSATION:")
                appendLine(historyBlock)
            }
            appendLine()
            appendLine("USER QUESTION: $question")
        }
        return streamPrompt(prompt)
    }

    fun streamCompareDocuments(
        titleA: String,
        textA: String,
        titleB: String,
        textB: String
    ): Flow<String> {
        val prompt = """
            Compare these two documents side by side.
            Provide sections:
            1. Overview of Differences
            2. Key Similarities
            3. Notable Additions / Omissions
            4. Summary Verdict

            DOCUMENT A ("$titleA"):
            ${textA.take(10_000)}

            DOCUMENT B ("$titleB"):
            ${textB.take(10_000)}
        """.trimIndent()
        return streamPrompt(prompt)
    }

    fun streamOcrBitmap(bitmap: Bitmap, label: String): Flow<String> = flow {
        val promptContent = content {
            image(bitmap)
            text(
                "Perform accurate OCR on this image from \"$label\". " +
                    "Transcribe all visible text faithfully, preserving paragraphs, headings, lists, and table rows."
            )
        }
        var emittedAny = false
        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                primaryModel.generateContentStream(promptContent).collect { chunk ->
                    val t = chunk.text
                    if (!t.isNullOrEmpty()) {
                        emittedAny = true
                        emit(t)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (!emittedAny && isTransientAiFailure(t)) {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    fallbackModel.generateContentStream(promptContent).collect { chunk ->
                        chunk.text?.takeIf { it.isNotEmpty() }?.let { emit(it) }
                    }
                }
            } else {
                throw t
            }
        }
    }

    suspend fun generateFlashcards(documentTitle: String, documentText: String): List<StudyFlashcard> {
        val prompt = "Create 6 to 8 concise study flashcards (question & answer) based strictly on \"$documentTitle\".\n\nDOCUMENT:\n${documentText.take(18_000)}"
        val raw = try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                flashcardModelPrimary.generateContent(prompt).text.orEmpty()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (isTransientAiFailure(t)) {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    flashcardModelFallback.generateContent(prompt).text.orEmpty()
                }
            } else {
                throw t
            }
        }
        val deck = jsonParser.decodeFromString(StudyFlashcardDeck.serializer(), raw.trim())
        return deck.cards
    }

    private fun streamPrompt(prompt: String): Flow<String> = flow {
        var emittedAny = false
        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                primaryModel.generateContentStream(prompt).collect { chunk ->
                    val t = chunk.text
                    if (!t.isNullOrEmpty()) {
                        emittedAny = true
                        emit(t)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            if (!emittedAny && isTransientAiFailure(t)) {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    fallbackModel.generateContentStream(prompt).collect { chunk ->
                        chunk.text?.takeIf { it.isNotEmpty() }?.let { emit(it) }
                    }
                }
            } else {
                throw t
            }
        }
    }

    private fun isTransientAiFailure(t: Throwable): Boolean {
        if (t is TimeoutCancellationException || t is RequestTimeoutException || t is QuotaExceededException) {
            return true
        }
        if (t is ServerException) {
            val msg = t.message.orEmpty()
            return msg.contains("429") || msg.contains("503") || msg.contains("504") ||
                msg.contains("UNAVAILABLE", ignoreCase = true) ||
                msg.contains("overloaded", ignoreCase = true)
        }
        return false
    }

    fun readableError(t: Throwable): String {
        val msg = t.message.orEmpty()
        return when {
            msg.contains("403") || msg.contains("App Check", ignoreCase = true) ->
                "AI access verification failed. Please ensure the app is online and properly configured."
            t is QuotaExceededException || msg.contains("429") ->
                "AI quota temporarily reached. Please wait a moment and try again."
            t is TimeoutCancellationException || t is RequestTimeoutException ->
                "The AI request timed out. Check your connection and try again."
            msg.contains("Unable to resolve host", ignoreCase = true) || msg.contains("network", ignoreCase = true) ->
                "No internet connection. AI features require network access while local reading remains offline."
            else -> msg.ifBlank { "Unable to complete AI request. Please try again." }
        }
    }
}
