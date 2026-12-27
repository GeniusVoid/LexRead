package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.data.local.LineNoteEntity
import com.example.data.local.ReaderThemeMode

data class ReaderPalette(
    val background: Color,
    val text: Color,
    val muted: Color,
    val surface: Color,
    val divider: Color,
    val accent: Color,
    val quoteBar: Color,
    val isDark: Boolean,
    val highlightAmber: Color,
    val highlightSky: Color,
    val highlightMint: Color,
    val highlightRose: Color
) {
    fun highlightColorFor(key: String): Color = when (key.uppercase()) {
        LineNoteEntity.COLOR_SKY -> highlightSky
        LineNoteEntity.COLOR_MINT -> highlightMint
        LineNoteEntity.COLOR_ROSE -> highlightRose
        else -> highlightAmber
    }

    fun highlightAccentFor(key: String): Color = highlightSwatchColor(key, isDark)
}

fun highlightSwatchColor(key: String, isDark: Boolean = false): Color = when (key.uppercase()) {
    LineNoteEntity.COLOR_SKY -> if (isDark) Color(0xFF5CA8DC) else Color(0xFF2B7CB3)
    LineNoteEntity.COLOR_MINT -> if (isDark) Color(0xFF5CC48B) else Color(0xFF2E8B57)
    LineNoteEntity.COLOR_ROSE -> if (isDark) Color(0xFFE07A8E) else Color(0xFFC24660)
    else -> if (isDark) Color(0xFFE4B44C) else Color(0xFFC98A12)
}

fun ReaderThemeMode.toPalette(): ReaderPalette = when (this) {
    ReaderThemeMode.LIGHT -> ReaderPalette(
        background = ReaderLightBg,
        text = ReaderLightText,
        muted = ReaderLightMuted,
        surface = ReaderLightSurface,
        divider = Color(0xFFE6E2DA),
        accent = InkTeal,
        quoteBar = BookAmber,
        isDark = false,
        highlightAmber = Color(0x55F7C948),
        highlightSky = Color(0x4759B2F2),
        highlightMint = Color(0x474CC985),
        highlightRose = Color(0x45EE7B93)
    )
    ReaderThemeMode.DARK -> ReaderPalette(
        background = ReaderDarkBg,
        text = ReaderDarkText,
        muted = ReaderDarkMuted,
        surface = ReaderDarkSurface,
        divider = Color(0xFF2C2C2C),
        accent = InkTealNightPrimary,
        quoteBar = BookAmberNight,
        isDark = true,
        highlightAmber = Color(0x47E4B44C),
        highlightSky = Color(0x455CA8DC),
        highlightMint = Color(0x425CC48B),
        highlightRose = Color(0x45E07A8E)
    )
    ReaderThemeMode.SEPIA -> ReaderPalette(
        background = ReaderSepiaBg,
        text = ReaderSepiaText,
        muted = ReaderSepiaMuted,
        surface = ReaderSepiaSurface,
        divider = Color(0xFFD8CCB0),
        accent = Color(0xFF7B4A23),
        quoteBar = Color(0xFFB36D2B),
        isDark = false,
        highlightAmber = Color(0x52E2A93B),
        highlightSky = Color(0x404B96C8),
        highlightMint = Color(0x4044A672),
        highlightRose = Color(0x40CC667B)
    )
    ReaderThemeMode.AMOLED -> ReaderPalette(
        background = ReaderAmoledBg,
        text = ReaderAmoledText,
        muted = ReaderAmoledMuted,
        surface = ReaderAmoledSurface,
        divider = Color(0xFF222222),
        accent = Color(0xFF8ABED6),
        quoteBar = Color(0xFFD99A4E),
        isDark = true,
        highlightAmber = Color(0x4AE4B44C),
        highlightSky = Color(0x475CA8DC),
        highlightMint = Color(0x445CC48B),
        highlightRose = Color(0x47E07A8E)
    )
}
