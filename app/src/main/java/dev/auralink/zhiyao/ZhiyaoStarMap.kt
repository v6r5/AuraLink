package dev.auralink.zhiyao

import dev.auralink.data.TaskSummary

/**
 * M1.9 任务星图：宿主任务的只读投影。
 *
 * 只展示契约 v1 `TaskSummary` 真实存在的字段；星图想要的其余维度（优先级、截止时间、
 * 依赖关系、审批状态、执行结果）在契约里没有，集中列在 [ZhiyaoStarMapComposer.GAPS] 里
 * 并给出原因，不用空格子或假数据冒充。
 */

data class ZhiyaoStarNode(
    val id: String,
    val title: String,
    val status: String,
    val projectId: String?,
    val agentId: String?,
    val updatedAt: String?,
    val version: Int?
) {
    val statusKey: String get() = status.lowercase()

    val finished: Boolean get() = statusKey in ZhiyaoStarMapComposer.FINISHED_STATUSES
}

/** 一个项目（或未归属）的星簇。 */
data class ZhiyaoStarCluster(
    val projectId: String?,
    val nodes: List<ZhiyaoStarNode>
) {
    val label: String get() = projectId ?: UNASSIGNED_PROJECT_LABEL

    companion object {
        const val UNASSIGNED_PROJECT_LABEL = "未归属项目"
    }
}

/** 契约 v1 未提供的星图维度。 */
data class ZhiyaoStarGap(val dimension: String, val reason: String)

data class ZhiyaoStarStatusCount(val status: String, val count: Int)

data class ZhiyaoStarMap(
    val nodes: List<ZhiyaoStarNode>,
    val clusters: List<ZhiyaoStarCluster>,
    val statusOptions: List<ZhiyaoStarStatusCount>,
    val projectOptions: List<String>,
    val hasUnassignedProject: Boolean,
    val unfinishedCount: Int,
    val gaps: List<ZhiyaoStarGap>,
    val unavailableReason: String?
) {
    val ready: Boolean get() = unavailableReason == null
}

/** 项目筛选：全部 / 单个项目 / 未归属项目。 */
sealed interface ZhiyaoStarProjectFilter {
    data object All : ZhiyaoStarProjectFilter
    data object Unassigned : ZhiyaoStarProjectFilter
    data class Project(val id: String) : ZhiyaoStarProjectFilter
}

object ZhiyaoStarMapComposer {

    /** 宿主任务里视为已结束的状态；其余都算进行中。 */
    val FINISHED_STATUSES = setOf("done", "completed", "canceled", "cancelled", "failed", "closed")

    /** 星图 M1 的九项里，契约 v1 任务列表只提供了标题、状态、项目归属、智能体与更新时间。 */
    val GAPS = listOf(
        ZhiyaoStarGap("优先级", "契约 v1 TaskSummary 无 priority 字段"),
        ZhiyaoStarGap("截止时间", "契约 v1 TaskSummary 无 dueAt 字段（见 Z-08）"),
        ZhiyaoStarGap("依赖关系", "契约 v1 任务列表无依赖字段，需新增 DAG 端点与能力键"),
        ZhiyaoStarGap("审批状态", "契约 v1 任务列表无审批关联字段，审批队列需按任务 id 另行查询"),
        ZhiyaoStarGap("执行结果与失败原因", "契约 v1 TaskSummary 无执行结果字段")
    )

    fun fromTasks(tasks: List<TaskSummary>): List<ZhiyaoStarNode> = tasks.map {
        ZhiyaoStarNode(
            id = it.id,
            title = it.title,
            status = it.status,
            projectId = it.projectId,
            agentId = it.agentId,
            updatedAt = it.updatedAt,
            version = it.version
        )
    }

    /**
     * @param nodes 宿主任务投影；null 表示宿主不可用，此时只透传原因，不给出条目。
     * @param status 已归一化为小写的状态筛选；null 表示全部。
     */
    fun compose(
        nodes: List<ZhiyaoStarNode>?,
        unavailableReason: String? = null,
        status: String? = null,
        projectFilter: ZhiyaoStarProjectFilter = ZhiyaoStarProjectFilter.All,
        query: String = ""
    ): ZhiyaoStarMap {
        if (nodes == null) {
            return ZhiyaoStarMap(
                nodes = emptyList(),
                clusters = emptyList(),
                statusOptions = emptyList(),
                projectOptions = emptyList(),
                hasUnassignedProject = false,
                unfinishedCount = 0,
                gaps = GAPS,
                unavailableReason = unavailableReason ?: "宿主任务不可用"
            )
        }

        val keyword = query.trim()
        val visible = nodes
            .filter { node ->
                (status == null || node.statusKey == status) &&
                    projectMatches(node, projectFilter) &&
                    (keyword.isEmpty() || node.title.contains(keyword, ignoreCase = true))
            }
            .sortedByDescending { it.updatedAt ?: "" }

        return ZhiyaoStarMap(
            nodes = visible,
            clusters = clusters(visible),
            statusOptions = nodes
                .groupingBy { it.statusKey }
                .eachCount()
                .map { (key, count) -> ZhiyaoStarStatusCount(key, count) }
                .sortedWith(compareByDescending<ZhiyaoStarStatusCount> { it.count }.thenBy { it.status }),
            projectOptions = nodes.mapNotNull { it.projectId }.distinct().sorted(),
            hasUnassignedProject = nodes.any { it.projectId == null },
            unfinishedCount = nodes.count { !it.finished },
            gaps = GAPS,
            unavailableReason = null
        )
    }

    private fun projectMatches(node: ZhiyaoStarNode, filter: ZhiyaoStarProjectFilter): Boolean = when (filter) {
        ZhiyaoStarProjectFilter.All -> true
        ZhiyaoStarProjectFilter.Unassigned -> node.projectId == null
        is ZhiyaoStarProjectFilter.Project -> node.projectId == filter.id
    }

    /** 已归属项目的星簇在前按项目 id 排序，未归属的放最后；簇内按更新时间倒序。 */
    private fun clusters(nodes: List<ZhiyaoStarNode>): List<ZhiyaoStarCluster> = nodes
        .groupBy { it.projectId }
        .map { (projectId, items) -> ZhiyaoStarCluster(projectId, items) }
        .sortedWith(compareBy<ZhiyaoStarCluster> { it.projectId == null }.thenBy { it.projectId ?: "" })
}
