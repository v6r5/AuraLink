# 数据模型与 Schema

> 2026-12-21 · 对应实现：`app/src/main/java/dev/auralink/data/LocalDb.kt`、`HostStore.kt`
> 铁律：**App 不保存业务数据副本**（任务、消息、记忆、情绪全部实时来自宿主）。本地库只存三类"客户端自己的东西"：连接配置、审计事件、断网待发队列。

## 1. 为什么用 SQLite 而不是 Room

| 方案 | 结论 | 理由 |
| --- | --- | --- |
| **`SQLiteOpenHelper`（当前）** | ✅ 采用 | 零新增构建依赖；本机 arm64 离线构建已验证；三张表 + 一个事务够用 |
| Room | ❌ 未采用 | 需要注解处理器（KSP/KAPT）与新 Maven 依赖，离线环境风险高；收益（编译期校验）在 4 张表规模上不划算 |
| DataStore | ❌ 未采用 | 适合键值偏好，不适合"按 hostId + 时间范围查审计"这类查询 |

## 2. 实体关系

```
hosts 1───* audit      （一台宿主的多条操作留痕）
hosts 1───* outbox     （断网时针对该宿主的待发写请求）
meta   1───1 hosts     （key=active_host_id，记录当前选中哪台）
```

## 3. 表结构（DDL，`DB_VERSION = 1`）

### 3.1 `hosts`

```sql
CREATE TABLE hosts (
    id             TEXT PRIMARY KEY NOT NULL,   -- 本地 UUID
    name           TEXT NOT NULL,               -- 展示名（默认取宿主 hostName）
    base_url       TEXT NOT NULL,               -- 规范化后的地址（本机回环或 https）
    token          TEXT NOT NULL,               -- 设备 token（明文；Keystore 迁移见 G-24）
    group_tag      TEXT NOT NULL DEFAULT '',    -- 分组：local / home / office / backup
    network_tag    TEXT NOT NULL DEFAULT '',    -- 网络标签：lan / tailscale / public
    server_host_id TEXT NOT NULL DEFAULT '',    -- 宿主 /meta 返回的 hostId
    last_status    TEXT NOT NULL DEFAULT 'unknown', -- unknown|reachable|unreachable
    last_seen_at   INTEGER,                     -- 最近一次成功连接（epoch ms）
    created_at     INTEGER NOT NULL
);
CREATE UNIQUE INDEX idx_hosts_url ON hosts(base_url);  -- 同一地址只留一行，重连不重复
```

### 3.2 `audit`

```sql
CREATE TABLE audit (
    id      INTEGER PRIMARY KEY AUTOINCREMENT,
    at      INTEGER NOT NULL,          -- epoch ms
    host_id TEXT NOT NULL,             -- '-' 表示无当前主机的本地事件
    kind    TEXT NOT NULL,             -- connect / connect_failed / dispatch / task_action / approval_decision
    detail  TEXT NOT NULL DEFAULT ''   -- 不含 token、不含提示词全文（截断 200 字）
);
CREATE INDEX idx_audit_at   ON audit(at DESC);
CREATE INDEX idx_audit_host ON audit(host_id, at DESC);
```

### 3.3 `outbox`（断网写队列，G-42 的基础设施）

```sql
CREATE TABLE outbox (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at      INTEGER NOT NULL,
    host_id         TEXT NOT NULL,
    method          TEXT NOT NULL,             -- 目前只会有 POST
    path            TEXT NOT NULL,             -- /dispatch、/tasks/{id}/actions、/approvals/{id}/decision
    idempotency_key TEXT NOT NULL UNIQUE,      -- 重放不会重复生效；同键异体服务端会 409
    body            TEXT NOT NULL DEFAULT '{}',
    status          TEXT NOT NULL DEFAULT 'pending',  -- pending（仅 pending 会被重试）
    attempts        INTEGER NOT NULL DEFAULT 0,
    last_error      TEXT,
    next_attempt_at INTEGER NOT NULL DEFAULT 0 -- 指数退避：30s * 2^n，封顶 30 分钟
);
CREATE INDEX idx_outbox_ready ON outbox(status, next_attempt_at);
```

### 3.4 `meta`

```sql
CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL);
-- 唯一使用的键：active_host_id
```

## 4. 保留策略（OPEN-QUESTIONS Q13 默认值）

| 数据 | 保留 | 实现 |
| --- | --- | --- |
| `audit` | 30 天 | `prune()`：`DELETE FROM audit WHERE at < now-30d` |
| `outbox` 已完成/已失败 | 7 天 | 只删 `status != 'pending'` 的旧行；**pending 永不自动删** |
| `hosts` | 永久 | 仅用户手动删除 |

## 5. 迁移

| 场景 | 处理 |
| --- | --- |
| v0.1–v0.3 只有 `SharedPreferences("host_connection")` | `HostStore.migrateLegacy()`：库为空且 prefs 有 `url`+`token` 时，插入一条 host 并设为 active；随后清除/忽略 prefs 旧键 |
| 表结构变更 | `DB_VERSION++`，`onUpgrade` 直接重建三表（本地数据可重建：连接可从 prefs/用户重填，审计与待发队列是辅助数据） |
| 卸载/清数据 | 库随 App 私有目录删除；`/sdcard/dsh` 的工作区不受影响 |

## 6. 契约侧模型（只读，不落库）

| 契约模型 | App 类型 | 说明 |
| --- | --- | --- |
| `TaskSummary` | `TaskSummary` | `id=会话 id`，`version` 目前宿主不返回 → 写操作 `expectedVersion=0` |
| `TaskDetail` | `TaskDetail` | `overview + messages/subtasks/outputs`，每块带 `availability` 与原因码 |
| `Availability` | `Availability` | `status=ready|partial|unavailable` + `reasons` |
| 写回执 | `DispatchResult` / `TaskActionResult` / `ApprovalResult` | 只用于展示与刷新，不持久化 |

## 7. 待发队列的语义（不许自欺）

1. 入队成功 ≠ 已生效。UI 必须显示"**待发送/未确认**"，禁止显示成功。
2. 只有拿到宿主 2xx 回执才 `markSent`。
3. 重放复用同一 `idempotency_key`；宿主 24h 窗口内同键同体返回首次响应。
4. 版本冲突（409 `VERSION_CONFLICT`）不重试——清版本、提示刷新，由人决定。
5. 能力不可用（503）不重试——置灰并显示原因码。

## 8. 对应缺口

| 缺口 | 本文相关部分 |
| --- | --- |
| G-20 多主机分组与切换 | `hosts` 表 + `meta.active_host_id` |
| G-25 本地审计 | `audit` 表 |
| G-42 离线写队列 | `outbox` 表 + 退避策略 |
| G-24 密钥进 Keystore | `hosts.token` 字段将来只存 Keystore 别名 |
