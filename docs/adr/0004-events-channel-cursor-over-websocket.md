# ADR 0004 — 事件通道选游标 `GET /events`，不引入 WebSocket

> 2026-12-21 · 状态：已决定（仅对契约 v1 生效）

## 背景

项目级方案文档（MASTER-PLAN 口径）在 v0.3 里程碑里写了「WebSocket 事件订阅：接收任务变更实时刷新 UI」。而冻结的契约 v1 里 `events` 能力的定义是：

- 端点 `GET /host-adapter/v1/events?cursor=&limit=`
- 响应 `data{events:[{id,type,at,payload}], nextCursor, gap}`
- 降级条款：「不可用：503；**APP 保留刷新入口且不做周期轮询**」「游标断档：`gap=true`，APP 全量重取，不当作无事件」

两者互斥：契约没有 `Upgrade: websocket`、没有长连接帧格式、没有鉴权握手定义。

## 决定

1. **v1 不引入 WebSocket**。事件走契约已定义的游标 `GET /events`，配合显式刷新与「重连后全量重取 + 拉一次增量」的补偿。
2. 需要「准实时」时，用**前台单次拉取**（页面可见时拉一次增量）而非后台周期轮询，避免耗电与契约冲突。
3. 若将来确实要 WebSocket，必须先走契约 **minor** 增补（握手、鉴权、帧格式、断线游标语义），并新增 ADR 取代本条。

## 依据

- 契约是唯一事实源（constitution §三）；App 不得自造未定义通道。
- 手机端长连接在 Android 省电策略下存活率低（见 `DEPLOYMENT-GUIDE.md` §5），游标拉取更可控。
- `gap=true` 的语义已经覆盖断档：不需要长连接也能保证不丢事件。

## 后果

- v0.3 交付里**不含**「实时推送」；UI 上以「刷新 + 打开页面时拉取」满足，验收表述需相应调整。
- 用户方案文档中「WebSocket 事件订阅」条目需改写为「游标事件拉取」；如坚持 WebSocket，走契约 minor。

## 失效条件

契约 min 版本提供长连接事件通道，且用户明确要求准实时推送。
