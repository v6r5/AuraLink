package dev.auralink.data

import android.content.Context
import android.util.Log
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
        // 地址取「当前线路」：多线路候选下 hosts.base_url 只是首选线路快照（ADR-0007）。
        val line = db.activeLine(active.id)
        return SavedHost(
            url = line?.url ?: active.baseUrl,
            token = openStored(active.id, active.token),
            hostId = active.serverHostId.ifBlank { active.id },
            hostName = active.name
        )
    }

    /**
     * 保存/更新主机。
     *
     * [savedHostId] 已知时**按 id** 更新：多线路下「当前线路」的地址可能与 `hosts.base_url`
     * （首选线路快照）不同，若仍按 `base_url` 匹配会凭空多出一台主机。只有首次连接
     *（还不知道 hostId）才按地址做自然键去重。
     */
    fun save(
        url: String,
        token: String,
        hostId: String,
        hostName: String,
        savedHostId: String? = null
    ): HostProfile {
        migrateLegacy()
        val existing = (savedHostId?.let { db.host(it) }
            ?: db.hosts().firstOrNull { it.baseUrl == url })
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
        // 新主机自动补一条首选线路；已有多线路的主机保持不变（不覆盖用户手工排序）。
        ensurePrimaryLine(saved)
        db.setActiveHost(saved.id)
        // 返回内存态的明文 token，调用方不会拿到密文。
        return saved.copy(token = token)
    }

    // ---------- 线路候选（ADR-0007，一台主机 1..N 条地址） ----------

    /** 该主机保存的线路（按 priority 升序）；token 不在这里。 */
    fun lines(hostId: String): List<HostLine> = db.lines(hostId)

    fun line(lineId: String): HostLine? = db.line(lineId)

    fun activeLine(hostId: String): HostLine? = db.activeLine(hostId)

    /**
     * 新增/更新一条线路。地址先过 [HostUrl.check]：远程明文 http 一律拒绝（返回 null），
     * 调用方据此提示原因而不是写入脏地址。
     */
    fun saveLine(
        hostId: String,
        rawUrl: String,
        label: String = "",
        priority: Int = HostLines.PRIORITY_DEFAULT
    ): HostLine? {
        val ok = HostUrl.check(rawUrl) as? HostUrl.Check.Ok ?: return null
        val id = HostLines.lineId(hostId, ok.baseUrl)
        // 编辑已有线路（改标签/优先级）时保留探测历史，避免 REPLACE 把 last_ok_at 清空。
        val existing = db.line(id)
        val line = HostLine(
            id = id,
            hostId = hostId,
            url = ok.baseUrl,
            kind = HostLines.inferKind(ok.baseUrl),
            label = label.trim(),
            priority = priority,
            lastStatus = existing?.lastStatus ?: HostLines.STATUS_UNKNOWN,
            lastReason = existing?.lastReason.orEmpty(),
            lastOkAt = existing?.lastOkAt,
            lastTryAt = existing?.lastTryAt
        )
        return db.upsertLine(line)
    }

    fun removeLine(lineId: String) = db.deleteLine(lineId)

    fun activateLine(hostId: String, lineId: String) = db.setActiveLine(hostId, lineId)

    /** 记录一次探测结果；`ok` 时同时刷新 last_ok_at（供下次排序把最近可用的线路排前）。 */
    fun recordProbe(lineId: String, status: String, reason: String = "") {
        db.markLineProbe(lineId, status, reason, okAt = if (status == HostLines.STATUS_OK) System.currentTimeMillis() else null)
    }

    /**
     * 确保主机至少有一条线路（老数据迁移与新建主机共用）。
     * 已有多条线路时**不**改动顺序，只返回当前线路。
     */
    fun ensurePrimaryLine(host: HostProfile): HostLine? {
        if (db.lines(host.id).isNotEmpty()) return db.activeLine(host.id)
        if (host.baseUrl.isBlank()) return null
        val invalid = HostLines.rejectsPlainRemoteHttp(host.baseUrl)
        val line = HostLine(
            id = HostLines.primaryLineId(host.id),
            hostId = host.id,
            url = host.baseUrl,
            kind = HostLines.inferKind(host.baseUrl),
            label = host.networkTag,
            priority = 0,
            lastStatus = if (invalid) HostLines.STATUS_INVALID else HostLines.STATUS_UNKNOWN,
            lastReason = if (invalid) HostLines.REASON_PLAIN_REMOTE_HTTP else ""
        )
        db.upsertLine(line)
        db.setActiveLine(host.id, line.id)
        return line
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
            val attempt = runCatching { vault.seal(token) }
            val sealed = attempt.getOrNull()
            if (sealed != null) {
                memoryTokens.remove(hostId)
                return sealed
            }
            // 加密失败也要留证据：否则只剩「安全存储不可用」而无法定位（Z-06）。
            val e = attempt.exceptionOrNull()
            Log.w(TAG, "vault.seal 失败：" + (e?.javaClass?.simpleName ?: "unknown") + ": " + (e?.message ?: ""))
        }
        tokenStorageDegraded = true
        memoryTokens[hostId] = token
        return ""
    }

    /** 读取 token：密文解密；空串回退内存；旧版明文迁移为密文（失败则降级内存并清盘）。 */
    private fun openStored(hostId: String, stored: String): String {
        if (stored.isBlank()) return memoryTokens[hostId].orEmpty()
        if (TokenCipher.isSealed(stored)) {
            val attempt = runCatching { vault.open(stored) }
            val opened = attempt.getOrNull()
            if (opened != null) return opened
            val e = attempt.exceptionOrNull()
            Log.w(TAG, "vault.open 失败：" + (e?.javaClass?.simpleName ?: "unknown") + ": " + (e?.message ?: ""))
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
        ensurePrimaryLine(saved)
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
        const val TAG = "HostStore"
        const val LEGACY_PREFS = "host_connection"
        const val KEY_URL = "url"
        const val KEY_TOKEN = "token"
        const val KEY_HOST_ID = "host_id"
        const val KEY_HOST_NAME = "host_name"
    }
}
