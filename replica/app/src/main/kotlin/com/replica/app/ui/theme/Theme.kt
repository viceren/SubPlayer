package com.replica.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF1F6FEB),
    secondary = Color(0xFF3F5B7A),
    background = Color(0xFFF7F9FC),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF6FB1FF),
    secondary = Color(0xFF9CB4CE),
    background = Color(0xFF0E1116),
)

@Composable
fun SubPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) Dark else Light,
        content = content,
    )
}
