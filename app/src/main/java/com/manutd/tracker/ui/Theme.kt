package com.manutd.tracker.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object UtdColors {
    val Bg = Color(0xFF0E090C)
    val Card = Color(0xFF1A1116)
    val CardElevated = Color(0xFF251820)
    val Border = Color(0x22FFFFFF)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextMuted = Color(0xFF9CA3AF)
    val Blue = Color(0xFFDA291C)        // Primary accent: Man Utd Red
    val BlueBright = Color(0xFFEF4444)  // Bright highlight red
    val Garnet = Color(0xFF8C1616)      // Deep Old Trafford crimson
    val GarnetBright = Color(0xFFF43F5E)
    val Gold = Color(0xFFFBE122)        // Classic United Devil Gold
    val WinGreen = Color(0xFF16A34A)
    val DrawGray = Color(0xFF64748B)
    val DrawAmber = Color(0xFFD97706)
    val LossRed = Color(0xFFDC2626)
    val PitchLight = Color(0xFF1B703D)
    val PitchDark = Color(0xFF166134)

    fun ratingColor(rating: Double?): Color = when {
        rating == null -> Color(0xFF64748B)
        rating >= 9.0 -> Color(0xFF1B8CE8)
        rating >= 8.0 -> Color(0xFF16A34A)
        rating >= 7.0 -> Color(0xFF65A30D)
        rating >= 6.0 -> Color(0xFFD97706)
        else -> Color(0xFFDC2626)
    }

    fun formColor(code: String): Color = when (code.uppercase()) {
        "W" -> WinGreen
        "D" -> DrawGray
        "L" -> LossRed
        else -> Color(0xFF475569)
    }
}

private val DarkPalette = darkColorScheme(
    primary = UtdColors.BlueBright,
    onPrimary = Color.White,
    secondary = UtdColors.CardElevated,
    onSecondary = UtdColors.TextPrimary,
    background = UtdColors.Bg,
    onBackground = UtdColors.TextPrimary,
    surface = UtdColors.Card,
    onSurface = UtdColors.TextPrimary,
    surfaceVariant = UtdColors.CardElevated,
    onSurfaceVariant = UtdColors.TextMuted,
    outline = UtdColors.Border
)

@Composable
fun ManUtdTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content
    )
}
