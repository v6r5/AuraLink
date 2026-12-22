# Acceptance · PR Agent 后端 M1

> 2026-12-22 · 对照 `docs/SPEC-backend-M1.md` · 证据为本机可复现命令输出

运行：`cd backend && node --test test/*.test.mjs`

| 编号 | 断言 | 状态 | 证据 |
| --- | --- | --- | --- |
| AC-1 | 审计哈希链：追加连续、篡改/删行可检出、损坏拒绝追加、CLI 退出码 | 通过 | `audit.test.mjs` 3 条（链连续性、篡改 actor/删中间行、CLI verify 0/非 0） |
| AC-2 | 输入校验：路径穿越/绝对路径/反斜杠/控制字符/非法引用名/原型污染/超深/超长/NUL/恶意文件名 | 通过 | `validate.test.mjs` 4 条 |
| AC-3 | Agent 边界：受保护路径 + 白名单、既有测试保护、仅格式化开关、大改动保护（user 需确认 / auto 放弃）、非法路径 | 通过 | `rules.test.mjs` 5 条 |
| AC-4 | GitHub App：JWT 头/载荷/签名验证、installation token 签发与缓存/过期刷新、连通性 ok、NOT_CONFIGURED/INVALID_CREDENTIALS/RATE_LIMITED/UPSTREAM_UNAVAILABLE 映射、私钥文件读取 | 通过 | `github.test.mjs` 3 条 |
| AC-5 | Webhook：合法 202 + 审计哈希链 + 日志 traceId；坏签名/缺签名 401；恶意文件 400 PATH_TRAVERSAL；非法事件 400；未配置密钥 503；GET 405 | 通过 | `server.test.mjs` 新增 3 条 |
| AC-6 | M0 回归（config/log/health/metrics/server 原 21 条） | 通过 | 全量 39/39 |
| AC-7 | 全量测试与语法 | 通过 | 实测 `tests 39 / pass 39 / fail 0`；`node --check backend/src/*.mjs backend/test/*.mjs` 通过 |

## 测试计数（39）

| 文件 | 条数 |
| --- | --- |
| `config.test.mjs` | 6 |
| `audit.test.mjs` | 3 |
| `validate.test.mjs` | 4 |
| `rules.test.mjs` | 5 |
| `github.test.mjs` | 3 |
| `health.test.mjs` | 4 |
| `log.test.mjs` | 4 |
| `metrics.test.mjs` | 2 |
| `server.test.mjs` | 8 |
| 合计 | **39** |

## 未验证/范围外

- 真实 GitHub App 联网调用（需用户提供 App ID / Installation ID / 私钥，测试用注入 fetch 模拟）
- 真实 Webhook 投递（用本地 HMAC 签名请求模拟）
- Webhook 事件持久化与队列消费（M2）
- 审计链与 App/适配层的端到端联调（后续 M2/M3）
