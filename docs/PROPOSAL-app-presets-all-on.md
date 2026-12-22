# 增量提案：App 侧「预设 · 功能全部开启」

> 状态：**待批（未实现）**。原因：现有 App 无预设/feature-flag 容器，新增预设项属冻结枚举/schema 的扩展；按规则只写提案、不改代码。

## 背景

当前功能可用性 = 宿主能力门控（契约冻结）+ 编译期模块（恒开）+ 少量界面偏好。无「app 预设」可一键把功能全开。

## 建议新增（纯增量，不改既有字段语义）

1. 新增 `AppPreset` 枚举：`DEFAULT` / `ALL_ON`（`data/AppPreset.kt`）。
2. `UiPrefs` 增 `preset()`/`setPreset()`（新 KEY `app_preset`，默认 DEFAULT）——新增键，不改既有键。
3. `AppFeatures.registry` 依据 preset 合并可选模块（若将来有可选模块）。
4. 语义边界：preset 只影响 **App 侧可选/可降级模块**；**不改变宿主能力**（capability 仍由 host 决定，缺即降级，不伪造）。

## 影响与回退

- 只增不改；默认 DEFAULT 保持现状，可回退（删 key 即回落）。
- 不触碰契约 JSON。

## 待批问题

- 是否批准新增 `AppPreset` 枚举 + `UiPrefs.app_preset` 键？
- 「全部开启」是否允许把**当前因能力缺失而降级**的入口也标为开（会造成假可用）——建议**否**，只开 App 侧真实可选项。
