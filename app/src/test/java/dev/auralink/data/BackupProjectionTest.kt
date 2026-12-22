package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.21 备份只读解析测试。 */
class BackupProjectionTest {
    @Test
    fun `parseBackups 保留字段并丢弃无 id`() {
        val list = parseBackups(JSONObject("{\"items\":[{\"id\":\"b1\",\"size\":1024,\"status\":\"ok\"},{\"size\":1}]}"))
        assertEquals(1, list.size); assertEquals("b1", list[0].id); assertEquals(1024L, list[0].size)
    }
    @Test
    fun `空 items 返回空`() { assertTrue(parseBackups(JSONObject("{}")).isEmpty()) }
}
