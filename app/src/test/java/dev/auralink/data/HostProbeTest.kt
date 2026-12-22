package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 多线路探测的纯逻辑测试（SPEC-v0.11.1 AC-7/AC-8/AC-9 的 App 侧证据）。
 *
 * 这里不碰网络/Android：把 /meta 失败映射、主机身份校验、断连文案这些规则钉住；
 * 真实探测循环由 AuraLinkViewModel 组装，真机回归见 acceptance-v0.11.1。
 */
class HostProbeTest {

    private fun failure(
        httpStatus: Int?,
        code: String,
        message: String = "失败",
        reason: String? = null
    ) = ApiResult.Failure(httpStatus, code, message, false, reason)

    @Test
    fun `404 类响应判为不是适配层`() {
        val verdict = HostProbe.classify(failure(404, "HTTP_404"))
        assertEquals(HostLines.STATUS_NOT_ADAPTER, verdict.status)
        assertTrue(verdict.reason.contains("适配层"))
        assertEquals(HostLines.STATUS_NOT_ADAPTER, HostProbe.classify(failure(405, "HTTP_405")).status)
        assertEquals(HostLines.STATUS_NOT_ADAPTER, HostProbe.classify(failure(410, "HTTP_410")).status)
    }

    @Test
    fun `401 403 判为鉴权问题`() {
        assertEquals(HostLines.STATUS_UNAUTHORIZED, HostProbe.classify(failure(401, "UNAUTHENTICATED")).status)
        assertEquals(HostLines.STATUS_UNAUTHORIZED, HostProbe.classify(failure(403, "FORBIDDEN")).status)
    }

    @Test
    fun `网络失败判为不可达并保留原始原因`() {
        val verdict = HostProbe.classify(failure(null, "NETWORK", "无法连接主机：timeout"))
        assertEquals(HostLines.STATUS_UNREACHABLE, verdict.status)
        assertEquals("无法连接主机：timeout", verdict.reason)
    }

    @Test
    fun `契约或协议错误按不可达处理且保留错误码`() {
        val verdict = HostProbe.classify(failure(200, "PROTOCOL_ERROR", "响应不符合契约 v1"))
        assertEquals(HostLines.STATUS_UNREACHABLE, verdict.status)
        assertTrue(verdict.reason.contains("PROTOCOL_ERROR"))
    }

    @Test
    fun `已记录 hostId 时必须一致`() {
        assertTrue(HostProbe.hostMismatch("h-1", "h-2"))
        assertFalse(HostProbe.hostMismatch("h-1", "h-1"))
        assertFalse(HostProbe.hostMismatch("", "h-1"))
        assertFalse(HostProbe.hostMismatch("h-1", ""))
    }

    @Test
    fun `断连文案逐条列出已尝试线路`() {
        val attempts = listOf(
            LineProbe(null, "https://a.example.com", HostLines.STATUS_UNREACHABLE, "无法连接主机：timeout"),
            LineProbe("line-b", "https://b.example.com", HostLines.STATUS_NOT_ADAPTER, "该地址没有 DSH 适配层（HTTP 404）")
        )
        val summary = HostProbe.attemptsSummary(attempts)
        assertTrue(summary.startsWith("已尝试 2 条线路："))
        assertTrue(summary.contains("https://a.example.com"))
        assertTrue(summary.contains("timeout"))
        assertTrue(summary.contains("https://b.example.com"))
        assertEquals("", HostProbe.attemptsSummary(emptyList()))
    }

    @Test
    fun `换线路提示只在有失败线路时出现`() {
        assertNull(HostProbe.switchedNotice(emptyList(), "https://a.example.com", "局域网"))
        val attempts = listOf(
            LineProbe(null, "https://a.example.com", HostLines.STATUS_UNREACHABLE, "timeout")
        )
        val notice = HostProbe.switchedNotice(attempts, "https://b.example.com", "隧道")
        assertTrue(notice != null && notice.contains("隧道"))
        assertTrue(notice!!.contains("1 条"))
        val fallback = HostProbe.switchedNotice(attempts, "https://b.example.com", "")
        assertTrue(fallback != null && fallback.contains("https://b.example.com"))
    }
}
