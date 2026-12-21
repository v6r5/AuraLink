# Acceptance v0.5（前端三模式 + 健康探测）

> 2026-12-22 · 对应 SPEC v0.5；真机项未验证前写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 三模式可切且持久 | 代码实现；真机未验证 | `UiPrefs` + `AuraLinkViewModel.switchFrontMode`；入口 `MineTab`「界面承载」卡 |
| AC-2 WebView 失败可重试/回原生 | 代码实现；真机未验证 | `WebScreen`：`onReceivedError(isForMainFrame)` → 错误页；`BackHandler` 先 goBack 再退出 |
| AC-3 退避/封顶/离线阈值/恢复 | 通过 | `HealthProbeTest` 4 条（共 27 条 JVM 单测） |
| AC-4 实例徽标 | 通过 | `HealthProbeTest.loopbackHostsAreTaggedLocal` |
| AC-5 编译/单测/APK | 通过 | JVM 27/27、契约 21/21、适配层 24/24；BUILD SUCCESSFUL；APK `0.5.0-debug` 10,201,775 B sha256 `3f390d87958df61a60e3a44afb0425a0d023818e943b3daea794d6d4333c6b1c` |
| AC-6 安全约束（无 JS 接口/不注入 token） | 代码审查 | `WebScreen` 未调用 `addJavascriptInterface`；`loadUrl(url)` 只带地址；`allowFileAccess=false` |
