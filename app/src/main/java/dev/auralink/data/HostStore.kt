package dev.auralink.data

import android.content.Context
import java.util.UUID

/**
 * 连接配置持久化：SQLite `hosts` 表（多主机）+ 旧版 SharedPreferences 迁移。
 *
 * - v0.10 起 token 使用 Keystore（`TokenVault`）AES-256-GCM 加密后入库，格式 `enc:v1:...`；
 * - 旧版明文 token（SQLite 或 SharedPreferences）在首次读取时自动迁移为密文，迁移后清除旧明文；
 * - Keystore 不可用（异常设备/模拟器）时降级为内存态：磁盘不写明文，[tokenStorageDegraded] 置位供 UI 提示，
 *   重启后需要重新输入 token。
 */
class HostStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
    private val db = LocalDb(appContext)
    private val vault = TokenVault(appContext)
    private val memoryTokens = mutableMapOf<String, String>()

    /** true 表示 token 只能保存在内存中（Keystore 不可用或加解密失败），重启后失效。 */
    @Volatile
    var tokenStorageDegraded: Boolean = !vault.available
        private set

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
            token = openStored(active.id, active.token),
            hostId = active.serverHostId.ifBlank { active.id },
            hostName = active.name
        )
    }

    fun save(url: String, token: String, hostId: String, hostName: String): HostProfile {
        migrateLegacy()
        val existing = db.hosts().firstOrNull { it.baseUrl == url }
        val id = existing?.id ?: UUID.randomUUID().toString()
        val profile = HostProfile(
            id = id,
            name = hostName.ifBlank { existing?.name ?: url },
            baseUrl = url,
            token = sealForStorage(id, token),
            groupTag = existing?.groupTag.orEmpty(),
            networkTag = existing?.networkTag.orEmpty(),
            serverHostId = hostId,
            lastStatus = existing?.lastStatus ?: HostProfile.STATUS_UNKNOWN,
            lastSeenAt = existing?.lastSeenAt
        )
        val saved = db.upsertHost(profile)
        db.setActiveHost(saved.id)
        // 返回内存态的明文 token，调用方不会拿到密文。
        return saved.copy(token = token)
    }

    // ---------- 多主机（v0.4） ----------

    fun hosts(): List<HostProfile> {
        migrateLegacy()
        return db.hosts().map { it.copy(token = openStored(it.id, it.token)) }
    }

    fun active(): HostProfile? {
        migrateLegacy()
        val host = db.activeHost() ?: return null
        return host.copy(token = openStored(host.id, host.token))
    }

    fun activate(id: String) = db.setActiveHost(id)

    fun remove(id: String) {
        memoryTokens.remove(id)
        db.deleteHost(id)
    }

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
        memoryTokens.clear()
        db.clearAll()
        prefs.edit().clear().apply()
    }

    // ---------- token 加密/迁移 ----------

    /** 加密后返回入库值；Keystore 不可用/失败时只留内存并返回空串（磁盘不出现明文）。 */
    private fun sealForStorage(hostId: String, token: String): String {
        if (token.isBlank()) return ""
        if (vault.available) {
            val sealed = runCatching { vault.seal(token) }.getOrNull()
            if (sealed != null) {
                memoryTokens.remove(hostId)
                return sealed
            }
        }
        tokenStorageDegraded = true
        memoryTokens[hostId] = token
        return ""
    }

    /** 读取 token：密文解密；空串回退内存；旧版明文迁移为密文（失败则降级内存并清盘）。 */
    private fun openStored(hostId: String, stored: String): String {
        if (stored.isBlank()) return memoryTokens[hostId].orEmpty()
        if (TokenCipher.isSealed(stored)) {
            val opened = runCatching { vault.open(stored) }.getOrNull()
            if (opened != null) return opened
            tokenStorageDegraded = true
            return ""
        }
        // 旧版明文：尝试加密迁移。
        if (vault.available) {
            val sealed = runCatching { vault.seal(stored) }.getOrNull()
            if (sealed != null) {
                db.updateHostToken(hostId, sealed)
                return stored
            }
        }
        tokenStorageDegraded = true
        memoryTokens[hostId] = stored
        runCatching { db.updateHostToken(hostId, "") }
        return stored
    }

    /**
     * 旧版只存一组 url/token：首次启动且库里没有主机时迁移成一条 host。
     * 迁移后清除 SharedPreferences 中的明文 token；库里已有主机时只做明文 token 的加密迁移。
     */
    private fun migrateLegacy() {
        if (db.hosts().isNotEmpty()) {
            migratePlaintextTokens()
            return
        }
        val url = prefs.getString(KEY_URL, null)?.trim().orEmpty()
        val token = prefs.getString(KEY_TOKEN, null)?.trim().orEmpty()
        if (url.isEmpty() || token.isEmpty()) return
        val profile = HostProfile(
            id = UUID.randomUUID().toString(),
            name = prefs.getString(KEY_HOST_NAME, null)?.trim().takeUnless { it.isNullOrEmpty() } ?: url,
            baseUrl = url,
            token = "",
            serverHostId = prefs.getString(KEY_HOST_ID, null).orEmpty()
        )
        val saved = db.upsertHost(profile)
        val stored = sealForStorage(saved.id, token)
        if (stored.isNotEmpty()) db.updateHostToken(saved.id, stored)
        db.setActiveHost(saved.id)
        // 明文 token 已迁移（或降级为内存态），从旧偏好中移除。
        prefs.edit().remove(KEY_TOKEN).apply()
    }

    private fun migratePlaintextTokens() {
        db.hosts().forEach { host ->
            if (host.token.isNotBlank() && !TokenCipher.isSealed(host.token)) {
                val stored = sealForStorage(host.id, host.token)
                db.updateHostToken(host.id, stored)
            }
        }
    }

    private companion object {
        const val LEGACY_PREFS = "host_connection"
        const val KEY_URL = "url"
        const val KEY_TOKEN = "token"
        const val KEY_HOST_ID = "host_id"
        const val KEY_HOST_NAME = "host_name"
    }
}
