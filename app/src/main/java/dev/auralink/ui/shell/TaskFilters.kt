package dev.auralink.ui.shell

/**
 * 任务状态筛选（侧栏「任务状态」与任务列表共用）。
 *
 * 宿主返回的 status 是字符串；这里只做展示分组，不改变宿主语义。
 * 适配层对 DSH 会话给出 `live` / `persisted`，其它宿主可能给 running / paused / completed / failed 等。
 */
object TaskFilters {
    /** 侧栏选项：value=null 表示全部。 */
    val options: List<Pair<String?, String>> = listOf(
        null to "全部",
        "running" to "运行中",
        "paused" to "已暂停",
        "completed" to "已完成",
        "failed" to "失败"
    )

    private val running = setOf("running", "live", "active", "in_progress", "queued")
    private val paused = setOf("paused", "suspended")
    private val completed = setOf("completed", "done", "stopped", "cancelled", "canceled", "persisted")
    private val failed = setOf("failed", "error")

    fun matches(status: String, filter: String?): Boolean {
        val value = status.trim().lowercase()
        return when (filter) {
            null, "all" -> true
            "running" -> value in running
            "paused" -> value in paused
            "completed" -> value in completed
            "failed" -> value in failed
            else -> value == filter.trim().lowercase()
        }
    }

    fun label(filter: String?): String = options.firstOrNull { it.first == filter }?.second ?: filter ?: "全部"
}
