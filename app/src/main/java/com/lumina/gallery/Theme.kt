package com.lumina.gallery

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color

val Violet=Color(0xFFA995FF)
val Pink=Color(0xFFF28AB8)
private val Dark=darkColorScheme(primary=Violet,onPrimary=Color(0xFF241052),secondary=Pink,
    background=Color(0xFF101014),surface=Color(0xFF101014),surfaceContainer=Color(0xFF1D1C23),surfaceVariant=Color(0xFF292730),onSurface=Color(0xFFF3EFF8),onSurfaceVariant=Color(0xFFBDB7C9))
private val Light=lightColorScheme(primary=Color(0xFF6844D3),secondary=Color(0xFFAB4479),
    background=Color(0xFFFAF8FF),surface=Color(0xFFFAF8FF),surfaceContainer=Color(0xFFF0ECF8))
val LocalThemeChoice=staticCompositionLocalOf { mutableStateOf("System") }
internal val LocalLuminaDarkTheme = staticCompositionLocalOf { false }
@Composable fun LuminaTheme(content: @Composable ()->Unit) {
    val app=LuminaApplication.instance
    val choice=remember { mutableStateOf(app.preferences.getString("theme","System") ?: "System") }
    val dark=when(choice.value) { "Dark" -> true; "Light" -> false; else -> isSystemInDarkTheme() }
    CompositionLocalProvider(LocalThemeChoice provides choice, LocalLuminaDarkTheme provides dark) {
        MaterialTheme(colorScheme=if(dark) Dark else Light, content=content)
    }
}
