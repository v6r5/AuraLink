package dev.auralink.zhiyao

import dev.auralink.data.ProjectInfo

/**
 * M1.10 项目海域：宿主项目的只读投影。
 *
 * 契约 v1 的 Project 只保证 id；适配层另按可选解析 name / status / updatedAt。
 * 项目海域要的新建、编辑目标、关联任务与文件、时间线、归档在契约里既无字段也无写端点，
 * 集中列在 [ZhiyaoProjectsComposer.GAPS] 并写明原因，不用本地缓存或假数据冒充。
 */
data class ZhiyaoProject(
    val id: String,
    val name: String?,
    val status: String?,
    val updatedAt: String?
) {
    val statusKey: String? get() = status?.lowercase()

    /** 无 name 时退回 id，界面不出现空标题。 */
    val label: String get() = name ?: id
}

/** 契约 v1 未提供的项目维度。 */
data class ZhiyaoProjectGap(val dimension: String, val reason: String)

data class ZhiyaoProjectStatusCount(val status: String, val count: Int)

data class ZhiyaoProjects(
    val items: List<ZhiyaoProject>,
    val statusOptions: List<ZhiyaoProjectStatusCount>,
    val gaps: List<ZhiyaoProjectGap>,
    val unavailableReason: String?
) {
    val ready: Boolean get() = unavailableReason == null
}

object ZhiyaoProjectsComposer {

    /** M1.10 的五项写能力，契约 v1 一项都没有。 */
    val GAPS = listOf(
        ZhiyaoProjectGap("新建项目", "契约 v1 无 POST /projects 写端点"),
        ZhiyaoProjectGap("编辑目标", "契约 v1 Project 无目标/描述字段，也无项目写端点"),
        ZhiyaoProjectGap("关联任务与文件", "任务侧只有 projectId 单向归属，无项目侧任务或文件关联端点"),
        ZhiyaoProjectGap("时间线", "契约 v1 无项目事件或活动端点"),
        ZhiyaoProjectGap("归档", "Project.status 只读，契约无归档写端点")
    )

    fun fromProjects(projects: List<ProjectInfo>): List<ZhiyaoProject> = projects.map {
        ZhiyaoProject(
            id = it.id,
            name = it.name,
            status = it.status,
            updatedAt = it.updatedAt
        )
    }

    /**
     * @param projects 宿主项目投影；null 表示宿主不可用，此时只透传原因，不给条目。
     * @param status 已归一化为小写的状态筛选；null 表示全部。
     */
    fun compose(
        projects: List<ZhiyaoProject>?,
        unavailableReason: String? = null,
        status: String? = null,
        query: String = ""
    ): ZhiyaoProjects {
        if (projects == null) {
            return ZhiyaoProjects(
                items = emptyList(),
                statusOptions = emptyList(),
                gaps = GAPS,
                unavailableReason = unavailableReason ?: "宿主项目不可用"
            )
        }

        val keyword = query.trim()
        val visible = projects
            .filter { project ->
                (status == null || project.statusKey == status) &&
                    (keyword.isEmpty() ||
                        project.id.contains(keyword, ignoreCase = true) ||
                        project.label.contains(keyword, ignoreCase = true))
            }
            .sortedWith(compareByDescending<ZhiyaoProject> { it.updatedAt ?: "" }.thenBy { it.id })

        return ZhiyaoProjects(
            items = visible,
            statusOptions = projects
                .mapNotNull { it.statusKey }
                .groupingBy { it }
                .eachCount()
                .map { (key, count) -> ZhiyaoProjectStatusCount(key, count) }
                .sortedWith(compareByDescending<ZhiyaoProjectStatusCount> { it.count }.thenBy { it.status }),
            gaps = GAPS,
            unavailableReason = null
        )
    }
}
