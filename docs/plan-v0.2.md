# Plan v0.2 — 实现方案

## 1. 模块与改动

| 模块 | 文件 | 改动 |
| --- | --- | --- |
| 网络/模型 | `data/HostApi.kt` | 新增 InboxPage / InboxCategory / InboxItem / TaskPage / TaskSummary / TaskDetail / TaskBlock / TaskBlockItem；`fetchInbox`、`fetchTasks(cursor)`、`fetchTask(id)`；宽容解析器；`parseAvailability` 复用 |
| 状态 | `ui/AuraLinkViewModel.kt` | 新增 `LoadState`、各 Tab 加载状态、`selectTab` 按需加载、`loadMoreTasks`、`openTask/closeTask`、能力门禁 |
| 界面 | `ui/HomeScreen.kt` | 收件箱 Tab（分类/条目/不可用原因）、任务 Tab（列表/空态/加载更多）、任务详情（overview + 3 块 + 返回）、错误与重试 |
| 入口 | `MainActivity.kt` | 传递新回调 |
| 测试 | `HostApiTest.kt` | 收件箱解析、任务分页、详情块、404、路径编码 |

## 2. 关键设计

- 状态统一：`LoadState<T> = Idle | Loading | Ready(value) | Failed(message)`；Tab 之间互不影响。
- 空 vs 不可用：`InboxCategory.items == null` 表示不可用；`TaskPage.availability.status` 决定空列表语义。
- 能力门禁在 ViewModel 里读 `connection.meta.capabilities`；服务端 503 `CAPABILITY_UNAVAILABLE` 也会映射为可读错误。
- 只读：`HostApi` 不新增任何 POST/PUT 方法。
- 追加分页：`fetchTasks(cursor)` 成功后把新 items 追加到已有 Ready 页，更新 `nextCursor`；失败保留现有列表并显示 `loadMoreError`。
- 详情：`selectedTaskId != null` 时 Home 顶部返回键 + 详情内容；`closeTask()` 回到列表且不重拉列表。

## 3. 风险与回滚

| 风险 | 处置 |
| --- | --- |
| 契约字段缺失导致解析崩 | 所有字段 `opt*` + 空值兜底；解析异常落 Failed |
| 宿主不支持能力 | `/meta` 门禁 + 503 映射；显示原因码 |
| 并发加载互相覆盖 | 每个 Tab 独立 LoadState；详情独立 LoadState |
| 回滚 | v0.2 只读，无数据迁移；回退到 v0.1 提交即可 |
