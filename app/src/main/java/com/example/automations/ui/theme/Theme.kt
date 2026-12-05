package com.example.automations.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// ═══════════════════════════════════════════════════════════════
// LIGHT COLOR SCHEME — Frost-Tech Ice & Cyber Cyan
// ═══════════════════════════════════════════════════════════════

private val LightColorScheme = lightColorScheme(
    primary = Brand500,
    onPrimary = Color.White,
    primaryContainer = Brand100,
    onPrimaryContainer = Brand900,

    secondary = Accent500,
    onSecondary = Color.White,
    secondaryContainer = Accent100,
    onSecondaryContainer = Accent900,

    tertiary = Success500,
    onTertiary = Color.White,
    tertiaryContainer = Success100,
    onTertiaryContainer = Success900,

    error = Error500,
    onError = Color.White,
    errorContainer = Error100,
    onErrorContainer = Error900,

    background = Neutral50,
    onBackground = Neutral950,
    surface = Color.White,
    onSurface = Neutral950,
    surfaceVariant = Neutral100,
    onSurfaceVariant = Neutral600,

    outline = Neutral300,
    outlineVariant = Neutral200,
    scrim = Color.Black,

    inverseSurface = Neutral900,
    inverseOnSurface = Neutral50,
    inversePrimary = Brand300,
)

// ═══════════════════════════════════════════════════════════════
// DARK COLOR SCHEME — Deep Space Obsidian HUD (Primary Aesthetic)
// ═══════════════════════════════════════════════════════════════

private val DarkColorScheme = darkColorScheme(
    primary = Brand300,
    onPrimary = Brand950,
    primaryContainer = Brand700,
    onPrimaryContainer = Brand100,

    secondary = Accent300,
    onSecondary = Accent950,
    secondaryContainer = Accent700,
    onSecondaryContainer = Accent100,

    tertiary = Success300,
    onTertiary = Success950,
    tertiaryContainer = Success700,
    onTertiaryContainer = Success100,

    error = Error300,
    onError = Error950,
    errorContainer = Error700,
    onErrorContainer = Error100,

    background = Neutral950,
    onBackground = Neutral50,
    surface = Neutral900,
    onSurface = Neutral50,
    surfaceVariant = Neutral800,
    onSurfaceVariant = Neutral400,

    outline = Neutral600,
    outlineVariant = Neutral700,
    scrim = Color.Black,

    inverseSurface = Neutral50,
    inverseOnSurface = Neutral950,
    inversePrimary = Brand500,
)

// ═══════════════════════════════════════════════════════════════
// THEME ENTRY POINT
// ═══════════════════════════════════════════════════════════════

@Composable
fun AutomationsTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = Shapes,
        content = content
    )
}

// ═══════════════════════════════════════════════════════════════
// SHAPES
// ═══════════════════════════════════════════════════════════════

val Shapes = androidx.compose.material3.Shapes(
    extraSmall = ShapeExtraSmall,
    small = ShapeSmall,
    medium = ShapeMedium,
    large = ShapeLarge,
    extraLarge = ShapeExtraLarge,
)
