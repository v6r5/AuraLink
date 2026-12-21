package dev.auralink.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import dev.auralink.ui.tokens.WbColor

// Theme 只做「令牌 → Material 语义位」的映射，不在这里写死任何色值。
// 新界面应直接引用 ui/tokens/Tokens.kt，MaterialTheme 仅作兼容。

private val LightColors = lightColorScheme(
    primary = WbColor.Light.brand,
    onPrimary = WbColor.Light.onBrand,
    primaryContainer = WbColor.Light.brandSoft,
    onPrimaryContainer = WbColor.Light.onBrandContainer,
    secondary = WbColor.Light.textSub,
    onSecondary = WbColor.Light.surface,
    secondaryContainer = WbColor.Light.surfaceAlt,
    onSecondaryContainer = WbColor.Light.text,
    surface = WbColor.Light.bg,
    onSurface = WbColor.Light.text,
    onSurfaceVariant = WbColor.Light.textSub,
    background = WbColor.Light.bg,
    error = WbColor.Light.danger,
    onError = WbColor.Light.surface,
    errorContainer = WbColor.Light.errorContainer,
    onErrorContainer = WbColor.Light.onErrorContainer
)

private val DarkColors = darkColorScheme(
    primary = WbColor.Dark.brand,
    onPrimary = WbColor.Dark.onBrand,
    primaryContainer = WbColor.Dark.brandSoft,
    onPrimaryContainer = WbColor.Dark.onBrandContainer,
    secondary = WbColor.Dark.textSub,
    onSecondary = WbColor.Dark.bg,
    secondaryContainer = WbColor.Dark.surfaceAlt,
    onSecondaryContainer = WbColor.Dark.text,
    surface = WbColor.Dark.bg,
    onSurface = WbColor.Dark.text,
    onSurfaceVariant = WbColor.Dark.textSub,
    background = WbColor.Dark.bg,
    error = WbColor.Dark.danger,
    onError = WbColor.Dark.bg,
    errorContainer = WbColor.Dark.errorContainer,
    onErrorContainer = WbColor.Dark.onErrorContainer
)

@Composable
fun AuraLinkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}