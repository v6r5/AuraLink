package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.2 记忆合并/导入/策略解析测试。 */
class MemoryWriteExtrasTest {
    @Test
    fun `parseMemoryMergeResult 保留字段`() {
        val r = parseMemoryMergeResult(JSONObject("{\"id\":\"m1\",\"version\":2,\"absorbed\":[\"m2\",\"m3\"]}"))
        assertEquals("m1", r.id)
        assertEquals(2, r.version)
        assertEquals(listOf("m2", "m3"), r.absorbed)
    }
    @Test
    fun `parseMemoryImportResult 缺省 written=0 skipped 空`() {
        val r = parseMemoryImportResult(JSONObject("{}"))
        assertEquals(0, r.written)
        assertTrue(r.skipped.isEmpty())
    }
    @Test
    fun `parseMemoryPolicies 丢弃无 key 项并回退 name`() {
        val p = parseMemoryPolicies(JSONObject("{\"policies\":[{\"key\":\"retention\",\"value\":\"30d\"},{\"name\":\"ttl\"},{\"value\":\"x\"}],\"version\":4}"))
        assertEquals(2, p.policies.size)
        assertEquals("retention", p.policies[0].key)
        assertEquals("30d", p.policies[0].value)
        assertEquals("ttl", p.policies[1].key)
        assertNull(p.policies[1].value)
        assertEquals(4, p.version)
    }
}