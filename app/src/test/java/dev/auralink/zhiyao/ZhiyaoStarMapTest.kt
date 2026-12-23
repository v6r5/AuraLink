package dev.auralink.zhiyao

import dev.auralink.data.TaskSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZhiyaoStarMapTest {

    private fun task(
        id: String,
        title: String = "任务$id",
        status: String = "in_progress",
        projectId: String? = "p1",
        agentId: String? = null,
        updatedAt: String? = "2026-12-24T10:00:00Z",
        version: Int? = 1
    ) = TaskSummary(
        id = id,
        title = title,
        status = status,
        projectId = projectId,
        agentId = agentId,
        updatedAt = updatedAt,
        version = version
    )

    private fun compose(
        tasks: List<TaskSummary>,
        status: String? = null,
        project: ZhiyaoStarProjectFilter = ZhiyaoStarProjectFilter.All,
        query: String = ""
    ) = ZhiyaoStarMapComposer.compose(
        nodes = ZhiyaoStarMapComposer.fromTasks(tasks),
        status = status,
        projectFilter = project,
        query = query
    )

    @Test
    fun projectionCarriesContractFieldsAndFinishedFlag() {
        val node = ZhiyaoStarMapComposer.fromTasks(
            listOf(task("t1", title = "写 SPEC", projectId = "p9", agentId = "a3", version = 4))
        ).single()

        assertEquals("t1", node.id)
        assertEquals("写 SPEC", node.title)
        assertEquals("in_progress", node.status)
        assertEquals("p9", node.projectId)
        assertEquals("a3", node.agentId)
        assertEquals("2026-12-24T10:00:00Z", node.updatedAt)
        assertEquals(4, node.version)
        assertFalse(node.finished)
        assertEquals("in_progress", node.statusKey)

        val finished = ZhiyaoStarMapComposer.fromTasks(listOf(task("t2", status = "DONE"))).single()
        assertTrue(finished.finished)
    }

    @Test
    fun statusFilterMatchesNormalizedKeyWhileCountsUseAllNodes() {
        val map = compose(
            tasks = listOf(
                task("t1", status = "in_progress", updatedAt = "2026-12-24T09:00:00Z"),
                task("t2", status = "RUNNING", updatedAt = "2026-12-24T11:00:00Z"),
                task("t3", status = "done", updatedAt = "2026-12-24T12:00:00Z")
            ),
            status = "running"
        )

        assertEquals(listOf("t2"), map.nodes.map { it.id })
        assertEquals(
            listOf(
                ZhiyaoStarStatusCount("done", 1),
                ZhiyaoStarStatusCount("in_progress", 1),
                ZhiyaoStarStatusCount("running", 1)
            ),
            map.statusOptions
        )
        assertEquals(2, map.unfinishedCount)
        assertNull(map.unavailableReason)
    }

    @Test
    fun projectFilterSupportsSingleProjectAndUnassigned() {
        val tasks = listOf(
            task("t1", projectId = "p1"),
            task("t2", projectId = "p2"),
            task("t3", projectId = null)
        )

        assertEquals(listOf("t1"), compose(tasks, project = ZhiyaoStarProjectFilter.Project("p1")).nodes.map { it.id })
        assertEquals(listOf("t3"), compose(tasks, project = ZhiyaoStarProjectFilter.Unassigned).nodes.map { it.id })
        assertEquals(listOf("p1", "p2"), compose(tasks).projectOptions)
        assertTrue(compose(tasks).hasUnassignedProject)
    }

    @Test
    fun queryMatchesTitleIgnoringCaseAndBlankKeepsAll() {
        val tasks = listOf(
            task("t1", title = "Write SPEC"),
            task("t2", title = "跑门禁")
        )

        assertEquals(listOf("t1"), compose(tasks, query = "  write ").nodes.map { it.id })
        assertEquals(listOf("t1", "t2"), compose(tasks, query = "   ").nodes.map { it.id })
    }

    @Test
    fun clustersPutAssignedProjectsFirstAndKeepNodesByUpdatedAtDesc() {
        val tasks = listOf(
            task("t1", projectId = null, updatedAt = "2026-12-24T12:00:00Z"),
            task("t2", projectId = "p2", updatedAt = "2026-12-24T08:00:00Z"),
            task("t3", projectId = "p1", updatedAt = "2026-12-24T09:00:00Z"),
            task("t4", projectId = "p1", updatedAt = "2026-12-24T11:00:00Z")
        )

        val clusters = compose(tasks).clusters

        assertEquals(listOf("p1", "p2", null), clusters.map { it.projectId })
        assertEquals(listOf("t4", "t3"), clusters[0].nodes.map { it.id })
        assertEquals("未归属项目", clusters[2].label)
    }

    @Test
    fun unavailableHostPassesReasonThroughWithoutNodes() {
        val map = ZhiyaoStarMapComposer.compose(nodes = null, unavailableReason = "任务状态：degraded（NO_PROVIDER）")

        assertFalse(map.ready)
        assertEquals("任务状态：degraded（NO_PROVIDER）", map.unavailableReason)
        assertTrue(map.nodes.isEmpty())
        assertTrue(map.clusters.isEmpty())
        assertTrue(map.statusOptions.isEmpty())
        assertTrue(map.gaps.isNotEmpty())
    }

    @Test
    fun missingContractDimensionsAreDeclaredWithContractReasons() {
        val gaps = compose(listOf(task("t1"))).gaps

        assertEquals(
            listOf("优先级", "截止时间", "依赖关系", "审批状态", "执行结果与失败原因"),
            gaps.map { it.dimension }
        )
        assertTrue(gaps.all { it.reason.contains("契约 v1") })
    }
}
