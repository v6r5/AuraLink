package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.17 反馈/工单只读解析测试。 */
class FeedbackProjectionTest {

    @Test
    fun `parseFeedbackTickets 保留字段并丢弃无 id`() {
        val data = JSONObject("{\"items\":[{\"id\":\"FB-1\",\"title\":\"崩溃\",\"type\":\"Bug\",\"status\":\"处理中\",\"severity\":\"高\"},{\"title\":\"no-id\"} ]}")
        val list = parseFeedbackTickets(data)
        assertEquals(1, list.size)
        assertEquals("FB-1", list[0].id)
        assertEquals("崩溃", list[0].title)
        assertEquals("处理中", list[0].status)
    }

    @Test
    fun `parseFeedbackTickets 空 items 返回空`() {
        assertTrue(parseFeedbackTickets(JSONObject("{}")).isEmpty())
    }
}
