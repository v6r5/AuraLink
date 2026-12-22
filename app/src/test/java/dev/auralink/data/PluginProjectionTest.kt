package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.20 插件只读解析测试。 */
class PluginProjectionTest {
    @Test
    fun `parsePlugins 保留字段并丢弃无 id 或 name`() {
        val list = parsePlugins(JSONObject("{\"items\":[{\"id\":\"p1\",\"name\":\"记忆\",\"version\":\"1.2.0\",\"enabled\":true},{\"version\":\"x\"}]}"))
        assertEquals(1, list.size); assertEquals("p1", list[0].id); assertEquals("1.2.0", list[0].version); assertEquals(true, list[0].enabled)
    }
    @Test
    fun `空 items 返回空`() { assertTrue(parsePlugins(JSONObject("{}")).isEmpty()) }
}
