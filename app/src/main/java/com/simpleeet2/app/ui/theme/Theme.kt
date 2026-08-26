package com.simpleeet2.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val GreenHighConfidence = Color(0xFF2E7D32)
val GreenLight = Color(0xFFE8F5E9)

val YellowMediumConfidence = Color(0xFFF57F17)
val YellowLight = Color(0xFFFFFDE7)

val RedLowConfidence = Color(0xFFC62828)
val RedLight = Color(0xFFFFEBEE)

val SamsungDeXBlue = Color(0xFF0D47A1)
val SamsungDeXSurface = Color(0xFF1E293B)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF90CAF9),
    secondary = Color(0xFF81D4FA),
    tertiary = Color(0xFFA5D6A7),
    background = Color(0xFF121212),
    surface = Color(0xFF1E1E1E),
    onPrimary = Color(0xFF000000),
    onSurface = Color(0xFFEEEEEE)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF1976D2),
    secondary = Color(0xFF0288D1),
    tertiary = Color(0xFF388E3C),
    background = Color(0xFFF8F9FA),
    surface = Color(0xFFFFFFFF),
    onPrimary = Color.White,
    onSurface = Color(0xFF212121)
)

@Composable
fun SimpleEET2Theme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
