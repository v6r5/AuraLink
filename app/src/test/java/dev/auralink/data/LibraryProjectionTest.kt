package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.27 资料库只读解析测试。 */
class LibraryProjectionTest {
    @Test
    fun `parseLibraryItems 保留字段并丢弃无 id`() {
        val json = """{"items":[{"id":"d1","title":"手册","type":"doc","size":2048},{"name":"笔记"},{"kind":"img","itemId":"i2"},{"size":9}]}"""
        val list = parseLibraryItems(JSONObject(json))
        assertEquals(3, list.size)
        assertEquals("d1", list[0].id); assertEquals("手册", list[0].title); assertEquals("doc", list[0].type); assertEquals(2048L, list[0].size)
        assertEquals("笔记", list[1].id); assertEquals("笔记", list[1].title); assertNull(list[1].size)
        assertEquals("i2", list[2].id); assertEquals("img", list[2].type); assertNull(list[2].title)
    }
    @Test
    fun `空 items 返回空`() { assertTrue(parseLibraryItems(JSONObject("{}")).isEmpty()) }
}