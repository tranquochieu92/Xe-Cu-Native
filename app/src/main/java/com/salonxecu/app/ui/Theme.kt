package com.salonxecu.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF0F62FE),
    secondary = Color(0xFF00875A),
    background = Color(0xFFF5F7FB),
    surface = Color(0xFFFFFFFF)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6EA8FE),
    secondary = Color(0xFF36B37E),
    background = Color(0xFF0F172A),
    surface = Color(0xFF1E293B)
)

@Composable
fun SalonXeCuTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
