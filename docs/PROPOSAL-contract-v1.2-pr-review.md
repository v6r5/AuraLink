# 提案：契约 v1.2（minor-additive）— PR 审核端点

> 状态：**提案，未批准** · 2026-12-23 · 依据 `docs/constitution.md` §四（15–18）、`docs/SPEC-multi-agent-routing-v0.1.md` §12 G-1
> 约束：不改 `contract-v1/host-adapter-contract.v1.json`（真源），批准后再走版本流程同步 JSON、契约测试与假宿主。

## 1. 缺口（实测依据）

- 外部方案文档 §8.1/§11.3 要求「code-agent 生成补丁 → review-agent 审查 → 创建 `auto/ai-fix-*` 分支 → 生成 PR → 用户在 App 内看 diff/评论/批准/驳回」。
- 契约 v1 现有 47 端点中**无任何 PR 相关路径**：`grep -o '"/[a-z0-9/{}-]*"' host-adapter-contract.v1.json` 结果里只有 `/tasks` `/dispatch` `/approvals` `/inbox` `/events` `/files/*` 等，无 `pull-requests` / `diffs` / `branches`。
- 结论：PR 审核页**不能**在当前契约上实现；客户端不得自建 git/PR 能力（宪法 18）。

## 2. 提案：新增 4 个只读 + 1 个写端点（minor-additive）

| id | 方法 | 路径 | 能力键 | 作用域 | 语义 |
| --- | --- | --- | --- | --- | --- |
| pr-list | GET | `/pull-requests` | `pull-requests` | read | `query: status, projectId, cursor, limit`；`data{items:[PullRequestSummary], nextCursor}` |
| pr-get | GET | `/pull-requests/{prId}` | `pull-requests` | read | `data{summary, files:[FileDiff], checks:[CheckRun], availability}`；每块自带 availability |
| pr-diff | GET | `/pull-requests/{prId}/diff` | `pull-requests` | read | `data{files:[FileDiff]}`；`FileDiff{path, additions, deletions, patch}`，大 patch 分页 |
| pr-comments | GET | `/pull-requests/{prId}/comments` | `pull-requests` | read | `data{items:[Comment], nextCursor}` |
| pr-comment | POST | `/pull-requests/{prId}/comments` | `pull-requests` | write | `body{body, filePath?, line?}`；`writable=true` + `Idempotency-Key` + `expectedVersion`；`data{commentId, version}` |

**明确不做**：`merge` / `close` / `approve` 端点。合并属 L4 高风险，按宪法 23 与 SPEC §4 走 `/approvals` 决策 + 人工在 GitHub 操作；客户端不提供合并按钮。

## 3. 能力键与降级

- 新增能力键 `pull-requests`，未注入时 `availability.status=unavailable` → 客户端 PR 入口置灰并显示原因码，不发请求。
- `pr-get` 的 `files`/`checks` 块独立可用性：单块无来源仅该块 `available=false` 且字段为 `null`，其余块照常返回（同 `task-get` 口径）。
- 端点缺失时宿主返回 `503 CAPABILITY_UNAVAILABLE`，不得返回空数组冒充「没有 PR」。

## 4. 版本与兼容

- 契约 `1.0` → `1.2`（minor-additive；`1.1` 已被反馈域占用，编号需按实际已发布版本核对后落定）。
- APP 1.x 不硬编码 minor：以 `/meta` 能力表判断 `pull-requests` 是否存在（宪法 15）。
- 旧宿主（无该能力）与旧客户端（不请求）双向兼容，无破坏性变更。

## 5. 落地清单（批准后执行）

1. 改 `contract-v1/host-adapter-contract.v1.json`（JSON 真源，不可手改以外的流程）。
2. `contract-v1/tests/contract.test.mjs` 增用例：端点存在性、鉴权作用域、`writable` 需 `Idempotency-Key`、能力 unavailable → 503。
3. `contract-v1/lib/mock-host.mjs` 注入假 PR 提供方（1 条 PR、1 个文件 diff、1 条评论）。
4. `adapters/auralink-host-adapter` 挂 `pull-requests` 能力声明。
5. 之后才可写 PR 审核页 UI。

## 6. 未验证 / 待确认

- 宿主侧（DSH 插件）是否具备 git/PR 数据来源**未核实**；若不具备，本提案即使批准也无法注入真实数据，只能先落只读壳 + 503 诚实降级。
- `1.2` 版本号需与实际已发布契约版本核对（`1.1` 已在反馈域提案中占用）。
- 分页游标语义（`nextCursor`）与现有 `/tasks` 一致，未单独设计。
