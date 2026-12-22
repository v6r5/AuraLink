package dev.auralink.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import dev.auralink.ui.tokens.WbColor

// Theme 只做「令牌 → Material 语义位」映射，不在此写死色值。
// 五风格共用同一套组件；页面只消费 MaterialTheme.colorScheme / ui/tokens。

/** 五版视觉风格（互斥）。 */
enum class WbThemeStyle(val label: String, val isDark: Boolean) {
    LIGHT("白", false),
    DARK("黑", true),
    HIGH_CONTRAST("高对比", false),
    BRAND("品牌", false),
    PAPER("纸质", false);

    companion object {
        /** SYSTEM 明暗解析到白/黑。 */
        fun fromSystem(dark: Boolean): WbThemeStyle = if (dark) DARK else LIGHT
    }
}

private val LightColors = lightColorScheme(
    primary = WbColor.Light.brand, onPrimary = WbColor.Light.onBrand,
    primaryContainer = WbColor.Light.brandSoft, onPrimaryContainer = WbColor.Light.onBrandContainer,
    secondary = WbColor.Light.textSub, onSecondary = WbColor.Light.surface,
    secondaryContainer = WbColor.Light.surfaceAlt, onSecondaryContainer = WbColor.Light.text,
    surface = WbColor.Light.bg, onSurface = WbColor.Light.text, onSurfaceVariant = WbColor.Light.textSub,
    background = WbColor.Light.bg, onBackground = WbColor.Light.text,
    error = WbColor.Light.danger, onError = WbColor.Light.surface,
    errorContainer = WbColor.Light.errorContainer, onErrorContainer = WbColor.Light.onErrorContainer
)

private val DarkColors = darkColorScheme(
    primary = WbColor.Dark.brand, onPrimary = WbColor.Dark.onBrand,
    primaryContainer = WbColor.Dark.brandSoft, onPrimaryContainer = WbColor.Dark.onBrandContainer,
    secondary = WbColor.Dark.textSub, onSecondary = WbColor.Dark.bg,
    secondaryContainer = WbColor.Dark.surfaceAlt, onSecondaryContainer = WbColor.Dark.text,
    surface = WbColor.Dark.bg, onSurface = WbColor.Dark.text, onSurfaceVariant = WbColor.Dark.textSub,
    background = WbColor.Dark.bg, onBackground = WbColor.Dark.text,
    error = WbColor.Dark.danger, onError = WbColor.Dark.bg,
    errorContainer = WbColor.Dark.errorContainer, onErrorContainer = WbColor.Dark.onErrorContainer
)

private val HighContrastColors = lightColorScheme(
    primary = WbColor.HighContrast.brand, onPrimary = WbColor.HighContrast.onBrand,
    primaryContainer = WbColor.HighContrast.brandSoft, onPrimaryContainer = WbColor.HighContrast.onBrandContainer,
    secondary = WbColor.HighContrast.textSub, onSecondary = WbColor.HighContrast.surface,
    secondaryContainer = WbColor.HighContrast.surfaceAlt, onSecondaryContainer = WbColor.HighContrast.text,
    surface = WbColor.HighContrast.bg, onSurface = WbColor.HighContrast.text, onSurfaceVariant = WbColor.HighContrast.textSub,
    background = WbColor.HighContrast.bg, onBackground = WbColor.HighContrast.text,
    error = WbColor.HighContrast.danger, onError = WbColor.HighContrast.onBrand,
    errorContainer = WbColor.HighContrast.errorContainer, onErrorContainer = WbColor.HighContrast.onErrorContainer
)

private val BrandColors = lightColorScheme(
    primary = WbColor.Brand.brand, onPrimary = WbColor.Brand.onBrand,
    primaryContainer = WbColor.Brand.brandSoft, onPrimaryContainer = WbColor.Brand.onBrandContainer,
    secondary = WbColor.Brand.textSub, onSecondary = WbColor.Brand.surface,
    secondaryContainer = WbColor.Brand.surfaceAlt, onSecondaryContainer = WbColor.Brand.text,
    surface = WbColor.Brand.bg, onSurface = WbColor.Brand.text, onSurfaceVariant = WbColor.Brand.textSub,
    background = WbColor.Brand.bg, onBackground = WbColor.Brand.text,
    error = WbColor.Brand.danger, onError = WbColor.Brand.onBrand,
    errorContainer = WbColor.Brand.errorContainer, onErrorContainer = WbColor.Brand.onErrorContainer
)

private val PaperColors = lightColorScheme(
    primary = WbColor.Paper.brand, onPrimary = WbColor.Paper.onBrand,
    primaryContainer = WbColor.Paper.brandSoft, onPrimaryContainer = WbColor.Paper.onBrandContainer,
    secondary = WbColor.Paper.textSub, onSecondary = WbColor.Paper.surface,
    secondaryContainer = WbColor.Paper.surfaceAlt, onSecondaryContainer = WbColor.Paper.text,
    surface = WbColor.Paper.bg, onSurface = WbColor.Paper.text, onSurfaceVariant = WbColor.Paper.textSub,
    background = WbColor.Paper.bg, onBackground = WbColor.Paper.text,
    error = WbColor.Paper.danger, onError = WbColor.Paper.onBrand,
    errorContainer = WbColor.Paper.errorContainer, onErrorContainer = WbColor.Paper.onErrorContainer
)

private fun schemeFor(style: WbThemeStyle) = when (style) {
    WbThemeStyle.LIGHT -> LightColors
    WbThemeStyle.DARK -> DarkColors
    WbThemeStyle.HIGH_CONTRAST -> HighContrastColors
    WbThemeStyle.BRAND -> BrandColors
    WbThemeStyle.PAPER -> PaperColors
}

/** 兼容旧调用：darkTheme 布尔 → 白/黑。 */
@Composable
fun AuraLinkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) = AuraLinkTheme(WbThemeStyle.fromSystem(darkTheme), content)

@Composable
fun AuraLinkTheme(style: WbThemeStyle, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = schemeFor(style), content = content)
}
