package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.19 知识库只读解析测试。 */
class KnowledgeProjectionTest {
    @Test
    fun `parseKnowledgeBases 保留字段并丢弃无 id`() {
        val list = parseKnowledgeBases(JSONObject("{\"items\":[{\"id\":\"kb1\",\"name\":\"手册\",\"documents\":3},{\"name\":\"no-id\"}]}"))
        assertEquals(1, list.size); assertEquals("kb1", list[0].id); assertEquals(3, list[0].documents)
    }
    @Test
    fun `空 items 返回空`() { assertTrue(parseKnowledgeBases(JSONObject("{}")).isEmpty()) }
}
