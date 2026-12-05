package com.example.automations.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// ═══════════════════════════════════════════════════════════════
// SEMANTIC COLOR EXTENSIONS FOR MATERIAL3 COLORSCHEME
// ═══════════════════════════════════════════════════════════════

private val ColorScheme.isLight: Boolean
    get() = background.luminance() > 0.5f

@Composable
private fun provideSemanticColors() {
    // This composition local provides semantic colors
    // We'll use extension properties on ColorScheme instead
}

val ColorScheme.successContainer: Color
    get() = if (isLight) Success100 else Success800

val ColorScheme.onSuccessContainer: Color
    get() = if (isLight) Success900 else Success50

val ColorScheme.success: Color
    get() = if (isLight) Success500 else Success300

val ColorScheme.onSuccess: Color
    get() = if (isLight) Color.White else Success950

val ColorScheme.warningContainer: Color
    get() = if (isLight) Warning100 else Warning800

val ColorScheme.onWarningContainer: Color
    get() = if (isLight) Warning900 else Warning50

val ColorScheme.warning: Color
    get() = if (isLight) Warning500 else Warning300

val ColorScheme.onWarning: Color
    get() = if (isLight) Color.White else Warning950