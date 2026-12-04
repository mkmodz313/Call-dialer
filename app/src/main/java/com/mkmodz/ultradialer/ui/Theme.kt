package com.mkmodz.ultradialer.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Gold = Color(0xFFD4AF37)
val Cyan = Color(0xFF22D3EE)
val Graphite = Color(0xFF16181D)
val Ink = Color(0xFF08090B)
val CallGreen = Color(0xFF22C55E)
val CallRed = Color(0xFFEF4444)

private val MkTypography = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Light, fontSize = 34.sp, letterSpacing = 1.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = 0.5.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 1.sp),
)

@Composable
fun MkTheme(dark: Boolean, content: @Composable () -> Unit) {
    val scheme = if (dark) darkColorScheme(
        primary = Gold, secondary = Cyan, background = Ink, surface = Graphite,
        surfaceVariant = Color(0xFF23262D), onPrimary = Color.Black,
        onBackground = Color(0xFFF2F2F2), onSurface = Color(0xFFF2F2F2),
        onSurfaceVariant = Color(0xFFB4B8C0),
    ) else lightColorScheme(
        primary = Color(0xFF9A7A12), secondary = Color(0xFF0E8FA6), background = Color(0xFFF6F4EE),
        surface = Color.White, surfaceVariant = Color(0xFFECE8DC), onPrimary = Color.White,
        onBackground = Color(0xFF14161A), onSurface = Color(0xFF14161A),
        onSurfaceVariant = Color(0xFF55585F),
    )
    MaterialTheme(colorScheme = scheme, typography = MkTypography, content = content)
}

@Composable
fun isDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Lightweight glass look: translucent fill + thin rim. No shadows/gradients so scrolling and taps stay fast. */
@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(24.dp)): Modifier {
    val dark = isDark()
    val fill = if (dark) Color.White.copy(0.07f) else Color.White.copy(0.9f)
    val rim = if (dark) Gold.copy(0.28f) else Gold.copy(0.45f)
    return this
        .background(fill, shape)
        .border(1.dp, rim, shape)
}

/** Pink / gold 3D palette used by keys and call buttons. */
val PinkTop = Color(0xFFFF8CC0)
val PinkBot = Color(0xFFC2185B)
val PinkPressTop = Color(0xFFE0609A)
val PinkPressBot = Color(0xFF9C1450)
val GoldTop = Color(0xFFF6D365)

/** 3D raised face: vertical gradient (light top, deep bottom) and a thin bright rim. No extra shadow layer,
 *  so every key is a single cheap draw. */
@Composable
fun Modifier.raised3d(top: Color, bottom: Color, shape: Shape, pressed: Boolean = false): Modifier =
    this
        .clip(shape)
        .background(androidx.compose.runtime.remember(top, bottom) { Brush.verticalGradient(listOf(top, bottom)) }, shape)
        .border(1.dp, Color.White.copy(if (pressed) 0.15f else 0.35f), shape)

/** Main text colour: pure white on the dark image background (so unsaved numbers are never black). */
@Composable
fun textPrimary(): Color = if (isDark()) Color.White else MaterialTheme.colorScheme.onBackground
