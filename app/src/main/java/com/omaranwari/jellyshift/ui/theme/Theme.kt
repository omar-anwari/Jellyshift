package com.omaranwari.jellyshift.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.core.Accent
import com.omaranwari.jellyshift.core.TextSize

/** They're all light, so dark text works on every one */
val Accent.color: Color
    get() = when (this) {
        Accent.CYAN -> Color(0xFF60EDFA)
        Accent.BLUE -> Color(0xFF8AB8FF)
        Accent.PURPLE -> Color(0xFFC4A7FF)
        Accent.PINK -> Color(0xFFFF9EC7)
        Accent.ORANGE -> Color(0xFFFFB870)
        Accent.GREEN -> Color(0xFF8CEFA8)
    }

private val Colors = darkColorScheme(
    primary = Color(0xFF60EDFA),
    onPrimary = Color(0xFF0B1A20),
    primaryContainer = Color(0xFF123A42),
    onPrimaryContainer = Color(0xFFD5F9FD),
    secondaryContainer = Color(0xFF24272B),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFF7FF0C0),
    onTertiary = Color(0xFF06261A),
    background = Color(0xFF0B0E13),
    onBackground = Color.White,
    surface = Color(0xFF0B0E13),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF181E26),
    onSurfaceVariant = Color(0xFFA9B4C2),
    surfaceContainerLowest = Color(0xFF131820),
    surfaceContainerLow = Color(0xFF0F141A),
    surfaceContainer = Color(0xFF181E26),
    surfaceContainerHigh = Color(0xFF1E252E),
    surfaceContainerHighest = Color(0xFF24272B),
    outline = Color(0xFF3E4A59),
    outlineVariant = Color(0xFF292E36),
    error = Color(0xFFFFB4A9),
    onError = Color(0xFF680003),
)

/** One file with every weight in it */
private val DmSans = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.dm_sans, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    },
)

private fun style(size: Double, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0) =
    TextStyle(fontFamily = DmSans, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)

/** Sizes from the design. Google suggests 24sp and up for its top car quality tier, these are smaller, even at the largest text size */
private val ParkedTypography = Typography(
    displaySmall = style(46.0, 50, FontWeight.Bold, -1.2),
    headlineMedium = style(28.0, 34, FontWeight.SemiBold, -0.4),
    titleLarge = style(24.0, 30, FontWeight.SemiBold, -0.3),
    titleMedium = style(19.5, 25, FontWeight.SemiBold),
    titleSmall = style(16.0, 20, FontWeight.SemiBold),
    bodyLarge = style(18.0, 25),
    bodyMedium = style(16.5, 22),
    bodySmall = style(16.0, 21),
    labelLarge = style(18.0, 24, FontWeight.SemiBold),
    labelMedium = style(15.0, 18, FontWeight.SemiBold),
)

private val PhoneTypography = Typography(
    displaySmall = style(44.0, 52, FontWeight.Bold, 4.0),
    headlineLarge = style(33.0, 38, FontWeight.Bold, -0.8),
    headlineMedium = style(24.0, 30, FontWeight.SemiBold, -0.3),
    titleLarge = style(21.0, 27, FontWeight.SemiBold, -0.2),
    titleMedium = style(16.5, 22, FontWeight.SemiBold),
    titleSmall = style(15.5, 20, FontWeight.SemiBold),
    bodyLarge = style(17.0, 25),
    bodyMedium = style(16.0, 23),
    bodySmall = style(14.5, 20),
    labelLarge = style(17.0, 22, FontWeight.SemiBold),
)

private fun colors(accent: Accent) =
    Colors.copy(primary = accent.color, primaryContainer = lerp(Colors.background, accent.color, 0.22f))

@Composable
fun PhoneTheme(accent: Accent = Accent.CYAN, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors(accent), typography = PhoneTypography, content = content)

@Composable
fun ParkedTheme(accent: Accent = Accent.CYAN, textSize: TextSize = TextSize.NORMAL, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors(accent), typography = ParkedTypography) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * textSize.scale), content = content)
    }
