package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.15 对话只读投影解析测试。 */
class ChatProjectionTest {

    @Test
    fun `parseChats 保留字段并丢弃无 id`() {
        val json = JSONObject(
            "{\"items\":[" +
                "{\"id\":\"c1\",\"title\":\"任务讨论\",\"lastMessage\":\"好\",\"unread\":2,\"taskId\":\"t1\"}," +
                "{\"title\":\"无 id\"}" +
                "]}"
        )
        val list = parseChats(json)
        assertEquals(1, list.size)
        assertEquals("c1", list[0].id)
        assertEquals("任务讨论", list[0].title)
        assertEquals("好", list[0].lastMessage)
        assertEquals(2, list[0].unread)
        assertEquals("t1", list[0].taskId)
    }

    @Test
    fun `parseChats 空 items 返回空列表`() {
        assertTrue(parseChats(JSONObject("{\"items\":[]}")).isEmpty())
        assertTrue(parseChats(JSONObject("{}")).isEmpty())
    }
}
