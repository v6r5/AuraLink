package dev.auralink.data

/**
 * 前台探活策略（纯逻辑，可 JVM 单测）。
 *
 * - 成功 → 回到基础间隔；
 * - 失败 → 指数退避（基础间隔 × 2^(n-1)，封顶 [maxDelayMs]）；
 * - 连续失败达到 [offlineAfter] 次 → 判为离线（UI 显示横幅，但仍按封顶间隔探）。
 *
 * 只在页面可见时跑，不做后台周期轮询（ADR 0004 口径）。
 */
class HealthProbe(
    private val baseDelayMs: Long = DEFAULT_BASE_DELAY_MS,
    private val maxDelayMs: Long = DEFAULT_MAX_DELAY_MS,
    private val offlineAfter: Int = DEFAULT_OFFLINE_AFTER
) {
    var consecutiveFailures: Int = 0
        private set

    val offline: Boolean
        get() = consecutiveFailures >= offlineAfter

    /** 下一次探活前应等待的时长。 */
    fun nextDelayMs(): Long =
        if (consecutiveFailures == 0) baseDelayMs
        else minOf(baseDelayMs shl minOf(consecutiveFailures - 1, 6), maxDelayMs)

    fun onSuccess(): ProbeOutcome {
        val wasOffline = offline
        consecutiveFailures = 0
        return ProbeOutcome(offline = false, becameOnline = wasOffline, delayMs = nextDelayMs())
    }

    fun onFailure(): ProbeOutcome {
        val wasOffline = offline
        consecutiveFailures += 1
        return ProbeOutcome(
            offline = offline,
            becameOffline = !wasOffline && offline,
            delayMs = nextDelayMs()
        )
    }

    fun reset() {
        consecutiveFailures = 0
    }

    data class ProbeOutcome(
        val offline: Boolean,
        val becameOffline: Boolean = false,
        val becameOnline: Boolean = false,
        val delayMs: Long = 0
    )

    companion object {
        const val DEFAULT_BASE_DELAY_MS = 60_000L
        const val DEFAULT_MAX_DELAY_MS = 5 * 60_000L
        const val DEFAULT_OFFLINE_AFTER = 3
    }
}

/** 判断当前主机是不是「本机回环」——用于界面上区分本地/远程实例（G-23）。 */
fun isLoopbackHost(baseUrl: String): Boolean {
    val normalized = baseUrl.trim().lowercase()
    return normalized.startsWith("http://127.0.0.1") ||
        normalized.startsWith("http://localhost") ||
        normalized.startsWith("https://127.0.0.1") ||
        normalized.startsWith("https://localhost")
}

fun instanceBadge(baseUrl: String): String = if (isLoopbackHost(baseUrl)) "本机" else "远程"
