# UI 主题：五版风格（v0.26）

> 令牌唯一来源 `ui/tokens/Tokens.kt`（WbColor.*）；`ui/Theme.kt` 映射 Material 语义位；页面只消费 `MaterialTheme.colorScheme` / 令牌，主题层外无硬编码色。切风格经 `UiPrefs.ThemeMode`（跟随系统/白/黑/高对比/品牌/纸质）持久化。

## 五版定位与关键令牌
| 版 | 定位 | bg | text | textSub | brand | onBrand | 对比 正文/副文/标题 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 白 Light | 默认浅色 | #F8F9FC | #191C20 | #44474F | #1F4FD8 | #FFFFFF | 16.24 / 8.83 / 6.63 |
| 黑 Dark | 深色 | #0E1014 | #E2E2E6 | #C4C6D0 | #B4C5FF | #002D7A | 14.74 / 11.18 / 7.47 |
| 高对比 HighContrast | 无障碍黑白 | #FFFFFF | #000000 | #1A1A1A | #0033CC | #FFFFFF | 21.00 / 17.40 / 8.95 |
| 品牌 Brand | indigo 品牌浅色 | #EEF2FF | #0F1730 | #33406B | #1F4FD8 | #FFFFFF | 15.84 / 9.00 / 6.63 |
| 纸质 Paper | 暖纸护眼 | #F5EFE6 | #2B2417 | #4A3F30 | #8A5A2B | #FFFFFF | 13.44 / 8.98 / 5.87 |

均满足 正文≥4.5、标题≥3（`node tools/theme-contrast.mjs` 断言）。

## 切换与状态栏
- 入口：「我的 → 外观」按钮（ThemeMode.entries，六项：跟随系统/白/黑/高对比/品牌/纸质）。
- 状态栏/导航栏图标明暗：MainActivity 依 `WbThemeStyle.isDark` 设 `isAppearanceLightStatusBars/NavigationBars`，五版一致可读。

## 假设
品牌色沿用 #1F4FD8；字体用系统默认（未引新字体资源）。第三~五风格：高对比 / 品牌 / 纸质。

## 未验
真机/模拟器未接：仅编译级验证，像素观感未验。复跑：`bash tools/build-android-local.sh :app:assembleDebug` 后 `adb install -r app/build/outputs/apk/debug/app-debug.apk`，在「我的→外观」逐版切换截图。
