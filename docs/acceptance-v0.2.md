# Acceptance v0.2（只读投影）

> 每项必须附可复现证据；未完成写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 收件箱 partial 与不可用分类 | 单测通过；真机待验 | `HostApiTest.fetchInboxParsesCategoriesAndUnavailableBlocks`（approval items=null、NO_PROVIDER） |
| AC-2 任务空态 / nextCursor / 加载更多 | 单测通过；真机待验 | `HostApiTest.fetchTasksParsesItemsAndCursorAndUsesGet`；UI 逻辑在 `TasksTab` |
| AC-3 任务 partial 不冒充全量 | 单测通过；真机待验 | 单测覆盖 partial 外壳；UI `NoticeBanner` 显示状态与原因 |
| AC-4 任务详情块与原因 | 单测通过；真机待验 | `HostApiTest.fetchTaskParsesBlocksAndUnavailableReasons` |
| AC-5 404 可读错误 | 单测通过；真机待验 | `HostApiTest.fetchTaskEncodesTaskIdInPath`（404 NOT_FOUND） |
| AC-6 能力门禁 | 代码实现；真机待验 | `AuraLinkViewModel.capabilityFailure`；适配层 v0.1 联调时显示 UNSUPPORTED |
| AC-7 只读（只发 GET） | 单测断言 + 代码审查 | MockWebServer 断言 GET；`HostApi` 无 POST/PUT 方法 |
| AC-8 编译 + 单测 + APK | 通过 | 本地 `tools/build-android-local.sh :app:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL；单测 18/18；v0.2.0 debug APK 10,119,797 B，sha256 `c414329cdd94c517ef1d3a003c5b893a816f1dc2609c886e8688425f6e704b11` |

## 本地验证证据（2026-12-21）

- JVM 单测：18/18（HostUrlTest 4 + HostApiTest 14）
- Node 测试：契约 21 + 适配层 10 = 31/31
- APK：`/sdcard/dsh/dist/aura-link-0.2.0-debug.apk`（versionCode 2 / versionName 0.2.0-debug）
- 真机安装仍未完成（Shizuku 未启动、白名单为空）
