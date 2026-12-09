package com.musacmyk.ambilin.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(
    primary = Color(0xFF1F4D3A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EDE6),
    onPrimaryContainer = Color(0xFF0F2E22),
    background = Color(0xFFF6F3EE),
    onBackground = Color(0xFF1D1B18),
    surface = Color(0xFFFFFDF9),
    onSurface = Color(0xFF1D1B18),
    surfaceVariant = Color(0xFFEFEAE2),
    onSurfaceVariant = Color(0xFF6F6A62),
    outline = Color(0xFFE0D9CE),
    outlineVariant = Color(0xFFE9E3D9),
    error = Color(0xFF9A3B1B),
    errorContainer = Color(0xFFFBEEE8),
    onErrorContainer = Color(0xFF9A3B1B),
    tertiary = Color(0xFFC9962E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8CCBAA),
    onPrimary = Color(0xFF0C2A1E),
    primaryContainer = Color(0xFF1F3B2F),
    onPrimaryContainer = Color(0xFFD3EBDD),
    background = Color(0xFF141311),
    onBackground = Color(0xFFECE7DF),
    surface = Color(0xFF1C1B18),
    onSurface = Color(0xFFECE7DF),
    surfaceVariant = Color(0xFF2A2824),
    onSurfaceVariant = Color(0xFFA9A297),
    outline = Color(0xFF3A3732),
    outlineVariant = Color(0xFF302D29),
    error = Color(0xFFF2A68A),
    errorContainer = Color(0xFF3A1F16),
    onErrorContainer = Color(0xFFF6C3B1),
    tertiary = Color(0xFFE7C178),
)

private val Serif = FontFamily.Serif

private val Type = Typography().let {
    it.copy(
        headlineLarge = TextStyle(fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 36.sp),
        titleLarge = TextStyle(fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 26.sp),
    )
}

@Composable
fun AmbilinTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = Type,
        content = content,
    )
}
