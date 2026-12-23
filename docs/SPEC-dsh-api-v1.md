# dsh-api 接口面冻结（v1，草案）

> 依据：DSH 检出目录 `/opt/node-v24.22.3-linux-arm64/lib/node_modules/@deepseek-ai/dsh` 的 `docs/api-gateway.zh.md`（全文通读）与本轮 grep 实测。未做任何代码改动。

## 1. 协议（已冻结）
- 传输：Connection 的 `/api` 路由；HTTP 形态 `POST /api/<namespace>/<method>`，请求体只含一个具名 `args` 对象。
- 进程内/客户端形态：`connection.rpc.call("/api", "<namespace>/<method>", { args }, signal)`。
- 流式：`@Remote({mode:"stream"})` 经多路复用 `/api/remote.mux`（WebSocket）。
- 鉴权：Connection 在进入 HTTP bridge 前做 `/api` 统一信任检查；之后按 `ctx.remoteAccess.decide(principal, resource)` 做资源级授权；非 owner 调用被拒。
- 校验：`args` 字段集必须与描述符完全一致；多余/缺失字段、schema 不符、方法不存在均在业务代码外失败。
- 错误码（wire 可见）：`gateway/peer-disposed`、`gateway/lookup-unavailable`、`gateway/internal`、`session/not-found`、`session/agent-busy`（后两者由 Session Controller 抛出，Gateway 原样编码）。
- 版本：Gateway 不单独暴露 version 字段；契约版本由 DSH 包版本决定（本机 dsh 见 `package.json`）。

## 2. 实测证据
- `grep -rEoh "/api/[a-zA-Z0-9_./-]+" <dsh>/lib` → 仅命中 **`/api/remote.mux`**。
- `super(ctx, "…")` / `RemoteScope("…")` 字面量在 `lib` 内无命中 → namespace/method 名在构建产物中被压缩或运行期注册，无法从 bundle 静态枚举。

## 3. 未定项（需运行期或宿主侧）
- **namespace/method 全量清单**：需宿主运行期 registry（`ctx.remote.$mount` 后）或调用方包声明；静态不可得，本轮不臆造。
- **真实调用证明**：需 `http://127.0.0.1:3080/?token=…` 的 token；token 属凭据，按规则不读取凭据文件，需用户提供或由 App 侧已存 token 注入。
- 版本号取值：dsh `0.3.0-rc.4`（`@deepseek-ai/dsh/package.json`）。


## 5. 实测记录（2026-12-23，凭用户提供的本机 token）
- `GET /?token=***` → **303**，下发会话 cookie（`dsh-au`）；携 cookie `GET /` → **200**（前端 HTML）。
- 携 cookie `GET /api`、`/api/remote.mux`、`/api/sessions/list`、`POST /api` → **404 not found**（已过鉴权，属真实无此路由）。
- 携 cookie 对 `/api/remote.mux` 发 WebSocket 升级 → **`101 Switching Protocols`**，`Sec-WebSocket-Accept` 校验通过。
- 结论：本实例 **不存在** `POST /api/<namespace>/<method>` 的 HTTP RPC；dsh-api 唯一真实入口为 WS `/api/remote.mux`。
- 状态：**传输层已接通**（认证 + 握手成功）；**业务方法调用未通**（WS 帧协议/codec 未实现），不计「已接通」。

## 4. 与 AuraLink 现状的关系
- 现有 `adapters/auralink-host-adapter` 走 `/host-adapter/v1/*` 自有契约（v1.2，64 端点），**与 dsh-api 是两套接口面**；本文件仅冻结 dsh-api 侧，不动既有契约。
- 接入顺序（待批）：adapter 增加 `/api` 透传或按需投影 → DTO/parse → VM → UI；本轮仅完成契约冻结，未写代码。
