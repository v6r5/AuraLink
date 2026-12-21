# ADR-0002 客户端只经 `/host-adapter/v1` 访问宿主

- 状态：已采纳
- 日期：2026-12-21

## 决定

App 不直连 DSH 内部服务、不读插件私有存储；所有宿主数据走 `/host-adapter/v1`，请求固定带 `Authorization: Bearer <token>` 与 `X-Contract-Version: 1.0`。能力可用性以 `GET /meta` 的能力表为准，不硬编码 minor；缺失能力置灰并显示原因码。

响应按契约外壳解析：`hostId / schemaVersion / generatedAt / availability / data`；`availability.status=unavailable` 时 `data` 必须为 null；非 2xx 按 `error` 外壳解析 `code / message / retryable / details.reason`。

## 后果

- 客户端可连接本机或远程宿主，位置无关。
- 适配层未落地前只能用 `contract-v1` 的假宿主做联调。
- 配对码换 token 未在契约 v1 中定义，v0.1 手动填 token；契约新增端点后按 minor 流程接入。
