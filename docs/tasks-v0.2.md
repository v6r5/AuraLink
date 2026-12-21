# Tasks v0.2（只读投影）

- [x] T1 SPEC-v0.2 / plan-v0.2（FR、AC、契约缺口记录）
- [x] T2 HostApi：Inbox / Tasks / TaskDetail 模型与容错解析；`fetchInbox`、`fetchTasks(cursor)`、`fetchTask(id)`；路径/查询编码
- [x] T3 ViewModel：`LoadState`、Tab 按需加载、能力门禁、加载更多、详情开关
- [x] T4 UI：收件箱（分类/条目/不可用原因）、任务（列表/空态/加载更多）、任务详情（overview + 3 块）、错误重试
- [x] T5 单测 +5：收件箱分类、任务分页、详情块、taskId 编码、503 能力不可用（共 18 条通过）
- [x] T6 本地构建 v0.2.0 debug APK（sha256 `c414329c…4b11`，`/sdcard/dsh/dist/aura-link-0.2.0-debug.apk`）
- [ ] T7 真机验证 AC-1…AC-6（等用户安装 APK / 启动 Shizuku 与白名单）
- [x] T8a 适配层实现 `/tasks`、`/tasks/{taskId}`（会话映射，见 `docs/SPEC-adapter-v0.2.md`；单测 16/16）
- [ ] T8b 适配层实现 `/inbox`（待确定审批/门禁数据源）
- [ ] T9 CI 首次运行（等 GitHub 仓库 + token）

## 已知缺口

- 契约未定义 `TaskSummary` 字段、`/inbox` 分类 key 全枚举、详情块内 item 结构 → App 做容错读取，建议契约 minor 补充（见 SPEC-v0.2 §4）。
- 适配层 v0.1 所有业务能力为 `unavailable/UNSUPPORTED`，真机连真宿主时收件箱/任务会显示原因而不是数据。
