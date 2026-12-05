package com.openbili.pad.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

@Composable
fun BiliTheme(
    mode: AppearanceMode = AppearanceMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = AppearancePrefs.resolveDark(mode, isSystemInDarkTheme())
    val palette = if (darkTheme) DarkPalette else LightPalette

    CompositionLocalProvider(LocalBiliPalette provides palette) {
        MaterialTheme(colorScheme = schemeFrom(palette, darkTheme), content = content)
    }
}

/** 在纯色底上取可读前景（黑/白），避免强调色上文字对比不足。 */
internal fun readableOn(background: Color): Color =
    if (background.luminance() > 0.55f) Color(0xFF18191C) else Color.White

/** 由自定义调色板生成完整的 M3 ColorScheme，深色/浅色共用一套映射。 */
internal fun schemeFrom(p: BiliPalette, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p.pink,
        onPrimary = readableOn(p.pink),
        primaryContainer = p.pinkContainer,
        onPrimaryContainer = p.textPrimary,
        secondary = p.blue,
        onSecondary = readableOn(p.blue),
        secondaryContainer = p.surfaceAlt,
        onSecondaryContainer = p.textPrimary,
        tertiary = p.blue,
        onTertiary = readableOn(p.blue),
        background = p.background,
        onBackground = p.textPrimary,
        surface = p.surface,
        onSurface = p.textPrimary,
        surfaceVariant = p.surfaceAlt,
        onSurfaceVariant = p.textSecondary,
        surfaceContainerLowest = p.background,
        surfaceContainerLow = p.surface,
        surfaceContainer = p.surface,
        surfaceContainerHigh = p.surfaceElevated,
        surfaceContainerHighest = p.surfaceElevated,
        outline = p.divider,
        outlineVariant = p.outlineVariant,
        error = p.danger,
        onError = Color.White,
        errorContainer = p.dangerContainer,
        onErrorContainer = p.danger,
        inverseSurface = p.textPrimary,
        inverseOnSurface = p.surface,
        scrim = p.scrim,
    )
}
