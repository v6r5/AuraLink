# 功能开关清单与「全部开启」预设（现状核实）

> 依据：当前工作区源码（`/root/工作台app开发/AuraLink`），逐条指到文件:行。核实时间 2026-12-22。
> 结论先说：**Android App 本身没有「预设/feature-flag」容器**。真实布尔功能开关只在后端 `auralink-config.json.features`；App 内多为界面偏好与编译期模块；大多数功能可用性由**宿主能力门控**（契约冻结，App 侧不可开关）。

## 1. 开关清单（逐条 + 位置）

### A. 后端功能开关（唯一真正的布尔 feature flags）
| 开关 | 默认 | 定义位置 | 校验/声明 |
| --- | --- | --- | --- |
| `features.autoScan` | `false` | `auralink-config.json:3` | `backend/src/config.mjs:27`(默认) / `:180`(必填布尔) |
| `features.prProposals` | `true` | `auralink-config.json:3` | `backend/src/config.mjs:181` |
| `features.autoFix` | `false` | `auralink-config.json:3` | `backend/src/config.mjs:182` |
允许键集合：`backend/src/config.mjs:178`（`rejectUnknown(features,['autoScan','prProposals','autoFix'])`）。

### B. App 界面偏好（UiPrefs，非功能开关，但有默认值/枚举）
| 项 | 类型/默认 | 位置 |
| --- | --- | --- |
| `FrontMode` | NATIVE/HOSTWEB，默认 NATIVE | `app/src/main/java/dev/auralink/data/UiPrefs.kt:13`（enum）/:39（默认） |
| `ThemeMode` | SYSTEM/LIGHT/DARK，默认 SYSTEM | `UiPrefs.kt:19` / `:72` |
| `SidebarPrefs.leftCollapsed` | false | `UiPrefs.kt:27` / `:82` |
| `SidebarPrefs.rightCollapsed` | false | `UiPrefs.kt:28` / `:83` |
| `SidebarPrefs.mediumLeftExpanded` | false | `UiPrefs.kt:30` / `:84` |

### C. App 编译期功能模块（恒注册，非可关开关）
| 模块 | 位置 | 说明 |
| --- | --- | --- |
| `pet` 宠物域 | `app/src/main/java/dev/auralink/ui/AppFeatures.kt:24` | 恒注册 |
| `memory` 记忆只读 | `AppFeatures.kt:49` | 恒注册 |
| `AppFeatures.registry` | `AppFeatures.kt:63` | 两者都进 registry = 始终可用（受宿主能力门控才降级） |

### D. 宿主能力门控（契约冻结，App 侧不可开关）
- 22 个能力键：`contract-v1/host-adapter-contract.v1.json` 的 `capabilities`（inbox/tasks/dispatch/dag/approvals/models/model-selection/providers/memory/projects/agents/usage/web-search/learning/writing/library/files/maintenance/persona/emotion/events/vibecoding）。
- App 侧判定：`ui/shell/FeatureRegistry.kt` `availability()`（据 `capabilityStatus`）；`ui/AuraLinkViewModel.kt` `capabilityFailure(...)`。
- 这些由**宿主/契约**决定 ready 与否，App 代码不能把它们「开启」。

## 2. 「功能全部开启」预设——现状与可落地部分

- **App 侧无预设容器**：没有 `Preset`/`FeatureFlags` 结构。要新增「全部开启」预设（App 侧一键开关所有功能）**必须新增字段或枚举** → 属冻结枚举扩展，按规则写增量提案待批（见 `docs/PROPOSAL-app-presets-all-on.md`），不擅自改。
- **立即可落地（不动契约/枚举）**：后端 3 个 features 全开只需一份配置**实例**文件——新增 `auralink-config.all-on.json`（features 三项全 `true`），不改 schema、不改默认值。
- 界面偏好（FrontMode/ThemeMode/侧栏）本就都有可选项，UI 可选；不涉及预设。

## 3. 内存测量口径

见 `tools/memory-compare.sh` 与报告「内存对比」段。Android App 需真机/模拟器（本机无），标注待验 + 复跑命令。
