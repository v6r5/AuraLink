package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.18 通知只读解析测试。 */
class NotificationProjectionTest {
    @Test
    fun `parseNotifications 保留字段并丢弃无 id`() {
        val list = parseNotifications(JSONObject("{\"items\":[{\"id\":\"n1\",\"title\":\"完成\",\"unread\":true},{\"title\":\"no-id\"}]}"))
        assertEquals(1, list.size)
        assertEquals("n1", list[0].id)
        assertEquals(true, list[0].unread)
    }
    @Test
    fun `空 items 返回空`() { assertTrue(parseNotifications(JSONObject("{}")).isEmpty()) }
}
