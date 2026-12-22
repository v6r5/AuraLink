package dev.auralink.data

/**
 * 一次线路探测的结果 —— 只由真实请求/响应产生，不在 App 侧猜测。
 *
 * `status` 取值见 [HostLines]（ok / unreachable / not_adapter / unauthorized / host_mismatch）。
 * `lineId` 为 null 表示这是一次「手动填地址」的单次连接（尚未落库为线路）。
 */
data class LineProbe(
    val lineId: String?,
    val url: String,
    val status: String,
    val reason: String
) {
    val ok: Boolean get() = status == HostLines.STATUS_OK
}

/** 探测判定：线路状态 + 给用户看的原因。 */
data class ProbeVerdict(val status: String, val reason: String)

/**
 * 多线路探测的纯逻辑（ADR-0007 / SPEC-v0.11.1 FR-6）：
 * 把 `/meta` 的失败映射成线路状态，判断主机身份是否相符，并生成断连卡片文案。
 *
 * 这里不碰网络也不碰 SQLite，便于 JVM 单测（真机路径由 ViewModel 覆盖）。
 */
object HostProbe {

    /**
     * 主机身份校验：已记录过 `serverHostId` 时必须与本次 `/meta.hostId` 一致。
     * 首次连接（期望为空）不做校验，由 [`HostStore.save`] 写入新身份。
     */
    fun hostMismatch(expectedHostId: String, actualHostId: String): Boolean =
        expectedHostId.isNotBlank() &&
            actualHostId.isNotBlank() &&
            expectedHostId != actualHostId

    /**
     * `/meta`（或 `/health`）失败 → 线路状态 + 原因。
     * 业务错误码优先于 HTTP 码；404/405/410 视为「不是适配层」，402/401/403 视为鉴权问题。
     */
    fun classify(failure: ApiResult.Failure): ProbeVerdict {
        val http = failure.httpStatus
        val verdict = when {
            failure.code == "NETWORK" -> HostLines.STATUS_UNREACHABLE to failure.message
            http == 404 || http == 405 || http == 410 || failure.code == "HTTP_404" ||
                failure.code == "HTTP_405" || failure.code == "HTTP_410" ->
                HostLines.STATUS_NOT_ADAPTER to "该地址没有 DSH 适配层（HTTP ${http ?: 404}）"

            http == 401 || http == 403 ||
                failure.code == "UNAUTHENTICATED" || failure.code == "FORBIDDEN" ->
                HostLines.STATUS_UNAUTHORIZED to failure.displayMessage()

            // 其它（契约版本、协议错误、5xx）按不可达处理，但保留原始原因与错误码便于排查。
            else -> {
                val text = failure.displayMessage()
                val withCode = if (text.contains(failure.code)) text else "$text（${failure.code}）"
                HostLines.STATUS_UNREACHABLE to withCode
            }
        }
        return ProbeVerdict(verdict.first, verdict.second.take(300))
    }

    /** 断连卡片文案：逐条列出已尝试的线路与原因，不合并成一句「未知错误」。 */
    fun attemptsSummary(attempts: List<LineProbe>): String {
        if (attempts.isEmpty()) return ""
        val lines = attempts.map { probe ->
            "· ${probe.url} — ${probe.reason.ifBlank { probe.status }}"
        }
        return (listOf("已尝试 ${attempts.size} 条线路：") + lines).joinToString("\n")
    }

    /**
     * 成功连上但前面有失败线路时，给用户一条**非静默**的换线提示。
     * 没有失败时返回 null（不制造「已切换」错觉）。
     */
    fun switchedNotice(attempts: List<LineProbe>, usedUrl: String, label: String): String? {
        if (attempts.isEmpty()) return null
        val name = label.ifBlank { usedUrl }
        return "已切换线路：$name（前 ${attempts.size} 条不可用）"
    }
}
