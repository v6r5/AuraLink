# DSH 宿主适配层（v0.1）

为 **AuraLink** 客户端提供 `/host-adapter/v1` 接口。契约真源见仓库 `contract-v1/host-adapter-contract.v1.json`。

## 当前实现

- `GET /meta`：返回 hostId、hostKind、hostName、dshVersion、adapterVersion、contract 与能力表。
- `GET /health`：返回 status 与 dependencies。
- `GET /tasks`：把 DSH 会话（`ctx.sessionQuery.listSessions`）映射为任务列表；支持 `limit` / `cursor=offset:<n>` / `status` / `projectId`。
- `GET /tasks/{id}`：overview + messages（来自会话 surface 的 user/assistant 文本）；subtasks、outputs 标 `unavailable/UNSUPPORTED`。
- 其余契约端点（含 `/inbox`）：已鉴权、已识别时返回 `503 CAPABILITY_UNAVAILABLE`（`details.reason = UNSUPPORTED`），不伪造空数据。
- 鉴权：`Authorization: Bearer <token>`，token 来自插件配置 `tokens: [{ token, scope: "read" | "write" }]` 或环境变量 `DSH_HOST_ADAPTER_TOKEN` / `DSH_HOST_ADAPTER_SCOPE`。
- 版本：请求必须带 `X-Contract-Version`，主版本需为 `1`。
- 依赖：`webServer` 与 `sessionQuery` 两个 Host 服务（`inject`）。

## 配置

在插件配置里（或 `cordis.patch.yml` 的 `config`）填：

```yaml
hostId: dsh-local
hostName: 我的手机 DSH
hostKind: phone
tokens:
  - token: "<至少 8 位、建议 32 位随机串>"
    scope: read
```

## 限制

- 不写业务数据、不做配对码流程；`tasks` 在 sessionQuery 可用时标记为 ready（只读），`inbox`/审批/记忆/vibecoding 等仍为 `unavailable`（`UNSUPPORTED`）。
- 任务映射是「会话 → 任务」；`status` 表示 live/persisted，不是业务状态。
- token 明文保存在 DSH 配置里；不写日志、不回显。
- 客户端远程连接时必须使用 https（D2）；本机回环可用 http。
