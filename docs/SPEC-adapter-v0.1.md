# SPEC v0.1 — 宿主适配层（DSH 插件，最小实现）

> 状态：已实现并单测通过（未安装进用户 profile） · 2026-12-21
> 位置：`adapters/auralink-host-adapter/` · 契约：`contract-v1/host-adapter-contract.v1.json` v1.0
> 依据：D1（适配层由 DSH 插件 Host 半承载）、D2（设备 token + 读写作用域 + 远程 TLS）、A6（v0.1 不做配对码）

## 1. 目标

让「AuraLink」App 能连上真实 DSH：在 DSH webServer 上挂 `/host-adapter/v1`，实现 `GET /meta` 与 `GET /health`，其余端点按契约诚实返回不可用。

## 2. 功能需求（FR）

| 编号 | 需求 |
| --- | --- |
| FR-1 | 插件以 bundle 形式注册（`dsh.bundle.patch`），`apply(ctx, config)` 通过 `ctx.webServer.register({kind:'prefix', path:'/host-adapter/v1', auth:'anonymous', handler})` 挂载，`ctx.effect` 负责清理。 |
| FR-2 | 鉴权：`Authorization: Bearer <token>`；token 来自 `config.tokens: [{token, scope}]` 或环境变量 `DSH_HOST_ADAPTER_TOKEN` / `DSH_HOST_ADAPTER_SCOPE`；无效/缺失 → 401 `UNAUTHENTICATED`。长度 < 8 的 token 视为未配置。 |
| FR-3 | 版本协商：缺 `X-Contract-Version` 或格式非法 → 400 `VALIDATION_FAILED`；主版本 ≠ 1 → 400 `VERSION_UNSUPPORTED`；同 major 任意 minor 可用。 |
| FR-4 | `GET /meta`：返回合同外壳 + `hostId/hostKind/hostName/dshVersion/adapterVersion/contract{1,0}/capabilities`；能力表按契约完整输出，当前全部 `status: unavailable, writable: false, reasons: ['UNSUPPORTED']`（含 vibecoding 子能力）。 |
| FR-5 | `GET /health`：返回 `{status, dependencies}`；依赖全部 ok → availability ready；否则 status degraded + availability partial（reason `UPSTREAM_ERROR`）。 |
| FR-6 | 已识别但未实现的契约端点：写端点先校验作用域（read token → 403 `FORBIDDEN`），然后 503 `CAPABILITY_UNAVAILABLE` + `details.reason = UNSUPPORTED`，不返回 data。 |
| FR-7 | 未知路径 → 404 `NOT_FOUND`；非 `/host-adapter/v1` 前缀 → 404。 |
| FR-8 | 响应头：`content-type: application/json; charset=utf-8`、`cache-control: no-store`、`x-contract-version: 1.0`。 |
| FR-9 | 不写 DSH 会话/状态；不打印请求头与 token；响应体不回显 token。 |

## 3. 非功能需求（NFR）

- 零第三方依赖，只用 Node 内置模块（`node:fs`、`node:http` 不需要）。
- 不改变 DSH 既有行为；卸载插件即移除路由。
- 适配层版本 0.1.0；`engines.dsh: ^0.3.0-rc.2`（当前运行 DSH 0.3.0-rc.2）。

## 4. 验收项（AC）

| 编号 | 场景 | 证据 |
| --- | --- | --- |
| AC-A1 | 缺 token / 错 token → 401 | `test/adapter.test.mjs`（2 条） |
| AC-A2 | 缺版本头 / 错误主版本 / 任意 minor | 同上（1 条） |
| AC-A3 | /meta 外壳、能力表、无 token 回显 | 同上（1 条） |
| AC-A4 | /health ok 与 degraded | 同上（1 条） |
| AC-A5 | 未实现端点 503 + UNSUPPORTED；写端点 read token 403 | 同上（2 条） |
| AC-A6 | 未知路径 404；弱 token 被忽略；插件注册 prefix 路由可直接服务 | 同上（3 条） |
| AC-A7 | 安装进真实 DSH profile 后 App 能连上 | 未验证（待用户同意安装） |

## 5. 范围外

- 配对码 → token、token 轮换/撤销；/inbox、/tasks、/approvals、/dispatch、/memory、/vibecoding 等业务端点；真实 DSH 数据映射；流式事件。

## 6. 安装前注意

安装会改 `/root/.dsh/profiles/web`（D1 的产物）。必须先备份 profile 并由用户确认（PREP §C）。安装后需在插件配置填 token；建议用 `crypto.randomBytes(24).toString('base64url')` 生成 32 位随机串。
