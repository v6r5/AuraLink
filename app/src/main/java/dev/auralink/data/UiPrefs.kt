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

    private companion object {
        const val KEY_MODE = "front_mode"
        const val KEY_BACKEND_URL = "backend_health_url"
        const val DEFAULT_BACKEND_URL = "http://127.0.0.1:8787"
    }
}
