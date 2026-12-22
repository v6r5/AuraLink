package dev.auralink.data

import android.content.Context
import java.util.UUID

/**
 * 连接配置持久化：SQLite `hosts` 表（多主机）+ 旧版 SharedPreferences 迁移。
 *
 * - `load()` / `save()` 保留原有单主机语义（作用于「当前主机」），避免上层大改。
 * - 新增 `hosts()` / `activate()` / `markSeen()` / `audit()` 供多主机与审计使用（v0.4，G-20/G-25）。
 * - token 仍明文入库；Keystore 迁移见 G-24 / A8 / O3。
 */
class HostStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
    private val db = LocalDb(appContext)

    data class SavedHost(
        val url: String,
        val token: String,
        val hostId: String,
        val hostName: String
    )

    fun load(): SavedHost? {
        migrateLegacy()
        val active = db.activeHost() ?: return null
        return SavedHost(
            url = active.baseUrl,
            token = active.token,
            hostId = active.serverHostId.ifBlank { active.id },
            hostName = active.name
        )
    }

    fun save(url: String, token: String, hostId: String, hostName: String): HostProfile {
        migrateLegacy()
        val existing = db.hosts().firstOrNull { it.baseUrl == url }
        val profile = HostProfile(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = hostName.ifBlank { existing?.name ?: url },
            baseUrl = url,
            token = token,
            groupTag = existing?.groupTag.orEmpty(),
            networkTag = existing?.networkTag.orEmpty(),
            serverHostId = hostId,
            lastStatus = existing?.lastStatus ?: HostProfile.STATUS_UNKNOWN,
            lastSeenAt = existing?.lastSeenAt
        )
        val saved = db.upsertHost(profile)
        db.setActiveHost(saved.id)
        return saved
    }

    // ---------- 多主机（v0.4） ----------

    fun hosts(): List<HostProfile> {
        migrateLegacy()
        return db.hosts()
    }

    fun active(): HostProfile? {
        migrateLegacy()
        return db.activeHost()
    }

    fun activate(id: String) = db.setActiveHost(id)

    fun remove(id: String) = db.deleteHost(id)

    fun markSeen(status: String, hostId: String? = null) {
        val target = hostId ?: db.activeHost()?.id ?: return
        db.markSeen(target, status)
    }

    fun audit(kind: String, detail: String = "", hostId: String? = null, traceId: String = "") {
        val target = hostId ?: db.activeHost()?.id ?: "-"
        db.appendAudit(target, kind, detail, traceId = traceId)
    }

    fun auditEntries(limit: Int = 100, hostId: String? = null) = db.audit(limit, hostId)

    // ---------- 待发写队列（G-42 基础） ----------

    fun enqueueWrite(
        method: String,
        path: String,
        idempotencyKey: String,
        body: String,
        hostId: String? = null
    ): Long {
        val target = hostId ?: db.activeHost()?.id ?: "-"
        return db.enqueue(target, method, path, idempotencyKey, body)
    }

    fun pendingWrites() = db.pendingOutbox()

    fun pendingCount(): Int = db.pendingCount()

    fun markWriteSent(id: Long) = db.markSent(id)

    fun rescheduleWrite(id: Long, error: String, attempts: Int) = db.reschedule(id, error, attempts)

    fun prune() = db.prune()

    fun clear() {
        db.clearAll()
        prefs.edit().clear().apply()
    }

    /** 旧版只存一组 url/token：首次启动且库里没有主机时迁移成一条 host。 */
    private fun migrateLegacy() {
        if (db.hosts().isNotEmpty()) return
        val url = prefs.getString(KEY_URL, null)?.trim().orEmpty()
        val token = prefs.getString(KEY_TOKEN, null)?.trim().orEmpty()
        if (url.isEmpty() || token.isEmpty()) return
        val profile = HostProfile(
            id = UUID.randomUUID().toString(),
            name = prefs.getString(KEY_HOST_NAME, null)?.trim().takeUnless { it.isNullOrEmpty() } ?: url,
            baseUrl = url,
            token = token,
            serverHostId = prefs.getString(KEY_HOST_ID, null).orEmpty()
        )
        val saved = db.upsertHost(profile)
        db.setActiveHost(saved.id)
    }

    private companion object {
        const val LEGACY_PREFS = "host_connection"
        const val KEY_URL = "url"
        const val KEY_TOKEN = "token"
        const val KEY_HOST_ID = "host_id"
        const val KEY_HOST_NAME = "host_name"
    }
}
