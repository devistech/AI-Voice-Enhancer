package com.example.ui.theme

import android.app.Activity
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.preferences.AppThemeMode

@Immutable
data class BrandPalette(
    val isDark: Boolean,
    val accentBlue: Color,
    val accentViolet: Color,
    val success: Color,
    val error: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val shadowColor: Color,
    val accentGradient: Brush,
    val heroCardGradient: Brush,
    val subtleGlowGradient: Brush
)

val LocalBrandPalette = staticCompositionLocalOf {
    BrandPalette(
        isDark = false,
        accentBlue = LightElectricBlue,
        accentViolet = LightSoftViolet,
        success = LightSuccessGreen,
        error = LightErrorRed,
        glassSurface = LightSurface,
        glassBorder = LightOutlineVariant,
        shadowColor = Color(0xFF0F172A).copy(alpha = 0.08f),
        accentGradient = Brush.linearGradient(listOf(LightElectricBlue, LightSoftViolet)),
        heroCardGradient = Brush.linearGradient(listOf(LightHeroTintStart, LightHeroTintEnd)),
        subtleGlowGradient = Brush.radialGradient(
            listOf(LightElectricBlue.copy(alpha = 0.14f), LightSoftViolet.copy(alpha = 0.05f), Color.Transparent)
        )
    )
}

val LocalReduceMotion = staticCompositionLocalOf { false }

private val DarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = SoftWhite,
    primaryContainer = DarkSurfaceElevated,
    onPrimaryContainer = SoftWhite,
    secondary = SoftViolet,
    onSecondary = SoftWhite,
    secondaryContainer = DarkSurfaceContainer,
    onSecondaryContainer = SoftWhite,
    tertiary = SuccessGreen,
    onTertiary = DeepNavy,
    background = DeepNavy,
    onBackground = SoftWhite,
    surface = SoftDarkBlue,
    onSurface = SoftWhite,
    surfaceVariant = DarkSurfaceContainer,
    onSurfaceVariant = MutedGray,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceElevated,
    outline = Color.White.copy(alpha = 0.16f),
    outlineVariant = Color.White.copy(alpha = 0.10f),
    error = ErrorRed,
    onError = DeepNavy
)

private val LightColorScheme = lightColorScheme(
    primary = LightElectricBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = LightSoftViolet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF312E81),
    tertiary = LightSuccessGreen,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF065F46),
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceContainer,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = LightErrorRed,
    onError = Color.White
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AIAudioEnhancersTheme(
    themeMode: AppThemeMode = AppThemeMode.LIGHT,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> DarkColorScheme
        else -> LightColorScheme
    }

    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    val brandPalette = remember(useDark, colorScheme, dynamicColor) {
        val blue = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) colorScheme.primary else if (useDark) ElectricBlue else LightElectricBlue
        val violet = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) colorScheme.secondary else if (useDark) SoftViolet else LightSoftViolet
        BrandPalette(
            isDark = useDark,
            accentBlue = blue,
            accentViolet = violet,
            success = if (useDark) SuccessGreen else LightSuccessGreen,
            error = if (useDark) ErrorRed else LightErrorRed,
            glassSurface = if (useDark) colorScheme.surface.copy(alpha = 0.78f) else colorScheme.surface,
            glassBorder = if (useDark) Color.White.copy(alpha = 0.10f) else colorScheme.outlineVariant,
            shadowColor = if (useDark) Color.Black.copy(alpha = 0.40f) else Color(0xFF0F172A).copy(alpha = 0.08f),
            accentGradient = Brush.linearGradient(listOf(blue, violet)),
            heroCardGradient = if (useDark) {
                Brush.linearGradient(listOf(DarkHeroTintStart, DarkHeroTintEnd))
            } else {
                Brush.linearGradient(listOf(LightHeroTintStart, LightHeroTintEnd))
            },
            subtleGlowGradient = Brush.radialGradient(
                listOf(
                    blue.copy(alpha = if (useDark) 0.24f else 0.14f),
                    violet.copy(alpha = if (useDark) 0.08f else 0.05f),
                    Color.Transparent
                )
            )
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !useDark
                    isAppearanceLightNavigationBars = !useDark
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalBrandPalette provides brandPalette,
        LocalReduceMotion provides reduceMotion
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
