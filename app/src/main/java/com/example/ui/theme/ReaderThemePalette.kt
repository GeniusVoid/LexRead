package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.data.local.ReaderThemeMode

data class ReaderPalette(
    val background: Color,
    val text: Color,
    val muted: Color,
    val surface: Color,
    val divider: Color,
    val accent: Color,
    val quoteBar: Color,
    val isDark: Boolean
)

fun ReaderThemeMode.toPalette(): ReaderPalette = when (this) {
    ReaderThemeMode.LIGHT -> ReaderPalette(
        background = ReaderLightBg,
        text = ReaderLightText,
        muted = ReaderLightMuted,
        surface = ReaderLightSurface,
        divider = Color(0xFFE6E2DA),
        accent = InkTeal,
        quoteBar = BookAmber,
        isDark = false
    )
    ReaderThemeMode.DARK -> ReaderPalette(
        background = ReaderDarkBg,
        text = ReaderDarkText,
        muted = ReaderDarkMuted,
        surface = ReaderDarkSurface,
        divider = Color(0xFF2C2C2C),
        accent = InkTealNightPrimary,
        quoteBar = BookAmberNight,
        isDark = true
    )
    ReaderThemeMode.SEPIA -> ReaderPalette(
        background = ReaderSepiaBg,
        text = ReaderSepiaText,
        muted = ReaderSepiaMuted,
        surface = ReaderSepiaSurface,
        divider = Color(0xFFD8CCB0),
        accent = Color(0xFF7B4A23),
        quoteBar = Color(0xFFB36D2B),
        isDark = false
    )
    ReaderThemeMode.AMOLED -> ReaderPalette(
        background = ReaderAmoledBg,
        text = ReaderAmoledText,
        muted = ReaderAmoledMuted,
        surface = ReaderAmoledSurface,
        divider = Color(0xFF222222),
        accent = Color(0xFF8ABED6),
        quoteBar = Color(0xFFD99A4E),
        isDark = true
    )
}
