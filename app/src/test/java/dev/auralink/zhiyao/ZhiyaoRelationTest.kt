package dev.auralink.zhiyao

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZhiyaoRelationTest {

    @Test
    fun baselineHasAllDimensions() {
        val baseline = ZhiyaoRelationRules.baseline(1_000L)
        assertEquals(ZhiyaoRelationDimension.entries.size, baseline.values.size)
        ZhiyaoRelationDimension.entries.forEach { assertEquals(0.5, baseline[it], 0.0001) }
        assertEquals(1, baseline.version)
        assertEquals(1_000L, baseline.updatedAt)
    }

    @Test
    fun impactIsCappedPerEvent() {
        val baseline = ZhiyaoRelationRules.baseline(1_000L)
        val next = ZhiyaoRelationRules.applyImpact(
            baseline,
            mapOf(ZhiyaoRelationDimension.TRUST to 0.4),
            2_000L
        )
        assertEquals(0.55, next[ZhiyaoRelationDimension.TRUST], 0.0001)
        assertEquals(0.5, next[ZhiyaoRelationDimension.INTIMACY], 0.0001)
        assertEquals(2, next.version)
        assertEquals(2_000L, next.updatedAt)
    }

    @Test
    fun stateStaysWithinUnitRange() {
        val high = ZhiyaoRelationRules.baseline(0L).copy(
            values = ZhiyaoRelationDimension.entries.associateWith { 0.99 }
        )
        val next = ZhiyaoRelationRules.applyImpact(
            high,
            mapOf(ZhiyaoRelationDimension.BOUNDARY_RESPECT to 1.0),
            1L
        )
        assertEquals(1.0, next[ZhiyaoRelationDimension.BOUNDARY_RESPECT], 0.0001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyImpactIsRejected() {
        ZhiyaoRelationRules.applyImpact(ZhiyaoRelationRules.baseline(0L), emptyMap(), 1L)
    }

    @Test
    fun chatDoesNotMoveRelation() = runBlocking {
        val repository = ZhiyaoInMemoryRepository()
        val service = ZhiyaoConversationService(repository)
        service.send("记住我不吃香菜")
        assertEquals(1, repository.relation().version)
        assertTrue(repository.relationEvents().isEmpty())
    }

    @Test
    fun appendedEventsAreNewestFirstAndCarryEvidence() = runBlocking {
        val repository = ZhiyaoInMemoryRepository()
        val first = repository.appendRelationEvent(
            type = ZhiyaoRelationEventType.FIRST_MEETING,
            title = "第一次见面",
            description = "2026-12-23 首次对话",
            emotion = "calm",
            impact = mapOf(ZhiyaoRelationDimension.FAMILIARITY to 0.03),
            evidenceIds = listOf("msg_1")
        )
        val second = repository.appendRelationEvent(
            type = ZhiyaoRelationEventType.BOUNDARY,
            title = "确认边界",
            description = "不接受擅自改稿",
            emotion = "firm",
            impact = mapOf(ZhiyaoRelationDimension.BOUNDARY_RESPECT to 0.05)
        )
        val events = repository.relationEvents()
        assertEquals(listOf(second.id, first.id), events.map { it.id })
        assertEquals(listOf("msg_1"), first.evidenceIds)
        assertEquals("private", first.visibility)
        assertTrue(first.editable)
        assertEquals(3, repository.relation().version)
        assertEquals(0.55, repository.relation()[ZhiyaoRelationDimension.BOUNDARY_RESPECT], 0.0001)
    }
}
