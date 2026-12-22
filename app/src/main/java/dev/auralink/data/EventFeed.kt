package dev.auralink.data

/**
 * `/events` 增量游标的纯状态：只做合并与推进，不发请求，便于 JVM 单测。
 *
 * 语义（契约 §events + ADR 0004）：
 * - 首次调用只建基线：游标就位，不把存量任务当新事件；
 * - 之后按游标拉增量，按 id 去重后并入 [recent]（最新在前）；
 * - `gap=true` 表示游标断档，调用方必须全量重取，游标归零重建基线；
 * - 失败只记错误，不回退游标，避免把已收事件再拉一遍。
 */
data class EventFeed(
    val cursor: String? = null,
    val recent: List<HostEvent> = emptyList(),
    val gap: Boolean = false,
    val lastError: String? = null,
    val synced: Boolean = false
) {
    companion object {
        const val MAX_RECENT = 100

        fun onPage(state: EventFeed, page: EventPage): EventFeed {
            if (page.gap) {
                // 断档：保留已显示的事件，但游标作废，等全量重取后重建基线。
                return state.copy(cursor = null, gap = true, lastError = null)
            }
            val known = state.recent.mapTo(HashSet()) { it.id }
            val fresh = page.events.filter { it.id.isNotBlank() && known.add(it.id) }
            return state.copy(
                cursor = page.nextCursor ?: state.cursor,
                recent = (fresh.asReversed() + state.recent).take(MAX_RECENT),
                gap = false,
                lastError = null,
                synced = true
            )
        }

        fun onFailure(state: EventFeed, message: String): EventFeed = state.copy(lastError = message)

        /** gap 之后全量重取任务成功时调用：清空游标与合并结果，下一次拉取即为新基线。 */
        fun afterFullRefresh(state: EventFeed): EventFeed =
            state.copy(cursor = null, recent = emptyList(), gap = false, synced = false)
    }
}

/** 事件类型 → 中文标签；未知类型原样显示，避免把协议名直接甩给用户。 */
object EventLabels {
    private val labels = mapOf(
        "task.created" to "新任务",
        "task.updated" to "任务变化",
        "task.removed" to "任务移除"
    )

    fun label(type: String): String = labels[type] ?: type
}
