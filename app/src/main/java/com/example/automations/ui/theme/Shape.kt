package com.example.automations.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

// ═══════════════════════════════════════════════════════════════
// SHAPE SYSTEM — Sleek futuristic geometry
// ═══════════════════════════════════════════════════════════════

val ShapeExtraSmall  = RoundedCornerShape(6.dp)   // HUD chips, status pills
val ShapeSmall       = RoundedCornerShape(12.dp)  // Buttons, inputs, inner badges
val ShapeMedium      = RoundedCornerShape(16.dp)  // Inner panels, dialogs, sheets
val ShapeLarge       = RoundedCornerShape(20.dp)  // Feature cards, major containers
val ShapeExtraLarge  = RoundedCornerShape(24.dp)  // Hero sections, empty states
val ShapeFull        = RoundedCornerShape(28.dp)  // Floating action buttons, pills
val ShapeCircle      = RoundedCornerShape(50.dp)  // Circular elements

// Specialized shapes
val ShapeTopSheet    = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 0.dp, bottomEnd = 0.dp)
val ShapeBottomSheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
val ShapeCard        = ShapeLarge
val ShapeDialog      = ShapeExtraLarge
