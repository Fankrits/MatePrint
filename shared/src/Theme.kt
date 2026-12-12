package com.fankrits.mateprint

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.materialkolor.material3.rememberDynamicColorScheme

/** Follow the device, or force light or dark. */
enum class ThemeMode(private val en: String) { System(mark("System")), Light(mark("Light")), Dark(mark("Dark")); val label: String get() = tr(en) }

/** A color theme. [seed] is the one color Material Kolor builds the whole Material 3 scheme from; null is Material's own default purple. */
enum class Palette(private val en: String, val seed: Color?) {
    Material(mark("Material"), null),
    Blue(mark("Blue"), Color(0xFF2F6BFF)),
    Teal(mark("Teal"), Color(0xFF00897B)),
    Green(mark("Green"), Color(0xFF2E7D32)),
    Orange(mark("Orange"), Color(0xFFEF6C00)),
    Rose(mark("Rose"), Color(0xFFD81B60)),
    Slate(mark("Slate"), Color(0xFF607D8B));

    val label: String get() = tr(en)
}

/** What a swatch shows for [this]: the seed, or the purple Material's default scheme is built around. */
val Palette.swatch: Color get() = seed ?: Color(0xFF6750A4)

@Composable
fun MateTheme(mode: ThemeMode, palette: Palette, direction: LayoutDirection = LocalLayoutDirection.current, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val scheme = palette.seed?.let { rememberDynamicColorScheme(seedColor = it, isDark = dark) }
        ?: if (dark) darkColorScheme() else lightColorScheme()
    CompositionLocalProvider(LocalLayoutDirection provides direction) { MaterialTheme(colorScheme = scheme, content = content) }
}
