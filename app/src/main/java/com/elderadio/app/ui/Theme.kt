package com.elderadio.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object EldeColors {
    val Background = Color(0xFFFAF6F0)       // Warm cream
    val Surface = Color(0xFFFFFFFF)          // Crisp white cards
    val CardBorder = Color(0xFFD6CEC2)       // Soft warm divider
    val Navy = Color(0xFF1B3A4B)             // High-contrast deep navy
    val NavyLight = Color(0xFFE7EFF3)        // Soft navy tint for highlights
    val PlayGreen = Color(0xFF1B6B46)        // Unmistakable Play green
    val PauseAmber = Color(0xFFB85414)       // Unmistakable Pause warm amber
    val TextPrimary = Color(0xFF141A1F)      // Near-black legible ink
    val TextSecondary = Color(0xFF47535E)    // High-contrast slate
    val SleepBg = Color(0xFF233259)          // Calm midnight indigo
    val SleepGold = Color(0xFFF6CE66)        // Warm moon gold
    val UpdateBg = Color(0xFFFFF3CD)         // Calm warm update banner
    val UpdateText = Color(0xFF5C4300)
    val UpdateButton = Color(0xFF8C5E00)
    val ErrorBg = Color(0xFFFDE8E8)
    val ErrorText = Color(0xFF8B1E1E)
    val DoneGreen = Color(0xFF1E7B4E)
}

private val EldeColorScheme = lightColorScheme(
    primary = EldeColors.Navy,
    onPrimary = Color.White,
    secondary = EldeColors.PlayGreen,
    onSecondary = Color.White,
    background = EldeColors.Background,
    onBackground = EldeColors.TextPrimary,
    surface = EldeColors.Surface,
    onSurface = EldeColors.TextPrimary,
    surfaceVariant = EldeColors.NavyLight,
    onSurfaceVariant = EldeColors.TextSecondary,
    outline = EldeColors.CardBorder
)

private val EldeTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        color = EldeColors.TextPrimary
    ),
    headlineMedium = TextStyle(
        fontSize = 25.sp,
        lineHeight = 31.sp,
        fontWeight = FontWeight.Bold,
        color = EldeColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        color = EldeColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold,
        color = EldeColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
        color = EldeColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
        color = EldeColors.TextSecondary
    ),
    labelLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold
    )
)

@Composable
fun EldeRadioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = EldeColorScheme,
        typography = EldeTypography,
        content = content
    )
}
