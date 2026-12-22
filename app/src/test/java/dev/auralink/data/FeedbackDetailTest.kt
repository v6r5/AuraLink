package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** v0.17 反馈详情解析测试。 */
class FeedbackDetailTest {
    @Test
    fun `parseFeedbackDetail 解析字段`() {
        val d = parseFeedbackDetail(JSONObject("{\"id\":\"FB-1\",\"title\":\"崩溃\",\"type\":\"Bug\",\"status\":\"处理中\",\"severity\":\"高\",\"description\":\"d\"}"))
        assertEquals("FB-1", d.id)
        assertEquals("崩溃", d.title)
        assertEquals("处理中", d.status)
        assertEquals("d", d.description)
    }
}
