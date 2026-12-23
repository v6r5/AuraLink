package dev.auralink.zhiyao

import dev.auralink.data.ProjectInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZhiyaoProjectsTest {

    private fun project(
        id: String,
        name: String? = null,
        status: String? = "active",
        updatedAt: String? = "2026-12-24T10:00:00Z"
    ) = ProjectInfo(id = id, name = name, status = status, updatedAt = updatedAt)

    private fun compose(
        projects: List<ProjectInfo>,
        status: String? = null,
        query: String = ""
    ) = ZhiyaoProjectsComposer.compose(
        projects = ZhiyaoProjectsComposer.fromProjects(projects),
        status = status,
        query = query
    )

    @Test
    fun projectionKeepsContractFieldsAndFallsBackToId() {
        val list = ZhiyaoProjectsComposer.fromProjects(
            listOf(project("p1", name = "知遥"), project("p2"))
        )
        assertEquals("知遥", list[0].label)
        assertEquals("p2", list[1].label)
        assertNull(list[1].name)
        assertEquals("active", list[0].statusKey)
        assertEquals("2026-12-24T10:00:00Z", list[0].updatedAt)
    }

    @Test
    fun statusFilterMatchesNormalizedKey() {
        val result = compose(
            listOf(project("p1", status = "ACTIVE"), project("p2", status = "archived")),
            status = "active"
        )
        assertEquals(listOf("p1"), result.items.map { it.id })
        assertEquals(2, result.statusOptions.size)
    }

    @Test
    fun queryMatchesNameAndIdIgnoringCase() {
        val byName = compose(
            listOf(project("P-100", name = "知遥"), project("p2", name = "AuraLink")),
            query = "aura"
        )
        assertEquals(listOf("p2"), byName.items.map { it.id })
        val byId = compose(
            listOf(project("P-100", name = "知遥"), project("p2", name = "AuraLink")),
            query = "p-1"
        )
        assertEquals(listOf("P-100"), byId.items.map { it.id })
    }

    @Test
    fun missingStatusIsNotCountedNorMatched() {
        val result = compose(listOf(project("p1", status = null), project("p2", status = "active")))
        assertEquals(setOf("active"), result.statusOptions.map { it.status }.toSet())
        val filtered = compose(listOf(project("p1", status = null)), status = "active")
        assertTrue(filtered.items.isEmpty())
    }

    @Test
    fun itemsSortedByUpdatedAtDescendingThenId() {
        val result = compose(
            listOf(
                project("p1", updatedAt = "2026-12-20T00:00:00Z"),
                project("p2", updatedAt = "2026-12-24T00:00:00Z"),
                project("p3", updatedAt = null)
            )
        )
        assertEquals(listOf("p2", "p1", "p3"), result.items.map { it.id })
    }

    @Test
    fun statusOptionsSortedByCountDescending() {
        val result = compose(
            listOf(
                project("p1", status = "active"),
                project("p2", status = "active"),
                project("p3", status = "paused")
            )
        )
        assertEquals(listOf("active", "paused"), result.statusOptions.map { it.status })
        assertEquals(listOf(2, 1), result.statusOptions.map { it.count })
    }

    @Test
    fun unavailableHostKeepsGapsAndSkipsItems() {
        val result = ZhiyaoProjectsComposer.compose(
            projects = null,
            unavailableReason = "宿主状态：needs_auth（NO_TOKEN）"
        )
        assertFalse(result.ready)
        assertTrue(result.items.isEmpty())
        assertEquals("宿主状态：needs_auth（NO_TOKEN）", result.unavailableReason)
        assertEquals(ZhiyaoProjectsComposer.GAPS, result.gaps)
    }

    @Test
    fun defaultUnavailableReasonWhenNoneGiven() {
        val result = ZhiyaoProjectsComposer.compose(projects = null)
        assertEquals("宿主项目不可用", result.unavailableReason)
    }

    @Test
    fun fiveWriteGapsDeclared() {
        assertEquals(5, ZhiyaoProjectsComposer.GAPS.size)
        assertTrue(ZhiyaoProjectsComposer.GAPS.any { it.dimension == "归档" })
        assertTrue(ZhiyaoProjectsComposer.GAPS.all { it.reason.isNotBlank() })
    }
}
