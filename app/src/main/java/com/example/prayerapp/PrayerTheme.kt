package com.example.prayerapp

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PrayerColors = lightColorScheme(
    primary = Color(0xFF1F3A68),            // deep blue
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6F7),   // soft blue
    onPrimaryContainer = Color(0xFF0F2347),
    secondary = Color(0xFF9A7B2F),          // gold
    onSecondary = Color.White,
    background = Color(0xFFF6F3EC),         // warm cream
    onBackground = Color(0xFF1B1B1F),
    surface = Color.White,
    onSurface = Color(0xFF1B1B1F),
    surfaceVariant = Color(0xFFEDE9DF),
    onSurfaceVariant = Color(0xFF4A4A50)
)

@Composable
fun PrayerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = PrayerColors, content = content)
}
