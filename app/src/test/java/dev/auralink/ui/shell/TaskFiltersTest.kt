package dev.auralink.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskFiltersTest {

    @Test
    fun nullFilterMatchesEverything() {
        assertTrue(TaskFilters.matches("running", null))
        assertTrue(TaskFilters.matches("failed", null))
        assertTrue(TaskFilters.matches("", null))
    }

    @Test
    fun allAliasMatchesEverything() {
        assertTrue(TaskFilters.matches("running", "all"))
        assertTrue(TaskFilters.matches("persisted", "all"))
    }

    @Test
    fun runningGroupCoversAdapterLiveAndGenericRunning() {
        assertTrue(TaskFilters.matches("live", "running"))
        assertTrue(TaskFilters.matches("running", "running"))
        assertTrue(TaskFilters.matches("IN_PROGRESS", "running"))
        assertFalse(TaskFilters.matches("paused", "running"))
        assertFalse(TaskFilters.matches("persisted", "running"))
    }

    @Test
    fun pausedGroup() {
        assertTrue(TaskFilters.matches("paused", "paused"))
        assertTrue(TaskFilters.matches("suspended", "paused"))
        assertFalse(TaskFilters.matches("live", "paused"))
    }

    @Test
    fun completedGroupCoversPersistedAndTerminalStatuses() {
        assertTrue(TaskFilters.matches("persisted", "completed"))
        assertTrue(TaskFilters.matches("completed", "completed"))
        assertTrue(TaskFilters.matches("done", "completed"))
        assertTrue(TaskFilters.matches("stopped", "completed"))
        assertTrue(TaskFilters.matches("cancelled", "completed"))
        assertFalse(TaskFilters.matches("live", "completed"))
    }

    @Test
    fun failedGroup() {
        assertTrue(TaskFilters.matches("failed", "failed"))
        assertTrue(TaskFilters.matches("error", "failed"))
        assertFalse(TaskFilters.matches("completed", "failed"))
    }

    @Test
    fun unknownFilterFallsBackToExactStatusMatch() {
        assertTrue(TaskFilters.matches("Waiting", "waiting"))
        assertFalse(TaskFilters.matches("running", "waiting"))
    }

    @Test
    fun optionsOrderAndLabels() {
        assertEquals(
            listOf("全部", "运行中", "已暂停", "已完成", "失败"),
            TaskFilters.options.map { it.second }
        )
        assertEquals("全部", TaskFilters.label(null))
        assertEquals("运行中", TaskFilters.label("running"))
        assertEquals("weird", TaskFilters.label("weird"))
    }
}
