# Acceptance v0.6（自研对话面板）

> 2026-12-22 · 真机项未验证前写「未验证」。

| AC | 状态 | 证据 |
| --- | --- | --- |
| AC-1 发送成功与刷新 | 代码实现；真机未验证 | `AuraLinkViewModel.sendChat` → `openTask(taskId)` |
| AC-2 幂等重放不重复投递 | 通过 | 适配层测试 26/26 |
| AC-3 边界状态码 | 通过 | 适配层测试（MESSAGE_REQUIRED / IDEMPOTENCY_KEY_REQUIRED / 403 / 404） |
| AC-4 网络失败入队「未生效」 | 代码实现 | `store.enqueueWrite(...)` + 文案「已加入待发队列（未生效）」 |
| AC-5 构建与测试 | 通过 | 见构建记录（JVM / 契约 / 适配层 + APK） |
| AC-6 契约扩展已登记 | 通过 | `GAP-BACKLOG` §5 + `UI-SCHEME` §3.1 |
