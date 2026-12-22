package dev.auralink.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** 一台宿主（本地沙箱 / 家里电脑 / 备用机）。token 目前明文存库，Keystore 迁移见 G-24、A8。 */
data class HostProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val token: String,
    val groupTag: String = "",
    val networkTag: String = "",
    val serverHostId: String = "",
    val lastStatus: String = STATUS_UNKNOWN,
    val lastSeenAt: Long? = null
) {
    companion object {
        const val STATUS_UNKNOWN = "unknown"
        const val STATUS_REACHABLE = "reachable"
        const val STATUS_UNREACHABLE = "unreachable"
    }
}

data class AuditEntry(
    val at: Long,
    val hostId: String,
    val kind: String,
    val detail: String,
    /** 本次操作关联的 X-Trace-Id（v0.9，旧记录为空）。 */
    val traceId: String = ""
)

/** 断网时的写操作待发队列；幂等键保证重放不会重复生效。 */
data class OutboxEntry(
    val id: Long,
    val createdAt: Long,
    val hostId: String,
    val method: String,
    val path: String,
    val idempotencyKey: String,
    val body: String,
    val attempts: Int,
    val lastError: String?
)

/**
 * 本地持久化（SQLite，不走 Room：离线构建新增注解处理器风险高）。
 * 只存「连接配置 / 审计 / 待发写操作」——业务数据一律来自宿主，不做副本（constitution §三）。
 */
class LocalDb(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE hosts (
                id TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                base_url TEXT NOT NULL,
                token TEXT NOT NULL,
                group_tag TEXT NOT NULL DEFAULT '',
                network_tag TEXT NOT NULL DEFAULT '',
                server_host_id TEXT NOT NULL DEFAULT '',
                active_line_id TEXT NOT NULL DEFAULT '',
                last_status TEXT NOT NULL DEFAULT 'unknown',
                last_seen_at INTEGER,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX idx_hosts_url ON hosts(base_url)")
        createHostLines(db)
        db.execSQL(
            """
            CREATE TABLE audit (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                at INTEGER NOT NULL,
                host_id TEXT NOT NULL,
                kind TEXT NOT NULL,
                detail TEXT NOT NULL DEFAULT '',
                trace_id TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_audit_at ON audit(at DESC)")
        db.execSQL("CREATE INDEX idx_audit_host ON audit(host_id, at DESC)")
        db.execSQL(
            """
            CREATE TABLE outbox (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created_at INTEGER NOT NULL,
                host_id TEXT NOT NULL,
                method TEXT NOT NULL,
                path TEXT NOT NULL,
                idempotency_key TEXT NOT NULL UNIQUE,
                body TEXT NOT NULL DEFAULT '{}',
                status TEXT NOT NULL DEFAULT 'pending',
                attempts INTEGER NOT NULL DEFAULT 0,
                last_error TEXT,
                next_attempt_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_outbox_ready ON outbox(status, next_attempt_at)")
        db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 → v2：审计表补 trace_id 列；已有审计记录保留（默认空串）。
        if (oldVersion < 2) {
            try {
                db.execSQL("ALTER TABLE audit ADD COLUMN trace_id TEXT NOT NULL DEFAULT ''")
            } catch (e: Exception) {
                // 结构异常时回退为重建（本地库只存可重建的辅助数据）。
                recreateAll(db)
                return
            }
        }
        // v2 → v3：主机拆成「主机 + 线路候选」（ADR-0007）。先 ALTER 再回填，
        // 任何一步失败才落到 recreateAll —— 正常升级绝不清库。
        if (oldVersion < 3) {
            try {
                db.execSQL("ALTER TABLE hosts ADD COLUMN active_line_id TEXT NOT NULL DEFAULT ''")
                createHostLines(db)
                backfillPrimaryLines(db)
                return
            } catch (e: Exception) {
                recreateAll(db)
                return
            }
        }
        recreateAll(db)
    }

    /** `host_lines` 建表（onCreate 与 v2→v3 迁移共用同一份 DDL）。 */
    private fun createHostLines(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE host_lines (
                id TEXT PRIMARY KEY NOT NULL,
                host_id TEXT NOT NULL,
                url TEXT NOT NULL,
                kind TEXT NOT NULL DEFAULT 'lan',
                label TEXT NOT NULL DEFAULT '',
                priority INTEGER NOT NULL DEFAULT 100,
                last_status TEXT NOT NULL DEFAULT 'unknown',
                last_reason TEXT NOT NULL DEFAULT '',
                last_ok_at INTEGER,
                last_try_at INTEGER,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX idx_host_lines_url ON host_lines(host_id, url)")
        db.execSQL("CREATE INDEX idx_host_lines_host ON host_lines(host_id, priority)")
    }

    /**
     * 把每条既有主机的 `base_url` 回填成一条首选线路（可重复执行：线路 id 由 hostId 决定，
     * 已存在则跳过）。历史远程明文 http 不删除，标 `invalid` 等用户改地址。
     */
    private fun backfillPrimaryLines(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        db.query("hosts", arrayOf("id", "base_url", "network_tag"), null, null, null, null, null).use { cursor ->
            while (cursor.moveToNext()) {
                val hostId = cursor.getString(0)
                val baseUrl = cursor.getString(1).orEmpty()
                val networkTag = cursor.getString(2).orEmpty()
                if (baseUrl.isBlank()) continue
                val invalid = HostLines.rejectsPlainRemoteHttp(baseUrl)
                val lineId = HostLines.primaryLineId(hostId)
                db.insertWithOnConflict(
                    "host_lines",
                    null,
                    ContentValues().apply {
                        put("id", lineId)
                        put("host_id", hostId)
                        put("url", baseUrl)
                        put("kind", HostLines.inferKind(baseUrl))
                        put("label", networkTag)
                        put("priority", 0)
                        put("last_status", if (invalid) HostLines.STATUS_INVALID else HostLines.STATUS_UNKNOWN)
                        put("last_reason", if (invalid) HostLines.REASON_PLAIN_REMOTE_HTTP else "")
                        put("created_at", now)
                    },
                    SQLiteDatabase.CONFLICT_IGNORE
                )
                db.execSQL(
                    "UPDATE hosts SET active_line_id = ? WHERE id = ? AND active_line_id = ''",
                    arrayOf(lineId, hostId)
                )
            }
        }
    }

    private fun recreateAll(db: SQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS host_lines")
        db.execSQL("DROP TABLE IF EXISTS outbox")
        db.execSQL("DROP TABLE IF EXISTS audit")
        db.execSQL("DROP TABLE IF EXISTS hosts")
        db.execSQL("DROP TABLE IF EXISTS meta")
        onCreate(db)
    }

    // ---------- hosts ----------

    fun hosts(): List<HostProfile> = readableDatabase.query(
        "hosts", null, null, null, null, null, "created_at ASC"
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.toHost())
        }
    }

    fun host(id: String): HostProfile? = readableDatabase.query(
        "hosts", null, "id = ?", arrayOf(id), null, null, null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toHost() else null }

    fun activeHost(): HostProfile? {
        val id = readableDatabase.query("meta", arrayOf("value"), "key = ?", arrayOf(KEY_ACTIVE_HOST), null, null, null)
            .use { if (it.moveToFirst()) it.getString(0) else null }
            ?: return null
        return host(id)
    }

    fun setActiveHost(id: String) {
        writableDatabase.insertWithOnConflict(
            "meta",
            null,
            ContentValues().apply {
                put("key", KEY_ACTIVE_HOST)
                put("value", id)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /** 以 base_url 为自然键：同一地址只保留一行（重新连接不产生重复主机）。 */
    fun upsertHost(profile: HostProfile): HostProfile {
        val existing = readableDatabase.query(
            "hosts", arrayOf("id", "active_line_id"), "base_url = ?", arrayOf(profile.baseUrl), null, null, null
        ).use {
            if (it.moveToFirst()) it.getString(0) to it.getString(1).orEmpty() else null
        }
        val id = existing?.first ?: profile.id
        // REPLACE 会先删后插：不显式带回 active_line_id 就会把「当前线路」清空。
        val activeLineId = existing?.second.orEmpty()
        val values = ContentValues().apply {
            put("id", id)
            put("name", profile.name)
            put("base_url", profile.baseUrl)
            put("token", profile.token)
            put("group_tag", profile.groupTag)
            put("network_tag", profile.networkTag)
            put("server_host_id", profile.serverHostId)
            put("active_line_id", activeLineId)
            put("last_status", profile.lastStatus)
            profile.lastSeenAt?.let { put("last_seen_at", it) }
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("hosts", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        return profile.copy(id = id)
    }

    /** 仅更新 token 列（Keystore 迁移/降级时使用，不触碰其它字段）。 */
    fun updateHostToken(id: String, token: String) {
        writableDatabase.update(
            "hosts",
            ContentValues().apply { put("token", token) },
            "id = ?",
            arrayOf(id)
        )
    }

    fun deleteHost(id: String) {
        writableDatabase.delete("host_lines", "host_id = ?", arrayOf(id))
        writableDatabase.delete("hosts", "id = ?", arrayOf(id))
        if (activeHost()?.id == id) {
            writableDatabase.delete("meta", "key = ?", arrayOf(KEY_ACTIVE_HOST))
        }
    }

    fun markSeen(id: String, status: String, at: Long = System.currentTimeMillis()) {
        writableDatabase.execSQL(
            "UPDATE hosts SET last_status = ?, last_seen_at = ? WHERE id = ?",
            arrayOf(status, at, id)
        )
    }

    // ---------- host_lines（一主机多线路候选，ADR-0007） ----------

    fun lines(hostId: String): List<HostLine> = readableDatabase.query(
        "host_lines", null, "host_id = ?", arrayOf(hostId), null, null, "priority ASC, created_at ASC"
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(cursor.toLine())
        }
    }

    fun line(id: String): HostLine? = readableDatabase.query(
        "host_lines", null, "id = ?", arrayOf(id), null, null, null
    ).use { cursor -> if (cursor.moveToFirst()) cursor.toLine() else null }

    /**
     * 新增或更新一条线路。
     *
     * `idx_host_lines_url(host_id, url)` 是唯一索引：同一主机重复添加同一地址会走 REPLACE，
     * 由 SQLite 去重，不会留下两行。
     */
    fun upsertLine(line: HostLine, at: Long = System.currentTimeMillis()): HostLine {
        writableDatabase.insertWithOnConflict(
            "host_lines",
            null,
            ContentValues().apply {
                put("id", line.id)
                put("host_id", line.hostId)
                put("url", line.url)
                put("kind", line.kind)
                put("label", line.label)
                put("priority", line.priority)
                put("last_status", line.lastStatus)
                put("last_reason", line.lastReason)
                line.lastOkAt?.let { put("last_ok_at", it) }
                line.lastTryAt?.let { put("last_try_at", it) }
                put("created_at", at)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
        return line
    }

    fun deleteLine(id: String) {
        writableDatabase.delete("host_lines", "id = ?", arrayOf(id))
    }

    fun setActiveLine(hostId: String, lineId: String) {
        writableDatabase.update(
            "hosts",
            ContentValues().apply { put("active_line_id", lineId) },
            "id = ?",
            arrayOf(hostId)
        )
    }

    /** 当前线路：指向的线路存在且属于该主机；否则退化为按 priority 的第一条。 */
    fun activeLine(hostId: String): HostLine? {
        val activeId = readableDatabase.query(
            "hosts", arrayOf("active_line_id"), "id = ?", arrayOf(hostId), null, null, null
        ).use { if (it.moveToFirst()) it.getString(0).orEmpty() else "" }
        return line(activeId)?.takeIf { it.hostId == hostId } ?: lines(hostId).firstOrNull()
    }

    /** 记录一次探测结果：状态/原因/尝试时间；成功时同时写入 last_ok_at。 */
    fun markLineProbe(
        lineId: String,
        status: String,
        reason: String = "",
        okAt: Long? = null,
        tryAt: Long = System.currentTimeMillis()
    ) {
        writableDatabase.update(
            "host_lines",
            ContentValues().apply {
                put("last_status", status)
                put("last_reason", reason)
                put("last_try_at", tryAt)
                okAt?.let { put("last_ok_at", it) }
            },
            "id = ?",
            arrayOf(lineId)
        )
    }

    // ---------- audit ----------

    fun appendAudit(
        hostId: String,
        kind: String,
        detail: String = "",
        at: Long = System.currentTimeMillis(),
        traceId: String = ""
    ) {
        writableDatabase.insert(
            "audit",
            null,
            ContentValues().apply {
                put("at", at)
                put("host_id", hostId)
                put("kind", kind)
                put("detail", detail)
                put("trace_id", traceId)
            }
        )
    }

    fun audit(limit: Int = 200, hostId: String? = null): List<AuditEntry> {
        val selection = if (hostId == null) null else "host_id = ?"
        val args = if (hostId == null) null else arrayOf(hostId)
        return readableDatabase.query(
            "audit",
            arrayOf("at", "host_id", "kind", "detail", "trace_id"),
            selection,
            args,
            null,
            null,
            "at DESC",
            limit.toString()
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        AuditEntry(
                            cursor.getLong(0),
                            cursor.getString(1),
                            cursor.getString(2),
                            cursor.getString(3),
                            cursor.getString(4).orEmpty()
                        )
                    )
                }
            }
        }
    }

    // ---------- outbox（断网写队列，G-42 的基础） ----------

    fun enqueue(
        hostId: String,
        method: String,
        path: String,
        idempotencyKey: String,
        body: String,
        at: Long = System.currentTimeMillis()
    ): Long = writableDatabase.insertWithOnConflict(
        "outbox",
        null,
        ContentValues().apply {
            put("created_at", at)
            put("host_id", hostId)
            put("method", method)
            put("path", path)
            put("idempotency_key", idempotencyKey)
            put("body", body)
            put("status", "pending")
            put("next_attempt_at", at)
        },
        SQLiteDatabase.CONFLICT_IGNORE
    )

    fun pendingOutbox(now: Long = System.currentTimeMillis(), limit: Int = 20): List<OutboxEntry> =
        readableDatabase.query(
            "outbox",
            arrayOf("id", "created_at", "host_id", "method", "path", "idempotency_key", "body", "attempts", "last_error"),
            "status = 'pending' AND next_attempt_at <= ?",
            arrayOf(now.toString()),
            null,
            null,
            "next_attempt_at ASC",
            limit.toString()
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        OutboxEntry(
                            id = cursor.getLong(0),
                            createdAt = cursor.getLong(1),
                            hostId = cursor.getString(2),
                            method = cursor.getString(3),
                            path = cursor.getString(4),
                            idempotencyKey = cursor.getString(5),
                            body = cursor.getString(6),
                            attempts = cursor.getInt(7),
                            lastError = cursor.getString(8)
                        )
                    )
                }
            }
        }

    fun pendingCount(): Int = readableDatabase.query(
        "outbox", arrayOf("COUNT(*)"), "status = 'pending'", null, null, null, null
    ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun markSent(id: Long) {
        writableDatabase.delete("outbox", "id = ?", arrayOf(id.toString()))
    }

    /** 指数退避：30s * 2^attempts，封顶 30 分钟。 */
    fun reschedule(id: Long, error: String, attempts: Int, now: Long = System.currentTimeMillis()) {
        val delayMs = minOf(30_000L * (1L shl minOf(attempts, 6)), 30 * 60_000L)
        writableDatabase.execSQL(
            "UPDATE outbox SET attempts = ?, last_error = ?, next_attempt_at = ? WHERE id = ?",
            arrayOf(attempts, error, now + delayMs, id)
        )
    }

    // ---------- 保留策略（OPEN-QUESTIONS Q13 默认值） ----------

    fun prune(now: Long = System.currentTimeMillis()) {
        writableDatabase.delete("audit", "at < ?", arrayOf((now - AUDIT_TTL_MS).toString()))
        writableDatabase.delete(
            "outbox",
            "created_at < ? AND status != 'pending'",
            arrayOf((now - OUTBOX_TTL_MS).toString())
        )
    }

    fun clearAll() {
        writableDatabase.delete("host_lines", null, null)
        writableDatabase.delete("outbox", null, null)
        writableDatabase.delete("audit", null, null)
        writableDatabase.delete("hosts", null, null)
        writableDatabase.delete("meta", null, null)
    }

    private fun android.database.Cursor.toHost() = HostProfile(
        id = getString(getColumnIndexOrThrow("id")),
        name = getString(getColumnIndexOrThrow("name")),
        baseUrl = getString(getColumnIndexOrThrow("base_url")),
        token = getString(getColumnIndexOrThrow("token")),
        groupTag = getString(getColumnIndexOrThrow("group_tag")),
        networkTag = getString(getColumnIndexOrThrow("network_tag")),
        serverHostId = getString(getColumnIndexOrThrow("server_host_id")),
        lastStatus = getString(getColumnIndexOrThrow("last_status")),
        lastSeenAt = getColumnIndexOrThrow("last_seen_at").let { if (isNull(it)) null else getLong(it) }
    )

    private fun android.database.Cursor.toLine() = HostLine(
        id = getString(getColumnIndexOrThrow("id")),
        hostId = getString(getColumnIndexOrThrow("host_id")),
        url = getString(getColumnIndexOrThrow("url")),
        kind = getString(getColumnIndexOrThrow("kind")),
        label = getString(getColumnIndexOrThrow("label")),
        priority = getInt(getColumnIndexOrThrow("priority")),
        lastStatus = getString(getColumnIndexOrThrow("last_status")),
        lastReason = getString(getColumnIndexOrThrow("last_reason")),
        lastOkAt = getColumnIndexOrThrow("last_ok_at").let { if (isNull(it)) null else getLong(it) },
        lastTryAt = getColumnIndexOrThrow("last_try_at").let { if (isNull(it)) null else getLong(it) }
    )

    private companion object {
        const val DB_NAME = "auralink.db"
        const val DB_VERSION = 3
        const val KEY_ACTIVE_HOST = "active_host_id"
        const val AUDIT_TTL_MS = 30L * 24 * 60 * 60 * 1000
        const val OUTBOX_TTL_MS = 7L * 24 * 60 * 60 * 1000
    }
}
