package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v0.25 /files/content 解析测试。 */
class FileContentProjectionTest {

    @Test
    fun `parseFileContent 保留 content encoding truncated`() {
        val data = JSONObject("{\"content\":\"hello\\nworld\",\"encoding\":\"utf-8\",\"size\":11,\"truncated\":true}")
        val file = parseFileContent(data)
        assertEquals("hello\nworld", file.content)
        assertEquals("utf-8", file.encoding)
        assertEquals(true, file.truncated)
        assertEquals(11L, file.size)
    }

    @Test
    fun `parseFileContent truncated 与 encoding 缺省为 null`() {
        val file = parseFileContent(JSONObject("{\"content\":\"x\"}"))
        assertEquals("x", file.content)
        assertNull(file.truncated)
        assertNull(file.encoding)
    }

    @Test
    fun `parseFileContent truncated 显式 false`() {
        val file = parseFileContent(JSONObject("{\"content\":\"\",\"truncated\":false,\"encoding\":\"\"}"))
        assertEquals("", file.content)
        assertEquals(false, file.truncated)
        assertNull(file.encoding)
    }
}
