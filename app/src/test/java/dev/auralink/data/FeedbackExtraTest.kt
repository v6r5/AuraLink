package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v0.17 反馈附件 / 诊断导出纯解析测试。 */
class FeedbackExtraTest {

    @Test
    fun `parseAttachmentResult 解析 attachmentId`() {
        val r = parseAttachmentResult(JSONObject("{\"attachmentId\":\"ATT-1\"}"))
        assertEquals("ATT-1", r.attachmentId)
    }

    @Test
    fun `parseAttachmentResult 缺失时返回空串`() {
        val r = parseAttachmentResult(JSONObject("{}"))
        assertEquals("", r.attachmentId)
    }

    @Test
    fun `parseDiagnosticsExport 解析 exportId 与 status`() {
        val r = parseDiagnosticsExport(JSONObject("{\"exportId\":\"EXP-1\",\"status\":\"queued\"}"))
        assertEquals("EXP-1", r.exportId)
        assertEquals("queued", r.status)
    }

    @Test
    fun `parseDiagnosticsExport 无 status 时为 null`() {
        val r = parseDiagnosticsExport(JSONObject("{\"exportId\":\"EXP-2\"}"))
        assertEquals("EXP-2", r.exportId)
        assertNull(r.status)
    }
}
