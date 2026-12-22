package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventFeedTest {
    private fun availability() = Availability("ready", emptyList(), "test", "2026-12-22T00:00:00.000Z")

    private fun event(id: String, type: String = "task.updated") =
        HostEvent(id = id, type = type, at = "2026-12-22T00:00:00.000Z", taskId = "t-1", status = "running")

    private fun page(
        vararg events: HostEvent,
        cursor: String? = null,
        gap: Boolean = false
    ) = EventPage(events.toList(), cursor, gap, availability())

    @Test
    fun firstPageSetsCursorAndMarksSynced() {
        val next = EventFeed.onPage(EventFeed(), page(cursor = "ev:7"))

        assertEquals("ev:7", next.cursor)
        assertTrue(next.recent.isEmpty())
        assertTrue(next.synced)
        assertFalse(next.gap)
    }

    @Test
    fun incrementalPageMergesNewestFirstAndDropsRepeats() {
        val first = EventFeed.onPage(EventFeed(), page(event("ev-1"), cursor = "ev:1"))
        val second = EventFeed.onPage(first, page(event("ev-1"), event("ev-2"), cursor = "ev:2"))

        assertEquals(listOf("ev-2", "ev-1"), second.recent.map { it.id })
        assertEquals("ev:2", second.cursor)
    }

    @Test
    fun gapVoidsCursorButKeepsVisibleEvents() {
        val first = EventFeed.onPage(EventFeed(), page(event("ev-1"), cursor = "ev:1"))
        val afterGap = EventFeed.onPage(first, page(cursor = "ev:1", gap = true))

        assertNull(afterGap.cursor)
        assertTrue(afterGap.gap)
        assertEquals(listOf("ev-1"), afterGap.recent.map { it.id })
    }

    @Test
    fun failureKeepsCursorSoNothingIsRefetched() {
        val first = EventFeed.onPage(EventFeed(), page(event("ev-1"), cursor = "ev:1"))
        val failed = EventFeed.onFailure(first, "网络不可达")

        assertEquals("ev:1", failed.cursor)
        assertEquals("网络不可达", failed.lastError)
        assertEquals(listOf("ev-1"), failed.recent.map { it.id })
    }

    @Test
    fun recentListIsCappedAtMax() {
        var feed = EventFeed()
        repeat(EventFeed.MAX_RECENT + 5) { index ->
            feed = EventFeed.onPage(feed, page(event("ev-$index"), cursor = "ev:$index"))
        }

        assertEquals(EventFeed.MAX_RECENT, feed.recent.size)
        assertEquals("ev-${EventFeed.MAX_RECENT + 4}", feed.recent.first().id)
    }

    @Test
    fun afterFullRefreshRebuildsBaseline() {
        val stale = EventFeed(cursor = null, recent = listOf(event("ev-1")), gap = true, synced = true)
        val fresh = EventFeed.afterFullRefresh(stale)

        assertNull(fresh.cursor)
        assertTrue(fresh.recent.isEmpty())
        assertFalse(fresh.gap)
        assertFalse(fresh.synced)
    }

    @Test
    fun eventLabelsFallBackToRawType() {
        assertEquals("新任务", EventLabels.label("task.created"))
        assertEquals("task.archived", EventLabels.label("task.archived"))
    }
}
