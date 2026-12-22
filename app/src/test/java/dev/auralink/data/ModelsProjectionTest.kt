package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.11.2 只读投影解析（SPEC-v0.11.2 AC-2）：字段映射与「不伪造」边界。 */
class ModelsProjectionTest {

    @Test
    fun `providers 丢弃无名称项并保留可选字段`() {
        val json = JSONObject(
            """{"items":[{"name":"openai","status":"ok","kind":"api"},{"status":"x"},{"name":""}]}"""
        )
        val list = parseProviders(json)
        assertEquals(1, list.size)
        assertEquals("openai", list[0].name)
        assertEquals("ok", list[0].status)
        assertEquals("api", list[0].kind)
        assertNull(list[0].detail)
    }

    @Test
    fun `models 映射 id 可用性与推理等级`() {
        val json = JSONObject(
            """{"items":[{"id":"m1","name":"M1","available":true,"free":true,"reasoningLevels":["low","high"]},{"name":"no-id"}]}"""
        )
        val list = parseModels(json)
        assertEquals(1, list.size)
        assertEquals("m1", list[0].id)
        assertEquals(true, list[0].available)
        assertEquals(true, list[0].free)
        assertEquals(listOf("low", "high"), list[0].reasoningLevels)
    }

    @Test
    fun `usage 缺失字段保持 null 而不是 0`() {
        val json = JSONObject("""{"used":12.5,"unit":"call"}""")
        val usage = parseUsage(json)
        assertEquals(12.5, usage.used ?: Double.NaN, 0.0001)
        assertEquals("call", usage.unit)
        assertNull(usage.quota)
        assertNull(usage.source)
        assertNull(usage.updatedAt)
    }

    @Test
    fun `model-selection 解析 scope 与版本`() {
        val json = JSONObject("""{"scope":"chat","modelId":"m1","reasoningLevel":"high","version":3}""")
        val sel = parseModelSelection(json)
        assertEquals("chat", sel.scope)
        assertEquals("m1", sel.modelId)
        assertEquals("high", sel.reasoningLevel)
        assertEquals(3, sel.version)
    }

    @Test
    fun `空 items 返回空列表而不是失败`() {
        assertTrue(parseProviders(JSONObject("{}")).isEmpty())
        assertTrue(parseModels(JSONObject("""{"items":[]}""")).isEmpty())
    }
}
