package dev.auralink.data

import java.net.URI
import java.security.MessageDigest

/**
 * 一条线路（一台主机的一个可达地址）。
 *
 * 与 [HostProfile] 的关系：一台主机（`hosts` 行）持有 **1..N 条** 线路候选（`host_lines` 行），
 * 同一时刻只有一条「当前线路」在跑（ADR-0007）。token 不在这张表：token 与主机绑定，
 * 同一主机的所有线路共用一枚，避免「换线路就得换凭据」。
 *
 * 这里只放纯数据与纯函数，便于 JVM 单测；持久化在 [LocalDb]，连接与探测在 ViewModel 层。
 */
data class HostLine(
    val id: String,
    val hostId: String,
    val url: String,
    val kind: String = HostLines.KIND_LAN,
    val label: String = "",
    val priority: Int = HostLines.PRIORITY_DEFAULT,
    val lastStatus: String = HostLines.STATUS_UNKNOWN,
    val lastReason: String = "",
    val lastOkAt: Long? = null,
    val lastTryAt: Long? = null
)

/**
 * 线路类型、状态、原因码与排序规则（同一份口径供 DB、Store、ViewModel、测试共用）。
 *
 * 边界（ADR-0007 / UI-REDESIGN-SHELL §23）：
 * - 线路只在**同一 hostId 内**回退，永不跨主机兜底；
 * - `loopback` 是唯一允许明文 http 的类型；远程明文 http 视为 `invalid`，不参与探测；
 * - 线路不改变主机身份：探测结果的 `/meta.hostId` 必须与主机已记录的 `serverHostId` 一致。
 */
object HostLines {

    /** 本机回环（http 或 https 均可）。 */
    const val KIND_LOOPBACK = "loopback"

    /** 局域网/内网地址（必须 https）。 */
    const val KIND_LAN = "lan"

    /** 隧道域名（Tailscale / Cloudflare / ngrok / frp 等，必须 https）。 */
    const val KIND_TUNNEL = "tunnel"

    /** 公网直连地址（必须 https）。 */
    const val KIND_DIRECT = "direct"

    /** 预留：SSH 本地端口转发后得到的 `http://127.0.0.1:<port>`（本轮不实现）。 */
    const val KIND_SSH = "ssh"

    const val STATUS_UNKNOWN = "unknown"
    const val STATUS_OK = "ok"
    const val STATUS_UNREACHABLE = "unreachable"
    const val STATUS_NOT_ADAPTER = "not_adapter"
    const val STATUS_UNAUTHORIZED = "unauthorized"
    const val STATUS_HOST_MISMATCH = "host_mismatch"

    /** 历史脏数据：远程明文 http（HostUrl 会拒绝），不参与探测，等待用户改地址。 */
    const val STATUS_INVALID = "invalid"

    const val REASON_PLAIN_REMOTE_HTTP = "远程主机必须使用 https（D2/A7）"

    const val PRIORITY_DEFAULT = 100

    /** 失败线路的冷却期：避免每次刷新都全量重试（ADR-0007 §风险）。 */
    const val FAIL_COOLDOWN_MS = 60_000L

    /** 首选线路（老数据回填用）的固定 id，保证回填可重复执行而不产生重复行。 */
    fun primaryLineId(hostId: String): String = "line-primary-$hostId"

    /** 同一主机同一地址的稳定线路 id：重复添加同一地址得到同一行。 */
    fun lineId(hostId: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$hostId|$url".toByteArray())
        return "line-" + digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    /** 校验并归一化用户输入的线路地址；不合法返回 null（远程明文 http 一律拒绝）。 */
    fun normalize(raw: String): String? = when (val check = HostUrl.check(raw)) {
        is HostUrl.Check.Ok -> check.baseUrl
        is HostUrl.Check.Rejected -> null
    }

    /** 远程明文 http：老数据可能存着这种地址，标 `invalid` 而不是静默删除。 */
    fun rejectsPlainRemoteHttp(url: String): Boolean {
        val parsed = runCatching { URI(url) }.getOrNull() ?: return false
        if (!parsed.scheme.equals("http", ignoreCase = true)) return false
        return !HostUrl.isLoopback(parsed.host?.lowercase().orEmpty())
    }

    /** 由地址推断线路类型（只影响排序与徽标，不改变 HostUrl 规则）。 */
    fun inferKind(url: String): String {
        val parsed = runCatching { URI(url) }.getOrNull() ?: return KIND_DIRECT
        val host = parsed.host?.lowercase().orEmpty()
        if (host.isNotEmpty() && HostUrl.isLoopback(host)) return KIND_LOOPBACK
        if (isPrivateAddress(host) || isTailscaleCgnat(host)) {
            return if (isTailscaleCgnat(host)) KIND_TUNNEL else KIND_LAN
        }
        if (looksLikeTunnel(host)) return KIND_TUNNEL
        return KIND_DIRECT
    }

    /** 是否参与探测：`invalid` 永不探测（地址本身违反边界）。 */
    fun probeEligible(line: HostLine): Boolean = line.lastStatus != STATUS_INVALID

    /**
     * 探测顺序：`priority` 升序 → 最近成功者优先 → 最久未尝试者优先。
     * `invalid` 线路被排除；冷却中的线路排到最后（手动重试仍可点到）。
     */
    fun orderForProbe(lines: List<HostLine>, now: Long = 0L): List<HostLine> {
        val eligible = lines.filter(::probeEligible)
        val ordered = eligible.sortedWith(
            compareBy<HostLine> { it.priority }
                .thenByDescending { it.lastOkAt ?: -1L }
                .thenBy { it.lastTryAt ?: 0L }
        )
        val cooling = ordered.filter { isCoolingDown(it, now) }
        val ready = ordered.filterNot { isCoolingDown(it, now) }
        return ready + cooling
    }

    /** 冷却中：最近一次失败且未到冷却结束时间。 */
    fun isCoolingDown(line: HostLine, now: Long): Boolean {
        if (line.lastStatus == STATUS_OK || line.lastStatus == STATUS_UNKNOWN) return false
        val tried = line.lastTryAt ?: return false
        return now > 0 && now - tried < FAIL_COOLDOWN_MS
    }

    /**
     * 下一批候选：跳过已试过的 id；若全部在冷却中则退化为按序返回（用户手点重试仍要能试）。
     */
    fun candidates(
        lines: List<HostLine>,
        triedIds: Set<String> = emptySet(),
        now: Long = 0L
    ): List<HostLine> {
        val ordered = orderForProbe(lines, now)
        val untried = ordered.filterNot { it.id in triedIds }
        return untried.ifEmpty { ordered }
    }

    /** 探测结果 → 线路状态；未知 HTTP 码按不可达处理（不猜测）。 */
    fun statusOfProbe(httpCode: Int?, errorCode: String?): String = when {
        // 明确的业务判定优先于 HTTP 码：host_mismatch 是 200 + 内容不符，不能被判成 ok。
        errorCode == "NOT_ADAPTER" -> STATUS_NOT_ADAPTER
        errorCode == "HOST_MISMATCH" -> STATUS_HOST_MISMATCH
        httpCode == 200 -> STATUS_OK
        httpCode == 401 -> STATUS_UNAUTHORIZED
        httpCode == 403 -> STATUS_UNAUTHORIZED
        httpCode == null -> STATUS_UNREACHABLE
        else -> STATUS_UNREACHABLE
    }

    /** 线路状态是否需要在 UI 上给出原因（`ok`/`unknown` 不需要）。 */
    fun needsReason(status: String): Boolean =
        status != STATUS_OK && status != STATUS_UNKNOWN

    private fun isPrivateAddress(host: String): Boolean {
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".local")) return true
        val parts = host.split('.')
        if (parts.size == 4) {
            val a = parts[0].toIntOrNull()
            val b = parts[1].toIntOrNull()
            if (a != null && b != null && parts[2].toIntOrNull() != null && parts[3].toIntOrNull() != null) {
                return when {
                    a == 10 -> true
                    a == 192 && b == 168 -> true
                    a == 172 && b in 16..31 -> true
                    a == 169 && b == 254 -> true
                    else -> false
                }
            }
        }
        val v6 = host.removePrefix("[").removeSuffix("]")
        return v6.startsWith("fd") || v6.startsWith("fe8") || v6.startsWith("fe9") ||
            v6.startsWith("fea") || v6.startsWith("feb")
    }

    /** Tailscale 使用 CGNAT 段 100.64.0.0/10，按隧道归类（不是私网，但同样不是公网直连）。 */
    private fun isTailscaleCgnat(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val a = parts[0].toIntOrNull() ?: return false
        val b = parts[1].toIntOrNull() ?: return false
        return a == 100 && b in 64..127
    }

    private fun looksLikeTunnel(host: String): Boolean {
        if (host.isEmpty()) return false
        val hints = listOf("ts.net", "tailscale", "trycloudflare", "cfargotunnel", "ngrok", "frp", "tunnel")
        return hints.any { host.contains(it) }
    }
}
