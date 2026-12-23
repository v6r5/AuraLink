package dev.auralink.zhiyao

/**
 * M1.8 今日同行：把本地已有数据与宿主只读投影拼成一份只读摘要。
 *
 * 不落库、不调用模型、不在 App 侧推算宿主数据；宿主不可用的情况原样透传原因。
 */

/** 一个区块的数据：要么可展示（列表可为空），要么明确不可用并带原因。 */
data class ZhiyaoTodaySection<T>(
    val items: List<T> = emptyList(),
    val unavailableReason: String? = null
) {
    val ready: Boolean get() = unavailableReason == null
}

data class ZhiyaoTodayTask(
    val id: String,
    val title: String,
    val status: String,
    val updatedAt: String?
)

data class ZhiyaoTodayApproval(
    val id: String,
    val title: String,
    val status: String,
    val requestedBy: String?
)

data class ZhiyaoTodayBrief(
    val greeting: String,
    val relation: ZhiyaoRelationState,
    val relationEvents: List<ZhiyaoRelationEvent>,
    val candidates: List<ZhiyaoMemory>,
    val tasks: ZhiyaoTodaySection<ZhiyaoTodayTask>,
    val approvals: ZhiyaoTodaySection<ZhiyaoTodayApproval>
)

object ZhiyaoTodayBriefComposer {
    const val MAX_ITEMS = 5

    /** 宿主任务里视为已结束的状态；其余都算进行中。 */
    private val finishedTaskStatuses = setOf("done", "completed", "canceled", "cancelled", "failed", "closed")

    /** 审批队列里视为待处理的状态。 */
    private val pendingApprovalStatuses = setOf("pending", "waiting", "requested")

    fun compose(
        hourOfDay: Int,
        memories: List<ZhiyaoMemory>,
        relation: ZhiyaoRelationState,
        events: List<ZhiyaoRelationEvent>,
        tasks: ZhiyaoTodaySection<ZhiyaoTodayTask>,
        approvals: ZhiyaoTodaySection<ZhiyaoTodayApproval>
    ): ZhiyaoTodayBrief {
        val candidates = memories
            .filter { it.status == ZhiyaoMemoryStatus.CANDIDATE }
            .take(MAX_ITEMS)
        return ZhiyaoTodayBrief(
            greeting = greeting(hourOfDay, candidates.size),
            relation = relation,
            relationEvents = events.sortedByDescending { it.occurredAt }.take(MAX_ITEMS),
            candidates = candidates,
            tasks = if (!tasks.ready) {
                tasks
            } else {
                ZhiyaoTodaySection(
                    items = tasks.items
                        .filter { it.status.lowercase() !in finishedTaskStatuses }
                        .sortedByDescending { it.updatedAt ?: "" }
                        .take(MAX_ITEMS)
                )
            },
            approvals = if (!approvals.ready) {
                approvals
            } else {
                ZhiyaoTodaySection(
                    items = approvals.items
                        .filter { it.status.lowercase() in pendingApprovalStatuses }
                        .take(MAX_ITEMS)
                )
            }
        )
    }

    fun greeting(hourOfDay: Int, candidateCount: Int): String {
        val base = when (hourOfDay) {
            in 5..10 -> "早上好。"
            in 11..13 -> "中午好。"
            in 14..17 -> "下午好。"
            in 18..22 -> "晚上好。"
            else -> "夜深了。"
        }
        return if (candidateCount > 0) {
            "$base 有 $candidateCount 条候选记忆等你确认。"
        } else {
            "$base 今天想先做什么？"
        }
    }
}
