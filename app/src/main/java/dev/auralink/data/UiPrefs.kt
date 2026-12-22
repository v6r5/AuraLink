package dev.auralink.data

import android.content.Context

/**
 * 前端承载模式（用户 2026-12-22 调整：只保留两种）。
 *
 * 1. [NATIVE] —— App 原生壳（默认，最省电、无认证风险）；
 * 2. [HOST_WEB] —— 内置 WebView 打开宿主原生 DSH Web（保留插件生态）。
 *
 * 「独立 SPA」模式已按用户要求移除：旧版本存过 `"spa"` 的偏好会回落成 [NATIVE]。
 */
enum class FrontMode(val key: String, val label: String) {
    NATIVE("native", "原生界面"),
    HOST_WEB("hostweb", "DSH 原生 Web")
}

/** v0.14 SET-002 外观：主题模式（跟随系统/浅色/深色）。 */
enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "白"),
    DARK("dark", "黑"),
    HIGH_CONTRAST("high_contrast", "高对比"),
    BRAND("brand", "品牌"),
    PAPER("paper", "纸质")
}

/** 宽屏左右侧栏的折叠偏好（v0.10.1 双侧栏壳）；仅界面偏好，不存业务数据。 */
data class SidebarPrefs(
    val leftCollapsed: Boolean = false,
    val rightCollapsed: Boolean = false,
    /** 中屏（600–839dp）左栏默认 72dp 图标栏，可手动展开为 240dp 并持久化。 */
    val mediumLeftExpanded: Boolean = false
)

/** 仅 UI 偏好（不存业务数据）：前端承载模式。 */
class UiPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)

    fun frontMode(): FrontMode =
        FrontMode.entries.firstOrNull { it.key == prefs.getString(KEY_MODE, null) } ?: FrontMode.NATIVE

    fun setFrontMode(mode: FrontMode) {
        prefs.edit().putString(KEY_MODE, mode.key).apply()
    }

    /** PR Agent 后端（backend/）健康检查地址；仅 UI 偏好，不存业务数据。 */
    fun backendUrl(): String = prefs.getString(KEY_BACKEND_URL, null)?.takeIf { it.isNotBlank() }
        ?: DEFAULT_BACKEND_URL

    fun setBackendUrl(url: String) {
        prefs.edit().putString(KEY_BACKEND_URL, url.trim()).apply()
    }

    fun sidebars(): SidebarPrefs = SidebarPrefs(
        leftCollapsed = prefs.getBoolean(KEY_LEFT_COLLAPSED, false),
        rightCollapsed = prefs.getBoolean(KEY_RIGHT_COLLAPSED, false),
        mediumLeftExpanded = prefs.getBoolean(KEY_MEDIUM_LEFT_EXPANDED, false)
    )

    fun setLeftCollapsed(collapsed: Boolean) {
        prefs.edit().putBoolean(KEY_LEFT_COLLAPSED, collapsed).apply()
    }

    fun setRightCollapsed(collapsed: Boolean) {
        prefs.edit().putBoolean(KEY_RIGHT_COLLAPSED, collapsed).apply()
    }

    fun setMediumLeftExpanded(expanded: Boolean) {
        prefs.edit().putBoolean(KEY_MEDIUM_LEFT_EXPANDED, expanded).apply()
    }

    fun themeMode(): ThemeMode =
        ThemeMode.entries.firstOrNull { it.key == prefs.getString(KEY_THEME, null) } ?: ThemeMode.SYSTEM

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.key).apply()
    }

    /** v0.23 功能预设档位（默认 INITIAL）。 */
    fun featurePreset(): FeaturePreset = FeaturePreset.byKey(prefs.getString(KEY_FEATURE_PRESET, null))

    fun setFeaturePreset(preset: FeaturePreset) {
        prefs.edit().putString(KEY_FEATURE_PRESET, preset.key).apply()
    }

    /** 自定义档位下已启用的功能 id 集合（逗号分隔；缺省=空集）。 */
    fun featureCustom(): Set<String> =
        (prefs.getString(KEY_FEATURE_CUSTOM, "") ?: "")
            .split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun setFeatureCustom(ids: Set<String>) {
        prefs.edit().putString(KEY_FEATURE_CUSTOM, ids.joinToString(",")).apply()
    }

    private companion object {
        const val KEY_MODE = "front_mode"
        const val KEY_BACKEND_URL = "backend_health_url"
        const val DEFAULT_BACKEND_URL = "http://127.0.0.1:8787"
        const val KEY_LEFT_COLLAPSED = "sidebar_left_collapsed"
        const val KEY_RIGHT_COLLAPSED = "sidebar_right_collapsed"
        const val KEY_MEDIUM_LEFT_EXPANDED = "sidebar_medium_left_expanded"
        const val KEY_THEME = "theme_mode"
        const val KEY_FEATURE_PRESET = "feature_preset"
        const val KEY_FEATURE_CUSTOM = "feature_custom"
    }
}
