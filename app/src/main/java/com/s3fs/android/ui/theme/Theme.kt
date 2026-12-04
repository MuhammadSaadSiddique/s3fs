package com.s3fs.android.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.s3fs.android.data.repository.ThemeMode

val S3Teal = Color(0xFF00D2B8)
val S3TealDark = Color(0xFF00A892)
val S3Indigo = Color(0xFF6C8EFF)
val S3Amber = Color(0xFFF5A623)
val S3Coral = Color(0xFFFF6B6B)
val S3Emerald = Color(0xFF2CE59B)

private val DarkColors = darkColorScheme(
    primary = S3Teal,
    onPrimary = Color(0xFF00201B),
    primaryContainer = Color(0xFF004F44),
    onPrimaryContainer = Color(0xFF79F7E1),
    secondary = S3Indigo,
    onSecondary = Color(0xFF0B1C4D),
    secondaryContainer = Color(0xFF1F3268),
    onSecondaryContainer = Color(0xFFD8E2FF),
    tertiary = S3Amber,
    background = Color(0xFF090F17),
    onBackground = Color(0xFFE6EEF8),
    surface = Color(0xFF0F1824),
    onSurface = Color(0xFFE6EEF8),
    surfaceVariant = Color(0xFF182435),
    onSurfaceVariant = Color(0xFF9FB0C7),
    surfaceContainerLow = Color(0xFF111B28),
    surfaceContainer = Color(0xFF162231),
    surfaceContainerHigh = Color(0xFF1C2B3E),
    outline = Color(0xFF2D4059),
    error = S3Coral,
    onError = Color(0xFF3F0606)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF008978),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC2F5EB),
    onPrimaryContainer = Color(0xFF002B24),
    secondary = Color(0xFF3E5CE0),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE4FF),
    onSecondaryContainer = Color(0xFF0A1D66),
    tertiary = Color(0xFFC77D00),
    background = Color(0xFFF4F7FB),
    onBackground = Color(0xFF0F1722),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F1722),
    surfaceVariant = Color(0xFFE6EDF6),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFEEF3F9),
    surfaceContainerHigh = Color(0xFFE2E9F2),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFD93838),
    onError = Color.White
)

private val S3fsTypography = Typography(
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 19.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
)

@Composable
fun S3fsTheme(
    themeMode: ThemeMode,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = S3fsTypography,
        content = content
    )
}
