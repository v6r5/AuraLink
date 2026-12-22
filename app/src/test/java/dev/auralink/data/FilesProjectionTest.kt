package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.13 /files/list 解析测试。 */
class FilesProjectionTest {

    @Test
    fun `parseFiles 保留字段 name 缺省回退 path`() {
        val data = JSONObject("{\"entries\":[{\"name\":\"a.txt\",\"path\":\"/r/a.txt\",\"type\":\"file\",\"size\":12},{\"path\":\"/x\"}],\"nextCursor\":\"c2\"}")
        val page = parseFiles(data)
        assertEquals(2, page.entries.size)
        assertEquals("a.txt", page.entries[0].name)
        assertEquals(12L, page.entries[0].size)
        assertEquals("/x", page.entries[1].name)
        assertEquals("c2", page.nextCursor)
    }

    @Test
    fun `parseFiles 空 entries 给空列表`() {
        val page = parseFiles(JSONObject("{}"))
        assertTrue(page.entries.isEmpty())
        assertEquals(null, page.nextCursor)
    }
}
