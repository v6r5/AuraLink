package dev.auralink.data

/** G-21 连接健康探测：前台轻量探活的指数退避与离线判定（纯逻辑，可单测）。
 *  不做后台轮询；仅前台/手动触发时使用。 */
object BackoffPolicy {
    /** 首次失败后的基础等待（毫秒）。 */
    const val BASE_DELAY_MS: Long = 1000L

    /** 退避上限（毫秒）。 */
    const val MAX_DELAY_MS: Long = 30000L

    /** 连续失败达到该次数即标记离线。 */
    const val OFFLINE_THRESHOLD: Int = 2

    /** 第 failures 次连续失败后的等待：0 → 0；否则 min(BASE*2^(n-1), MAX)。 */
    fun delayMs(consecutiveFailures: Int): Long {
        if (consecutiveFailures <= 0) return 0L
        var delay = BASE_DELAY_MS
        var i = 1
        while (i < consecutiveFailures && delay < MAX_DELAY_MS) {
            delay *= 2L
            i += 1
        }
        return if (delay > MAX_DELAY_MS) MAX_DELAY_MS else delay
    }

    /** 失败是否算「连不上」：无响应或 5xx 算；4xx（含 401/403/404）说明网络通，不算离线。 */
    fun isConnectivityFailure(httpStatus: Int?): Boolean {
        if (httpStatus == null) return true
        if (httpStatus <= 0) return true
        return httpStatus >= 500
    }

    /** 连续失败次数达到阈值 → 展示离线态。 */
    fun shouldMarkOffline(consecutiveFailures: Int): Boolean = consecutiveFailures >= OFFLINE_THRESHOLD

    /** 探测成功即清零。 */
    fun nextFailuresAfterSuccess(): Int = 0

    /** 探测失败累加（带上限保护，避免溢出）。 */
    fun nextFailuresAfterFailure(current: Int): Int = if (current >= OFFLINE_THRESHOLD + 8) current else current + 1
}
