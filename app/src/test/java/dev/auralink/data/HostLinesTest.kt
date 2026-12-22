package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 多线路候选的纯逻辑测试（ADR-0007）。
 *
 * 这里不碰 Android SQLite（JVM 单测没有 Robolectric）：只钉「地址归一化 / 类型推断 /
 * 探测顺序 / 冷却 / 状态映射 / id 稳定性」这些可纯函数化的规则；建表与迁移由真机与
 * `LocalDb` 的 `onUpgrade` 兜住（见 SPEC-v0.10.2 §未验证）。
 */
class HostLinesTest {

    // ---------- 地址归一化 ----------

    @Test
    fun `远程明文 http 一律拒绝`() {
        assertNull(HostLines.normalize("http://192.168.1.5:3080"))
        assertNull(HostLines.normalize("192.168.1.5:3080"))
        assertNull(HostLines.normalize("http://dsh.example.com"))
    }

    @Test
    fun `回环 http 与任意 https 接受并去掉尾斜杠`() {
        assertEquals("http://127.0.0.1:3080", HostLines.normalize("http://127.0.0.1:3080/"))
        assertEquals("https://dsh.example.com", HostLines.normalize("https://dsh.example.com/"))
        assertEquals("https://192.168.1.5:3080", HostLines.normalize("  https://192.168.1.5:3080  "))
    }

    @Test
    fun `rejectsPlainRemoteHttp 只对远程明文 http 为真`() {
        assertFalse(HostLines.rejectsPlainRemoteHttp("http://127.0.0.1:3080"))
        assertTrue(HostLines.rejectsPlainRemoteHttp("http://192.168.1.5:3080"))
        assertFalse(HostLines.rejectsPlainRemoteHttp("https://192.168.1.5:3080"))
    }

    // ---------- 类型推断 ----------

    @Test
    fun `类型按地址推断`() {
        assertEquals(HostLines.KIND_LOOPBACK, HostLines.inferKind("http://127.0.0.1:3080"))
        assertEquals(HostLines.KIND_LAN, HostLines.inferKind("https://192.168.1.5:3080"))
        assertEquals(HostLines.KIND_LAN, HostLines.inferKind("https://10.0.0.9:3080"))
        assertEquals(HostLines.KIND_LAN, HostLines.inferKind("https://172.20.1.2:3080"))
        assertEquals(HostLines.KIND_TUNNEL, HostLines.inferKind("https://box.tailnet-abc.ts.net"))
        assertEquals(HostLines.KIND_TUNNEL, HostLines.inferKind("https://100.101.1.2:3080"))
        assertEquals(HostLines.KIND_DIRECT, HostLines.inferKind("https://dsh.example.com"))
    }

    // ---------- 探测顺序与冷却 ----------

    private fun line(
        id: String,
        priority: Int = HostLines.PRIORITY_DEFAULT,
        status: String = HostLines.STATUS_UNKNOWN,
        okAt: Long? = null,
        tryAt: Long? = null
    ) = HostLine(
        id = id,
        hostId = "h1",
        url = "https://$id.example.com",
        priority = priority,
        lastStatus = status,
        lastOkAt = okAt,
        lastTryAt = tryAt
    )

    @Test
    fun `priority 小的先试，同优先级按最近成功优先`() {
        val a = line("a", priority = 100, okAt = 10)
        val b = line("b", priority = 10)
        val c = line("c", priority = 100, okAt = 99)
        val order = HostLines.orderForProbe(listOf(a, b, c))
        assertEquals(listOf("b", "c", "a"), order.map { it.id })
    }

    @Test
    fun `invalid 线路不参与探测`() {
        val bad = line("bad", status = HostLines.STATUS_INVALID)
        val ok = line("ok")
        assertEquals(listOf("ok"), HostLines.orderForProbe(listOf(bad, ok)).map { it.id })
    }

    @Test
    fun `刚失败的线路进冷却并被排到最后`() {
        val now = 1_000_000L
        val failed = line("failed", priority = 0, status = HostLines.STATUS_UNREACHABLE, tryAt = now - 5_000)
        val fresh = line("fresh", priority = 50)
        assertTrue(HostLines.isCoolingDown(failed, now))
        assertFalse(HostLines.isCoolingDown(fresh, now))
        assertEquals(listOf("fresh", "failed"), HostLines.orderForProbe(listOf(failed, fresh), now).map { it.id })
        // 冷却结束后回到按优先级排序
        val later = now + HostLines.FAIL_COOLDOWN_MS + 1
        assertFalse(HostLines.isCoolingDown(failed, later))
        assertEquals(listOf("failed", "fresh"), HostLines.orderForProbe(listOf(failed, fresh), later).map { it.id })
    }

    @Test
    fun `candidates 跳过已试过的线路；全部试过则回退为按序`() {
        val a = line("a", priority = 0)
        val b = line("b", priority = 1)
        assertEquals(listOf("b"), HostLines.candidates(listOf(a, b), triedIds = setOf("a")).map { it.id })
        assertEquals(listOf("a", "b"), HostLines.candidates(listOf(a, b), triedIds = setOf("a", "b")).map { it.id })
    }

    // ---------- 状态映射 ----------

    @Test
    fun `探测结果映射为线路状态`() {
        assertEquals(HostLines.STATUS_OK, HostLines.statusOfProbe(200, null))
        assertEquals(HostLines.STATUS_UNAUTHORIZED, HostLines.statusOfProbe(401, null))
        assertEquals(HostLines.STATUS_UNAUTHORIZED, HostLines.statusOfProbe(403, null))
        assertEquals(HostLines.STATUS_NOT_ADAPTER, HostLines.statusOfProbe(null, "NOT_ADAPTER"))
        assertEquals(HostLines.STATUS_HOST_MISMATCH, HostLines.statusOfProbe(200, "HOST_MISMATCH"))
        assertEquals(HostLines.STATUS_UNREACHABLE, HostLines.statusOfProbe(null, null))
        assertEquals(HostLines.STATUS_UNREACHABLE, HostLines.statusOfProbe(500, null))
        assertFalse(HostLines.needsReason(HostLines.STATUS_OK))
        assertTrue(HostLines.needsReason(HostLines.STATUS_HOST_MISMATCH))
    }

    // ---------- id 稳定性 ----------

    @Test
    fun `同一主机同一地址的线路 id 稳定且与主机无关`() {
        val a1 = HostLines.lineId("h1", "https://a.example.com")
        val a2 = HostLines.lineId("h1", "https://a.example.com")
        val b = HostLines.lineId("h2", "https://a.example.com")
        assertEquals(a1, a2)
        assertNotEquals(a1, b)
        assertTrue(a1.startsWith("line-"))
    }

    @Test
    fun `首选线路 id 由 hostId 决定，可重复回填`() {
        assertEquals(HostLines.primaryLineId("h1"), HostLines.primaryLineId("h1"))
        assertNotEquals(HostLines.primaryLineId("h1"), HostLines.primaryLineId("h2"))
    }
}