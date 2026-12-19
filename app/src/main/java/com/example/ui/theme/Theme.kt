package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = InkTeal,
    onPrimary = Color.White,
    primaryContainer = InkTealContainer,
    onPrimaryContainer = OnInkTealContainer,
    secondary = BookAmber,
    onSecondary = Color.White,
    secondaryContainer = BookAmberContainer,
    onSecondaryContainer = OnBookAmberContainer,
    tertiary = SageSaved,
    onTertiary = Color.White,
    tertiaryContainer = SageSavedContainer,
    background = ParchmentBg,
    onBackground = CharcoalInk,
    surface = CardWhite,
    onSurface = CharcoalInk,
    surfaceVariant = SoftStone,
    onSurfaceVariant = MutedSlate,
    outline = HairlineWarm,
    outlineVariant = HairlineWarm
)

private val DarkColors = darkColorScheme(
    primary = InkTealNightPrimary,
    onPrimary = Color(0xFF072330),
    primaryContainer = InkTealNightContainer,
    onPrimaryContainer = Color(0xFFCDE5F0),
    secondary = BookAmberNight,
    onSecondary = Color(0xFF3E2004),
    secondaryContainer = Color(0xFF4F3112),
    onSecondaryContainer = Color(0xFFFADBB8),
    tertiary = Color(0xFF7EC5B1),
    background = NightBg,
    onBackground = NightInk,
    surface = NightCard,
    onSurface = NightInk,
    surfaceVariant = NightSurfaceHigh,
    onSurfaceVariant = NightMuted,
    outline = NightOutline,
    outlineVariant = NightOutline
)

val LexReadShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LexReadTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = LexReadTypography,
        shapes = LexReadShapes,
        content = content
    )
}
