# Acceptance v0.10.1（工具优先壳 Phase 1–4）

> 2026-12-22 · 本地验证；真机界面验收前写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 路由解析/编码/返回栈/标题 | 通过 | `RouteTest` 29 条（parse↔path 往返、中文/空格编码、未知路径 404、多余段 404、query 规则、压栈/相同路由不重复压栈/栈上限 32/back 回退核心根/selectTab 与 goCore 清栈/canGoBack/reset、标题含扩展模块与未注册回退） |
| AC-2 扩展注册表 | 通过 | `FeatureRegistryTest` 17 条（非法/重复 id 抛错、sidebarEntries 槽位过滤与排序、workbenchCards 排序与 maxCards 截断、能力门禁三种原因码 `CAPABILITY_UNAVAILABLE` / `CAPABILITY_NOT_READY:<key>:<status>` / `WRITE_SCOPE_REQUIRED`、resolve 四种结果、coreTabFor 用 parentCore 覆盖、EMPTY 为空） |
| AC-3 任务状态筛选分组 | 通过 | `TaskFiltersTest` 8 条（null 全匹配、live/running 归运行中、paused/suspended 归已暂停、persisted/terminal 归已完成、failed/error 归失败、未知筛选精确匹配、选项顺序与标签） |
| AC-4 既有功能不回归 + 构建 | 通过 | `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL 41s（`--rerun-tasks` 全量重建）；JVM **98/98**（EventFeed 7 + HealthProbe 4 + HostApi 24 + HostUrl 4 + TokenCipher 5 + FeatureRegistry 17 + Route 29 + TaskFilters 8）；契约 22/22、适配层 31/31、后端 66/66；APK 10,398,425 B，sha256 `34b9eadac9afdc515f6d89d26f6139f42acd4de2e5a987e177d3bcc755b68f37` |
| AC-5 窄/中/宽屏布局、抽屉、返回键、折叠、筛选、404 | 代码实现；**真机界面未验证** | `ui/shell/AppShell.kt`（<600dp 双模态抽屉、600–839dp 左栏默认 72dp 图标栏（可展开并持久化）+ 右抽屉、≥840dp 双侧栏常驻；单抽屉；遮罩/BackHandler 优先关抽屉；断点变化清抽屉；抽屉内系统栏 insets；折叠宽度 72/56dp；路由/主机/派活变化自动关抽屉；FAB 限制在中间内容区）；`ui/ShellSidebars.kt`（左右栏全部区块 + 折叠图标栏 + 筛选按 availability 置灰/原因码/真实计数）；`ui/HomeScreen.kt`（路由分发、刷新按路由分派、筛选不可用与空态区分、404、扩展占位/原因码）；`ui/ShellWorkbench.kt`（工作台槽位/ToolRow 消费者，空注册不占位）；需安装 0.10.1 APK 后确认视觉与交互 |
| AC-6 版本文档同步 | 通过 | `app/build.gradle.kts` versionCode 12 / versionName 0.10.1；新增 `SPEC-v0.10.1.md` / `acceptance-v0.10.1.md`；CHANGELOG / STATUS / README / ROADMAP 同步 |

## 未验证

- 真机安装 0.10.1 后界面验收：窄屏左右抽屉开关与系统返回键优先级、宽屏双侧栏折叠持久化、明暗主题、不同字体缩放下顶栏/底栏不溢出、筛选无结果与能力不可用态的区分。
- 未做屏幕截图/录屏取证（本机 `phone_sh` / Shizuku 仍不可用；可手动安装 `/sdcard/dsh/dist` 下 APK 后补验）。
- 扩展模块只经单测 fixture 验证；生产注册表为空，未接任何业务模块（按设计不预建）。
- 审查修复已合入：刷新按路由分派且重连保留当前核心页/筛选（不再无条件回 `/inbox`）；带 query 的核心根不算子页（不拦截返回、窄屏仍有 ☰）；模态抽屉选中即关闭、「收起」在抽屉内即关闭；中屏左栏默认 72dp；筛选/角标只在 availability ready 时给真实计数；`/inbox?filter=all`、`/tasks?status=all` 归一化为全部；「我的」后端健康显示最近检查摘要。
- 未修（记为后续）：`Route.Extension` 自身 coreTab 固定 ME（生产注册表为空，`parentCore` 覆盖仅影响底栏/解析；VM 侧 `tab` 派生暂未接 registry）；只读 token 作用域未在 App 侧显式识别（`writeScope` 暂按已连接=true 传入扩展门禁）；审计页期间探活恢复/队列重放后的数据重载未按来源 tab 区分。

## 备注

- 本轮提交期间有另一并行文档会话向仓库追加了 `UI-REDESIGN-SHELL.md` §20–§22 并把当时的工作区改动一并提交（commit `aba43ce`）；本版验收以当前工作树与后续提交为准。
