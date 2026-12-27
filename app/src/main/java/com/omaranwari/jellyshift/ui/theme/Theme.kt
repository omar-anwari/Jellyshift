package com.omaranwari.jellyshift.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Colors = darkColorScheme(
    primary = Color(0xFF63D2E6),
    onPrimary = Color(0xFF07242A),
    primaryContainer = Color(0xFF1C3D45),
    onPrimaryContainer = Color(0xFFD5F5FB),
    secondaryContainer = Color(0xFF2B3136),
    onSecondaryContainer = Color.White,
    background = Color(0xFF15181B),
    onBackground = Color.White,
    surface = Color(0xFF15181B),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF23282C),
    onSurfaceVariant = Color(0xFFC3CACF),
    surfaceContainer = Color(0xFF1E2226),
    surfaceContainerHigh = Color(0xFF23282C),
    surfaceContainerHighest = Color(0xFF2B3136),
    outline = Color(0xFF6E787F),
    error = Color(0xFFFFB4A9),
    onError = Color(0xFF680003),
)

/** Google's car quality guidelines want text to be at least 24sp on the car display */
private val ParkedTypography = Typography(
    headlineMedium = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 24.sp, lineHeight = 32.sp),
    bodyMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp),
    labelLarge = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun PhoneTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, content = content)

@Composable
fun ParkedTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = Colors, typography = ParkedTypography, content = content)
