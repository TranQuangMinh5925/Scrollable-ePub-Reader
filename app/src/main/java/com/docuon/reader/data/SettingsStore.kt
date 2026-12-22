package com.docuon.reader.data

import android.content.Context
import com.docuon.reader.epub.ReaderFont
import com.docuon.reader.epub.ReaderStyle
import com.docuon.reader.epub.ReaderTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsStore(ctx: Context) {

    private val prefs = ctx.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _style = MutableStateFlow(read())
    val style: StateFlow<ReaderStyle> = _style.asStateFlow()

    private val _sortOrder = MutableStateFlow(readSortOrder())
    val sortOrder: StateFlow<BookSortOrder> = _sortOrder.asStateFlow()

    fun updateSortOrder(order: BookSortOrder) {
        _sortOrder.value = order
        prefs.edit().putString(KEY_SORT_ORDER, order.name).apply()
    }

    private fun readSortOrder(): BookSortOrder {
        val raw = prefs.getString(KEY_SORT_ORDER, BookSortOrder.RECENT.name)
        return BookSortOrder.entries.firstOrNull { it.name == raw } ?: BookSortOrder.RECENT
    }

    fun update(s: ReaderStyle) {
        val clamped = s.copy(
            fontSizePx = s.fontSizePx.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE),
            lineHeight = s.lineHeight.coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT),
            wordSpacingPx = s.wordSpacingPx.coerceIn(MIN_WORD_SPACING, MAX_WORD_SPACING),
        )
        _style.value = clamped
        prefs.edit()
            .putInt(KEY_FONT_SIZE, clamped.fontSizePx)
            .putFloat(KEY_LINE_HEIGHT, clamped.lineHeight)
            .putFloat(KEY_WORD_SPACING, clamped.wordSpacingPx)
            .putString(KEY_FONT, clamped.font.name)
            .putString(KEY_THEME, clamped.theme.name)
            .putBoolean(KEY_JUSTIFY_TEXT, clamped.justifyText)
            .apply()
    }

    private fun read(): ReaderStyle {
        val size = prefs.getInt(KEY_FONT_SIZE, DEFAULT_FONT_SIZE).coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
        val lh = prefs.getFloat(KEY_LINE_HEIGHT, DEFAULT_LINE_HEIGHT).coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT)
        val ws = prefs.getFloat(KEY_WORD_SPACING, DEFAULT_WORD_SPACING).coerceIn(MIN_WORD_SPACING, MAX_WORD_SPACING)
        val fontName = prefs.getString(KEY_FONT, ReaderFont.TIMES_NEW_ROMAN.name)
        val font = ReaderFont.entries.firstOrNull { it.name == fontName } ?: ReaderFont.TIMES_NEW_ROMAN
        val themeName = prefs.getString(KEY_THEME, ReaderTheme.LIGHT.name)
        val theme = ReaderTheme.entries.firstOrNull { it.name == themeName } ?: ReaderTheme.LIGHT
        val justify = prefs.getBoolean(KEY_JUSTIFY_TEXT, false)
        return ReaderStyle(
            fontSizePx = size,
            lineHeight = lh,
            wordSpacingPx = ws,
            font = font,
            theme = theme,
            justifyText = justify,
        )
    }

    companion object {
        private const val PREFS_NAME = "doc_cuon_settings"
        private const val KEY_FONT_SIZE = "font_size_px"
        private const val KEY_LINE_HEIGHT = "line_height"
        private const val KEY_WORD_SPACING = "word_spacing_px"
        private const val KEY_FONT = "font_family"
        private const val KEY_THEME = "theme"
        private const val KEY_JUSTIFY_TEXT = "justify_text"
        private const val KEY_SORT_ORDER = "book_sort_order"

        const val DEFAULT_FONT_SIZE = 19
        const val MIN_FONT_SIZE = 14
        const val MAX_FONT_SIZE = 30
        const val DEFAULT_LINE_HEIGHT = 1.7f
        const val MIN_LINE_HEIGHT = 1.3f
        const val MAX_LINE_HEIGHT = 2.4f
        const val DEFAULT_WORD_SPACING = 0f
        const val MIN_WORD_SPACING = 0f
        const val MAX_WORD_SPACING = 10f
    }
}
