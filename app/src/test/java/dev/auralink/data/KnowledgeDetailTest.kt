package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** v0.19 知识库详情解析测试。 */
class KnowledgeDetailTest {
    @Test
    fun `parseKnowledgeBaseDetail 解析字段`() {
        val d = parseKnowledgeBaseDetail(JSONObject("{\"id\":\"kb1\",\"name\":\"手册\",\"documents\":3,\"chunks\":9,\"description\":\"d\"}"))
        assertEquals("kb1", d.id); assertEquals("手册", d.name); assertEquals(3, d.documents); assertEquals(9, d.chunks); assertEquals("d", d.description)
    }
}
