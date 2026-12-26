package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.folioDataStore: DataStore<Preferences> by preferencesDataStore(name = "folio_settings")

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class EpubReaderTheme(val label: String) {
    LIGHT("Paper White"),
    SEPIA("Warm Sepia"),
    DARK("Graphite Dark")
}

enum class PdfPageTheme(val label: String) {
    WHITE("Paper White"),
    SEPIA("Warm Sepia"),
    DARK("Inverted Dark"),
    HIGH_CONTRAST("High Contrast")
}

enum class PdfViewMode(val label: String) {
    CONTINUOUS("Continuous"),
    SINGLE("Single Page"),
    SPREAD("Two-Page Spread"),
    BOOK("Book Mode")
}

enum class LibrarySortOption(val label: String) {
    RECENT("Recently Opened"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    DATE_DESC("Newest Added"),
    SIZE_DESC("Largest First")
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultZoom: Float = 1.0f,
    val continuousScroll: Boolean = true,
    val lineWrapText: Boolean = true,
    val showLineNumbers: Boolean = true,
    val epubFontSizeSp: Float = 17f,
    val epubLineHeightMultiplier: Float = 1.55f,
    val epubReaderTheme: EpubReaderTheme = EpubReaderTheme.LIGHT,
    val epubPagedMode: Boolean = false,
    val highContrastMode: Boolean = false,
    val dyslexiaFont: Boolean = false,
    val readerMarginDp: Float = 18f,
    val uiScale: Float = 1.0f,
    val pdfPageTheme: PdfPageTheme = PdfPageTheme.WHITE,
    val pdfViewMode: PdfViewMode = PdfViewMode.CONTINUOUS,
    val autoScrollEnabled: Boolean = false,
    val autoScrollSpeed: Float = 1.0f,
    val autoLockEnabled: Boolean = false,
    val sessionLockPin: String = ""
)

class FolioPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_ZOOM = floatPreferencesKey("default_zoom")
        val CONTINUOUS_SCROLL = booleanPreferencesKey("continuous_scroll")
        val LINE_WRAP_TEXT = booleanPreferencesKey("line_wrap_text")
        val SHOW_LINE_NUMBERS = booleanPreferencesKey("show_line_numbers")
        val EPUB_FONT_SIZE = floatPreferencesKey("epub_font_size")
        val EPUB_LINE_HEIGHT = floatPreferencesKey("epub_line_height")
        val EPUB_READER_THEME = stringPreferencesKey("epub_reader_theme")
        val EPUB_PAGED_MODE = booleanPreferencesKey("epub_paged_mode")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast_mode")
        val DYSLEXIA_FONT = booleanPreferencesKey("dyslexia_font")
        val READER_MARGIN_DP = floatPreferencesKey("reader_margin_dp")
        val UI_SCALE = floatPreferencesKey("ui_scale")
        val PDF_PAGE_THEME = stringPreferencesKey("pdf_page_theme")
        val PDF_VIEW_MODE = stringPreferencesKey("pdf_view_mode")
        val AUTO_SCROLL_ENABLED = booleanPreferencesKey("auto_scroll_enabled")
        val AUTO_SCROLL_SPEED = floatPreferencesKey("auto_scroll_speed")
        val AUTO_LOCK_ENABLED = booleanPreferencesKey("auto_lock_enabled")
        val SESSION_LOCK_PIN = stringPreferencesKey("session_lock_pin")
    }

    val settings: Flow<UserSettings> = context.folioDataStore.data.map { prefs ->
        UserSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            defaultZoom = (prefs[Keys.DEFAULT_ZOOM] ?: 1.0f).coerceIn(0.5f, 3.0f),
            continuousScroll = prefs[Keys.CONTINUOUS_SCROLL] ?: true,
            lineWrapText = prefs[Keys.LINE_WRAP_TEXT] ?: true,
            showLineNumbers = prefs[Keys.SHOW_LINE_NUMBERS] ?: true,
            epubFontSizeSp = (prefs[Keys.EPUB_FONT_SIZE] ?: 17f).coerceIn(12f, 28f),
            epubLineHeightMultiplier = (prefs[Keys.EPUB_LINE_HEIGHT] ?: 1.55f).coerceIn(1.2f, 2.2f),
            epubReaderTheme = prefs[Keys.EPUB_READER_THEME]?.let { runCatching { EpubReaderTheme.valueOf(it) }.getOrNull() } ?: EpubReaderTheme.LIGHT,
            epubPagedMode = prefs[Keys.EPUB_PAGED_MODE] ?: false,
            highContrastMode = prefs[Keys.HIGH_CONTRAST] ?: false,
            dyslexiaFont = prefs[Keys.DYSLEXIA_FONT] ?: false,
            readerMarginDp = (prefs[Keys.READER_MARGIN_DP] ?: 18f).coerceIn(8f, 44f),
            uiScale = (prefs[Keys.UI_SCALE] ?: 1.0f).coerceIn(0.85f, 1.35f),
            pdfPageTheme = prefs[Keys.PDF_PAGE_THEME]?.let { runCatching { PdfPageTheme.valueOf(it) }.getOrNull() } ?: PdfPageTheme.WHITE,
            pdfViewMode = prefs[Keys.PDF_VIEW_MODE]?.let { runCatching { PdfViewMode.valueOf(it) }.getOrNull() } ?: PdfViewMode.CONTINUOUS,
            autoScrollEnabled = prefs[Keys.AUTO_SCROLL_ENABLED] ?: false,
            autoScrollSpeed = (prefs[Keys.AUTO_SCROLL_SPEED] ?: 1.0f).coerceIn(0.5f, 3.0f),
            autoLockEnabled = prefs[Keys.AUTO_LOCK_ENABLED] ?: false,
            sessionLockPin = prefs[Keys.SESSION_LOCK_PIN].orEmpty()
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.folioDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultZoom(zoom: Float) {
        context.folioDataStore.edit { it[Keys.DEFAULT_ZOOM] = zoom.coerceIn(0.5f, 3.0f) }
    }

    suspend fun setContinuousScroll(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.CONTINUOUS_SCROLL] = enabled }
    }

    suspend fun setLineWrapText(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.LINE_WRAP_TEXT] = enabled }
    }

    suspend fun setShowLineNumbers(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.SHOW_LINE_NUMBERS] = enabled }
    }

    suspend fun setEpubFontSizeSp(size: Float) {
        context.folioDataStore.edit { it[Keys.EPUB_FONT_SIZE] = size.coerceIn(12f, 28f) }
    }

    suspend fun setEpubLineHeightMultiplier(multiplier: Float) {
        context.folioDataStore.edit { it[Keys.EPUB_LINE_HEIGHT] = multiplier.coerceIn(1.2f, 2.2f) }
    }

    suspend fun setEpubReaderTheme(theme: EpubReaderTheme) {
        context.folioDataStore.edit { it[Keys.EPUB_READER_THEME] = theme.name }
    }

    suspend fun setEpubPagedMode(paged: Boolean) {
        context.folioDataStore.edit { it[Keys.EPUB_PAGED_MODE] = paged }
    }

    suspend fun setHighContrastMode(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.HIGH_CONTRAST] = enabled }
    }

    suspend fun setDyslexiaFont(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.DYSLEXIA_FONT] = enabled }
    }

    suspend fun setReaderMarginDp(marginDp: Float) {
        context.folioDataStore.edit { it[Keys.READER_MARGIN_DP] = marginDp.coerceIn(8f, 44f) }
    }

    suspend fun setUiScale(scale: Float) {
        context.folioDataStore.edit { it[Keys.UI_SCALE] = scale.coerceIn(0.85f, 1.35f) }
    }

    suspend fun setPdfPageTheme(theme: PdfPageTheme) {
        context.folioDataStore.edit { it[Keys.PDF_PAGE_THEME] = theme.name }
    }

    suspend fun setPdfViewMode(mode: PdfViewMode) {
        context.folioDataStore.edit { it[Keys.PDF_VIEW_MODE] = mode.name }
    }

    suspend fun setAutoScrollEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.AUTO_SCROLL_ENABLED] = enabled }
    }

    suspend fun setAutoScrollSpeed(speed: Float) {
        context.folioDataStore.edit { it[Keys.AUTO_SCROLL_SPEED] = speed.coerceIn(0.5f, 3.0f) }
    }

    suspend fun setAutoLockEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.AUTO_LOCK_ENABLED] = enabled }
    }

    suspend fun setSessionLockPin(pin: String) {
        context.folioDataStore.edit { it[Keys.SESSION_LOCK_PIN] = pin }
    }

    suspend fun resetDefaults() {
        context.folioDataStore.edit { it.clear() }
    }
}
