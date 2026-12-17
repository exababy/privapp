package com.privapp.personel.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(
    primary = Color(0xFF2B59C3),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF0B2A6B),
    secondary = Color(0xFF55627F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE1E7F5),
    onSecondaryContainer = Color(0xFF1A2540),
    tertiary = Color(0xFF0E8574),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDF2EA),
    onTertiaryContainer = Color(0xFF00382F),
    error = Color(0xFFBA3A2E),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD5),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF4F6FB),
    onBackground = Color(0xFF171B24),
    surface = Color(0xFFF4F6FB),
    onSurface = Color(0xFF171B24),
    surfaceVariant = Color(0xFFE2E6F0),
    onSurfaceVariant = Color(0xFF555D6E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFBFE),
    surfaceContainer = Color(0xFFEDF0F7),
    surfaceContainerHigh = Color(0xFFE7EAF2),
    surfaceContainerHighest = Color(0xFFE0E4ED),
    outline = Color(0xFF7A8296),
    outlineVariant = Color(0xFFD5DAE5),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA9C1FF),
    onPrimary = Color(0xFF0A2A75),
    primaryContainer = Color(0xFF1E418F),
    onPrimaryContainer = Color(0xFFDCE6FF),
    secondary = Color(0xFFBCC7E0),
    onSecondary = Color(0xFF263048),
    secondaryContainer = Color(0xFF364058),
    onSecondaryContainer = Color(0xFFDCE4F7),
    tertiary = Color(0xFF7FD8C6),
    onTertiary = Color(0xFF00382F),
    tertiaryContainer = Color(0xFF00504A),
    onTertiaryContainer = Color(0xFFCDF2EA),
    error = Color(0xFFFFB4A9),
    onError = Color(0xFF690004),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD5),
    background = Color(0xFF10131A),
    onBackground = Color(0xFFE3E6EE),
    surface = Color(0xFF10131A),
    onSurface = Color(0xFFE3E6EE),
    surfaceVariant = Color(0xFF3D4452),
    onSurfaceVariant = Color(0xFFBFC6D6),
    surfaceContainerLowest = Color(0xFF1A1E27),
    surfaceContainerLow = Color(0xFF171B23),
    surfaceContainer = Color(0xFF1D212B),
    surfaceContainerHigh = Color(0xFF262B36),
    surfaceContainerHighest = Color(0xFF303541),
    outline = Color(0xFF8991A3),
    outlineVariant = Color(0xFF3A4150),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val AppTypography = Typography().let { t ->
    t.copy(
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

/** Avatar arka planları için ton çiftleri (zemin, yazı). */
val AvatarTonlari: List<Pair<Color, Color>> = listOf(
    Color(0xFFDCE6FF) to Color(0xFF1E418F),
    Color(0xFFCDF2EA) to Color(0xFF00504A),
    Color(0xFFFFE2CC) to Color(0xFF7A3A00),
    Color(0xFFF3DCFF) to Color(0xFF5B2A86),
    Color(0xFFFFDCE5) to Color(0xFF8C1D40),
    Color(0xFFE3F1C8) to Color(0xFF34520A),
    Color(0xFFD5EEFF) to Color(0xFF004B70),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        shapes = AppShapes,
        typography = AppTypography,
        content = content,
    )
}
