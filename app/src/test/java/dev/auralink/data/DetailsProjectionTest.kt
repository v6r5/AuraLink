package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.24 只读详情（知识库文档 / 项目 / 智能体）JVM 纯解析测试。 */
class DetailsProjectionTest {

    @Test
    fun `parseKnowledgeDocuments 保留字段并丢弃无 id 的脏数据`() {
        val json = JSONObject(
            "{\"items\":[" +
                "{\"id\":\"d1\",\"name\":\"设计稿\",\"size\":1024,\"status\":\"ready\"}," +
                "{\"name\":\"无 id\"}," +
                "{\"documentId\":\"d2\"}" +
                "]}"
        )
        val list = parseKnowledgeDocuments(json)
        assertEquals(2, list.size)
        assertEquals("d1", list[0].id)
        assertEquals("设计稿", list[0].name)
        assertEquals(1024L, list[0].size)
        assertEquals("ready", list[0].status)
        assertEquals("d2", list[1].id)
        assertNull(list[1].name)
        assertNull(list[1].size)
    }

    @Test
    fun `parseKnowledgeDocuments 空 items 与缺失 items 均返回空列表`() {
        assertTrue(parseKnowledgeDocuments(JSONObject("{\"items\":[]}")).isEmpty())
        assertTrue(parseKnowledgeDocuments(JSONObject("{}")).isEmpty())
    }

    @Test
    fun `parseProjectDetail 解析字段`() {
        val d = parseProjectDetail(JSONObject("{\"id\":\"p1\",\"name\":\"工作台\",\"status\":\"active\",\"description\":\"desc\"}"))
        assertEquals("p1", d.id)
        assertEquals("工作台", d.name)
        assertEquals("active", d.status)
        assertEquals("desc", d.description)
    }

    @Test
    fun `parseProjectDetail 只有 id 时其余字段为 null`() {
        val d = parseProjectDetail(JSONObject("{\"projectId\":\"p2\"}"))
        assertEquals("p2", d.id)
        assertNull(d.name)
        assertNull(d.status)
        assertNull(d.description)
    }

    @Test
    fun `parseAgentDetail 解析字段并兼容 id 别名`() {
        val d = parseAgentDetail(JSONObject("{\"agentId\":\"a1\",\"name\":\"小蓝\",\"status\":\"busy\",\"model\":\"m1\",\"taskId\":\"t1\"}"))
        assertEquals("a1", d.id)
        assertEquals("小蓝", d.name)
        assertEquals("busy", d.status)
        assertEquals("m1", d.model)
        assertEquals("t1", d.currentTaskId)
    }

    @Test
    fun `parseAgentDetail 缺 id 时为空串且可选字段为 null`() {
        val d = parseAgentDetail(JSONObject("{\"status\":\"idle\"}"))
        assertEquals("", d.id)
        assertNull(d.name)
        assertNull(d.model)
        assertNull(d.currentTaskId)
    }
}