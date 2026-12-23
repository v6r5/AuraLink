package dev.auralink.zhiyao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZhiyaoTodayTest {

    private fun memory(id: String, status: ZhiyaoMemoryStatus) = ZhiyaoMemory(
        id = id,
        content = "内容$id",
        category = ZhiyaoMemoryCategory.FACT,
        status = status,
        confidence = 0.8,
        sourceType = "chat",
        sourceId = null,
        createdAt = 0L,
        updatedAt = 0L
    )

    private fun event(id: String, at: Long) = ZhiyaoRelationEvent(
        id = id,
        occurredAt = at,
        type = ZhiyaoRelationEventType.MILESTONE,
        title = "事件$id",
        description = "",
        emotion = "calm",
        impact = mapOf(ZhiyaoRelationDimension.TRUST to 0.05)
    )

    private fun compose(
        hour: Int = 9,
        memories: List<ZhiyaoMemory> = emptyList(),
        events: List<ZhiyaoRelationEvent> = emptyList(),
        tasks: ZhiyaoTodaySection<ZhiyaoTodayTask> = ZhiyaoTodaySection(),
        approvals: ZhiyaoTodaySection<ZhiyaoTodayApproval> = ZhiyaoTodaySection()
    ) = ZhiyaoTodayBriefComposer.compose(
        hourOfDay = hour,
        memories = memories,
        relation = ZhiyaoRelationRules.baseline(0L),
        events = events,
        tasks = tasks,
        approvals = approvals
    )

    @Test
    fun greetingFollowsHourSegments() {
        assertTrue(compose(hour = 7).greeting.startsWith("早上好。"))
        assertTrue(compose(hour = 12).greeting.startsWith("中午好。"))
        assertTrue(compose(hour = 15).greeting.startsWith("下午好。"))
        assertTrue(compose(hour = 20).greeting.startsWith("晚上好。"))
        assertTrue(compose(hour = 2).greeting.startsWith("夜深了。"))
    }

    @Test
    fun greetingMentionsCandidateCount() {
        val brief = compose(memories = listOf(memory("a", ZhiyaoMemoryStatus.CANDIDATE)))
        assertTrue(brief.greeting.contains("1 条候选记忆"))
    }

    @Test
    fun candidatesOnlyCandidateStatusAndCapped() {
        val memories = (1..7).map { memory("c$it", ZhiyaoMemoryStatus.CANDIDATE) } +
            memory("ok", ZhiyaoMemoryStatus.CONFIRMED) +
            memory("no", ZhiyaoMemoryStatus.REJECTED)
        val brief = compose(memories = memories)
        assertEquals(ZhiyaoTodayBriefComposer.MAX_ITEMS, brief.candidates.size)
        assertTrue(brief.candidates.all { it.status == ZhiyaoMemoryStatus.CANDIDATE })
    }

    @Test
    fun tasksDropFinishedAndSortByUpdatedAt() {
        val tasks = ZhiyaoTodaySection(
            items = listOf(
                ZhiyaoTodayTask("1", "旧任务", "running", "2026-12-20T00:00:00Z"),
                ZhiyaoTodayTask("2", "新任务", "running", "2026-12-23T00:00:00Z"),
                ZhiyaoTodayTask("3", "已完成", "done", "2026-12-24T00:00:00Z"),
                ZhiyaoTodayTask("4", "已取消", "cancelled", "2026-12-24T00:00:00Z")
            )
        )
        val brief = compose(tasks = tasks)
        assertEquals(listOf("2", "1"), brief.tasks.items.map { it.id })
    }

    @Test
    fun approvalsOnlyPending() {
        val approvals = ZhiyaoTodaySection(
            items = listOf(
                ZhiyaoTodayApproval("a", "待批", "pending", "agent"),
                ZhiyaoTodayApproval("b", "已批", "approved", "agent"),
                ZhiyaoTodayApproval("c", "已拒", "rejected", "agent")
            )
        )
        val brief = compose(approvals = approvals)
        assertEquals(listOf("a"), brief.approvals.items.map { it.id })
    }

    @Test
    fun unavailableSectionsKeepReason() {
        val brief = compose(
            tasks = ZhiyaoTodaySection(unavailableReason = "任务状态：unavailable"),
            approvals = ZhiyaoTodaySection(unavailableReason = "宿主未连接或审批尚未加载")
        )
        assertFalse(brief.tasks.ready)
        assertEquals("任务状态：unavailable", brief.tasks.unavailableReason)
        assertFalse(brief.approvals.ready)
        assertTrue(brief.approvals.items.isEmpty())
    }

    @Test
    fun relationEventsAreNewestFirstAndCapped() {
        val events = (1..7).map { event("e$it", it * 1_000L) }
        val brief = compose(events = events)
        assertEquals(ZhiyaoTodayBriefComposer.MAX_ITEMS, brief.relationEvents.size)
        assertEquals("e7", brief.relationEvents.first().id)
        assertEquals("e3", brief.relationEvents.last().id)
    }
}
