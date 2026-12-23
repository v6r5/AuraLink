# 增量提案：反馈附件字节上传（FB-007 内容通道）

> 状态：**待批（未实现，未改契约）**。现契约 `POST /feedback/{id}/attachments` 只收元数据 `{fileName,size,sha256}` 并返回 `attachmentId`，**不承载字节流**；App 已能选取文件、校验大小、计算 SHA-256，但内容无处可去。

## 缺口
- 用户选了附件，App 只能登记「有个 3MB 的 a.pdf（sha256=…）」，服务端拿不到内容。
- 无内容通道时不能宣称「附件已上传」。

## 方案 A（推荐）：两步上传
1. `POST /feedback/{id}/attachments`（现有）返回 `attachmentId` + 一次性 `uploadUrl`（相对路径，如 `/feedback/{id}/attachments/{aid}/content`）+ `expiresAt`。
2. `PUT {uploadUrl}`，`Content-Type: application/octet-stream`，头 `X-Content-SHA256`、`X-Idempotency-Key`；成功 204；`409` 表示哈希不符可重传。
3. `GET /feedback/{id}/attachments/{aid}` 返回 `{name,size,sha256,status}`，`status ∈ pending|stored|rejected`。

## 方案 B（备选）：multipart 单步
- `POST /feedback/{id}/attachments` 改 `multipart/form-data`（字段 `file` + `meta`）。缺点：破坏既有 JSON 契约（非纯加法），不推荐。

## 约束
- 上限沿用客户端 8 MiB；服务端须独立校验大小与 SHA-256，不信任客户端声明。
- 只做加法：方案 A 不改既有 JSON 请求/响应语义，仅新增字段与两个端点。
- 幂等：同 `X-Idempotency-Key` 重放返回同一 `attachmentId`/`status`。

## App 侧（获批后）
- 数据层：`uploadAttachmentContent(url, bytes, sha256, key)`；流式读入（已按 8 MiB 限）。
- VM：`uploadAttachment` 两阶段串联；失败分阶段报错（登记失败 / 内容失败）。
- UI：进度与状态（pending→stored）四态。

## 待批问题
- 采用方案 A 还是 B？（推荐 A）
- `uploadUrl` 有效期多久（建议 10 分钟）？单附件仍限 8 MiB 是否认可？
- 服务端是否需要在 `stored` 前做病毒/类型扫描（可先留 status=rejected 位）？

## 影响/回退
- 纯加法：新增 2 端点 + 3 个可选字段，版本 1.2→1.3；旧客户端不受影响。
- 回退：删除新增端点与字段即可，无数据迁移。
