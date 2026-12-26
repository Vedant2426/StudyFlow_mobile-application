package com.vedantawachar22.studyflow.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vedantawachar22.studyflow.data.ThemeMode

val BrandViolet = Color(0xFF7000EF)
val BrandVioletDark = Color(0xFF9E66FF)
val DangerRed = Color(0xFFEF4444)
val DangerRedDark = Color(0xFFF87171)
val AmberAccent = Color(0xFFF59E0B)
val EmeraldAccent = Color(0xFF10B981)

private val LightColors = lightColorScheme(
    primary = BrandViolet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE4FF),
    onPrimaryContainer = Color(0xFF28005F),
    secondary = Color(0xFF5B5F71),
    onSecondary = Color.White,
    background = Color(0xFFF9FAFB),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF64748B),
    outline = Color(0xFFE2E8F0),
    error = DangerRed,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DarkColors = darkColorScheme(
    primary = BrandVioletDark,
    onPrimary = Color(0xFF1E004A),
    primaryContainer = Color(0xFF33185E),
    onPrimaryContainer = Color(0xFFE9DDFF),
    secondary = Color(0xFFCBD5E1),
    onSecondary = Color(0xFF1E293B),
    background = Color(0xFF060B18),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF0E1628),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF17223B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF1E293B),
    error = DangerRedDark,
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF3F151A),
    onErrorContainer = Color(0xFFFECACA)
)

private val StudyFlowTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold)
)

@Composable
fun StudyFlowTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        typography = StudyFlowTypography,
        content = content
    )
}
