# Plan v0.3 — 实现方案

## 1. 改动

| 模块 | 文件 | 改动 |
| --- | --- | --- |
| 网络 | `data/HostApi.kt` | `dispatch()` / `taskAction()` / `approvalDecision()`；统一 `post()` + `execute()`；`DispatchResult` / `TaskActionResult` / `ApprovalResult` 与解析 |
| 状态 | `ui/AuraLinkViewModel.kt` | `WriteState`、派活表单与确认、任务动作确认、审批决定、幂等键生成与复用、能力门禁、成功后刷新 |
| 界面 | `ui/HomeScreen.kt` | FAB 派活 + 表单/确认对话框；任务详情动作区 + 确认；审批区（同意/拒绝 + 理由） |
| 入口 | `MainActivity.kt` | 新回调 |
| 测试 | `HostApiTest.kt` | 5 条写路径单测 |

## 2. 关键设计

1. **一次性幂等键**：`WriteTarget` 保存目标 + 键；提交成功后清空，重开表单换新键；失败保留同一键以便「重试」真正幂等。
2. **确认即门禁**：UI 层先弹确认，确认回调才调用 ViewModel 的 `confirmWrite()`；ViewModel 再校验能力，避免绕过。
3. **不做乐观更新**：成功后重新拉取受影响数据（任务列表 / 任务详情）。
4. **审批列表**：`/inbox` 的 `approval` 分类不可用时只显示原因；`approvals` 能力 ready 时才允许打开审批详情与决定（当前适配层未实现，因此实际为不可用状态，属预期）。

## 3. 风险与回滚

| 风险 | 处置 |
| --- | --- |
| 重复提交产生重复任务 | 幂等键 + 重试复用同键；服务端 24h 窗口幂等 |
| 版本冲突 | `VERSION_CONFLICT` → 提示刷新，不自动覆盖 |
| 误操作停止任务 | 二次确认明确提示不可逆 |
| 回滚 | 写路径无本地状态迁移，回退提交即可；服务端幂等键窗口不影响回滚 |
