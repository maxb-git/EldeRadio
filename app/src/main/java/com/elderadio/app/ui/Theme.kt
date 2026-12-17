package com.elderadio.app.ui

import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * High-contrast, WCAG AAA accessible palette.
 * Every foreground/background pair maintains strong contrast (>9:1 for primary text/buttons).
 */
object EldeColors {
    val Background = Color(0xFFFAF7F2)        // Warm ivory paper
    val Surface = Color(0xFFFFFFFF)           // Crisp pure white cards
    val CardBorder = Color(0xFFB5ACA0)        // Clearly visible warm border
    val Navy = Color(0xFF123247)              // Deep navy primary (13.4:1 with white)
    val NavyLight = Color(0xFFDDEBF3)         // Soft light blue highlight (12:1 with TextPrimary)
    val PlayGreen = Color(0xFF14633E)         // Deep forest green (7.4:1 with white)
    val PauseAmber = Color(0xFFA8440B)        // Rich burnt amber (6.2:1 with white)
    val TextPrimary = Color(0xFF0D1317)       // Deep ink (18:1 on white)
    val TextSecondary = Color(0xFF33414D)     // Dark slate (10:1 on white)
    val SleepBg = Color(0xFF1A284A)           // Midnight indigo (14:1 with white)
    val SleepGold = Color(0xFFFFD666)         // Bright warm gold (11.5:1 on SleepBg)
    val UndoBg = Color(0xFFFFF4D6)            // Warm cream highlight for Undo banner
    val UndoBorder = Color(0xFF9E6600)
    val UndoText = Color(0xFF472D00)
    val UpdateBg = Color(0xFFFFF3CD)
    val UpdateText = Color(0xFF4A3500)
    val UpdateButton = Color(0xFF7A4F00)
    val ErrorBg = Color(0xFFFDE8E8)
    val ErrorText = Color(0xFF8B1A1A)
    val DoneGreen = Color(0xFF14633E)
    val DisabledBg = Color(0xFFD8DEE3)
    val DisabledText = Color(0xFF4F5D68)
}

private val EldeColorScheme = lightColorScheme(
    primary = EldeColors.Navy,
    onPrimary = Color.White,
    primaryContainer = EldeColors.NavyLight,
    onPrimaryContainer = EldeColors.TextPrimary,
    secondary = EldeColors.PlayGreen,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6EFE2),
    onSecondaryContainer = Color(0xFF0A3320),
    tertiary = EldeColors.PauseAmber,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCE4D6),
    onTertiaryContainer = Color(0xFF4A1D04),
    background = EldeColors.Background,
    onBackground = EldeColors.TextPrimary,
    surface = EldeColors.Surface,
    onSurface = EldeColors.TextPrimary,
    surfaceVariant = EldeColors.NavyLight,
    onSurfaceVariant = EldeColors.TextSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFDFBF8),
    surfaceContainer = Color(0xFFF5F0E8),
    surfaceContainerHigh = Color(0xFFEDE6DC),
    surfaceContainerHighest = Color(0xFFE5DDD2),
    outline = EldeColors.CardBorder,
    outlineVariant = Color(0xFFD5CEC4),
    error = EldeColors.ErrorText,
    onError = Color.White,
    errorContainer = EldeColors.ErrorBg,
    onErrorContainer = EldeColors.ErrorText
)

/**
 * IMPORTANT: Never hardcode `color` in Typography TextStyles!
 * Leaving color as Color.Unspecified lets LocalContentColor guarantee
 * white text on dark buttons/surfaces and dark ink on light cards.
 */
private val EldeTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold
    ),
    headlineMedium = TextStyle(
        fontSize = 25.sp,
        lineHeight = 31.sp,
        fontWeight = FontWeight.Bold
    ),
    titleLarge = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold
    ),
    titleMedium = TextStyle(
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Bold
    )
)

@Composable
fun eldeTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = EldeColors.TextPrimary,
    unfocusedTextColor = EldeColors.TextPrimary,
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
    focusedBorderColor = EldeColors.Navy,
    unfocusedBorderColor = EldeColors.CardBorder,
    focusedLabelColor = EldeColors.Navy,
    unfocusedLabelColor = EldeColors.TextSecondary,
    cursorColor = EldeColors.Navy
)

@Composable
fun eldeChipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
    containerColor = Color.White,
    labelColor = EldeColors.TextPrimary,
    selectedContainerColor = EldeColors.Navy,
    selectedLabelColor = Color.White,
    selectedLeadingIconColor = Color.White
)

@Composable
fun eldeSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = EldeColors.PlayGreen,
    uncheckedThumbColor = Color.White,
    uncheckedTrackColor = Color(0xFF7B8791),
    uncheckedBorderColor = Color(0xFF5A656E)
)

@Composable
fun EldeRadioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = EldeColorScheme,
        typography = EldeTypography,
        content = content
    )
}
