# Tasks v0.3（写路径）

- [x] T1 SPEC-v0.3 / plan-v0.3（FR-1…FR-8、AC-1…AC-7、范围外清单）
- [x] T2 `HostApi`：`dispatch()` / `taskAction()` / `approvalDecision()`；统一 `post()` 带 `Idempotency-Key`；`DispatchResult` / `TaskActionResult` / `ApprovalResult` 解析
- [x] T3 ViewModel：`WriteState`、一次性幂等键（失败复用 / 成功换新）、能力门禁、成功后刷新受影响数据（不做乐观更新）
- [x] T4 UI：任务 Tab 派活 FAB + 表单 + 二次确认；任务详情动作区（暂停/继续/停止 + 不可逆提示）；审批同意/拒绝 + 拒绝理由
- [x] T5 单测 +5（幂等键、409 映射、expectedVersion、VERSION_CONFLICT、拒绝理由），JVM 单测共 19 条
- [x] T6 适配层实现写路径：`POST /dispatch`（建会话 + 投提示词）、`POST /tasks/{id}/actions`（stop = 取消回合）；`/meta` 按依赖声明 `dispatch` ready/writable 与 `tasks` writable
- [x] T7 适配层测试 +8（派活幂等/重放/409/字段校验/502、动作 stop/版本冲突/暂停降级/缺版本/404），共 24/24
- [x] T8 契约测试 21/21 保持全绿
- [x] T9 本地构建 v0.3.0 debug APK 并回填 `acceptance-v0.3.md`
- [ ] T10 真机验证 AC-1…AC-6（等用户安装 APK + 宿主装适配层插件）

## 已知缺口

- 契约未定义「任务版本」的来源：适配层用 DSH 会话 `state.cursor` 当 `taskVersion`；`expectedVersion=0` 视为「无版本期望」，跳过冲突校验。
- `pause` / `resume` 在 DSH 宿主侧无对应能力 → 适配层如实返回 503 `CAPABILITY_UNAVAILABLE` + `UNSUPPORTED`，不伪造成功。
- 审批（`/approvals`、`/inbox`）宿主侧仍无数据源，UI 只能显示原因码。
- 建会话成功但提示词未被受理时返回 502 且不写幂等回执（避免重试被"成功"掩盖），代价是重试可能多建一个空会话。
