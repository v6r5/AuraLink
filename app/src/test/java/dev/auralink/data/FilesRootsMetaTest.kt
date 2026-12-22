package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.13 /meta.files.roots 解析测试。 */
class FilesRootsMetaTest {

    private fun ready() = Availability(status = "ready", reasons = emptyList(), source = "test", checkedAt = "2026-12-22T00:00:00Z")

    @Test
    fun `parseMeta 透出 files roots`() {
        val data = JSONObject("{\"hostId\":\"h\",\"hostKind\":\"k\",\"hostName\":\"n\",\"dshVersion\":\"d\",\"adapterVersion\":\"a\",\"contract\":{\"major\":1,\"minor\":1},\"capabilities\":{},\"files\":{\"roots\":[\"/sdcard/dsh\",\"/root\"]}}")
        val meta = parseMeta(data, ready())
        assertEquals(listOf("/sdcard/dsh", "/root"), meta.filesRoots)
    }

    @Test
    fun `parseMeta 无 files 字段时 roots 为空`() {
        val data = JSONObject("{\"hostId\":\"h\",\"contract\":{\"major\":1,\"minor\":0},\"capabilities\":{}}")
        val meta = parseMeta(data, ready())
        assertTrue(meta.filesRoots.isEmpty())
    }
}
