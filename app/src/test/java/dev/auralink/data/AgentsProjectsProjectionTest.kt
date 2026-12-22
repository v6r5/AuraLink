package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.13 智能体 / 项目只读投影解析测试。 */
class AgentsProjectsProjectionTest {

    @Test
    fun `parseAgents 保留字段并丢弃无 id 的脏数据`() {
        val json = JSONObject(
            "{\"items\":[" +
                "{\"id\":\"a1\",\"name\":\"小蓝\",\"status\":\"busy\",\"model\":\"m1\",\"currentTaskId\":\"t1\"}," +
                "{\"name\":\"无 id\"}," +
                "{\"agentId\":\"a2\"}" +
                "]}"
        )
        val list = parseAgents(json)
        assertEquals(2, list.size)
        assertEquals("a1", list[0].id)
        assertEquals("小蓝", list[0].name)
        assertEquals("busy", list[0].status)
        assertEquals("m1", list[0].model)
        assertEquals("t1", list[0].currentTaskId)
        assertEquals("a2", list[1].id)
        assertEquals(null, list[1].name)
    }

    @Test
    fun `parseAgents 空 items 返回空列表而非报错`() {
        assertTrue(parseAgents(JSONObject("{\"items\":[]}")).isEmpty())
        assertTrue(parseAgents(JSONObject("{}")).isEmpty())
    }

    @Test
    fun `parseProjects 保留字段并丢弃无 id 的脏数据`() {
        val json = JSONObject(
            "{\"items\":[" +
                "{\"id\":\"p1\",\"name\":\"工作台\",\"status\":\"active\",\"updatedAt\":\"2026-12-22T00:00:00Z\"}," +
                "{\"status\":\"x\"}" +
                "]}"
        )
        val list = parseProjects(json)
        assertEquals(1, list.size)
        assertEquals("p1", list[0].id)
        assertEquals("工作台", list[0].name)
        assertEquals("active", list[0].status)
        assertEquals("2026-12-22T00:00:00Z", list[0].updatedAt)
    }

    @Test
    fun `parseProjects 空 items 返回空列表`() {
        assertTrue(parseProjects(JSONObject("{\"items\":[]}")).isEmpty())
    }
}
