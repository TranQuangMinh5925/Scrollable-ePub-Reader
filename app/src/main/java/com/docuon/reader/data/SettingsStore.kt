package com.docuon.reader.data

import android.content.Context
import com.docuon.reader.epub.ReaderStyle
import com.docuon.reader.epub.ReaderTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsStore(ctx: Context) {

    private val prefs = ctx.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _style = MutableStateFlow(read())
    val style: StateFlow<ReaderStyle> = _style.asStateFlow()

    fun update(s: ReaderStyle) {
        val clamped = s.copy(
            fontSizePx = s.fontSizePx.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE),
            lineHeight = s.lineHeight.coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT),
        )
        _style.value = clamped
        prefs.edit()
            .putInt(KEY_FONT_SIZE, clamped.fontSizePx)
            .putFloat(KEY_LINE_HEIGHT, clamped.lineHeight)
            .putString(KEY_THEME, clamped.theme.name)
            .apply()
    }

    private fun read(): ReaderStyle {
        val size = prefs.getInt(KEY_FONT_SIZE, DEFAULT_FONT_SIZE).coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)
        val lh = prefs.getFloat(KEY_LINE_HEIGHT, DEFAULT_LINE_HEIGHT).coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT)
        val themeName = prefs.getString(KEY_THEME, ReaderTheme.LIGHT.name)
        val theme = ReaderTheme.entries.firstOrNull { it.name == themeName } ?: ReaderTheme.LIGHT
        return ReaderStyle(fontSizePx = size, lineHeight = lh, theme = theme)
    }

    companion object {
        private const val PREFS_NAME = "doc_cuon_settings"
        private const val KEY_FONT_SIZE = "font_size_px"
        private const val KEY_LINE_HEIGHT = "line_height"
        private const val KEY_THEME = "theme"

        const val DEFAULT_FONT_SIZE = 19
        const val MIN_FONT_SIZE = 14
        const val MAX_FONT_SIZE = 30
        const val DEFAULT_LINE_HEIGHT = 1.7f
        const val MIN_LINE_HEIGHT = 1.3f
        const val MAX_LINE_HEIGHT = 2.2f
    }
}
