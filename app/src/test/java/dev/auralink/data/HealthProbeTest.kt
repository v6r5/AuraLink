package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthProbeTest {
    private fun probe(offlineAfter: Int = 3) = HealthProbe(
        baseDelayMs = 1_000,
        maxDelayMs = 5_000,
        offlineAfter = offlineAfter
    )

    @Test
    fun backoffDoublesAndCaps() {
        val probe = probe()
        assertEquals("首次探活用基础间隔", 1_000, probe.nextDelayMs())

        probe.onFailure()
        assertEquals(1_000, probe.nextDelayMs())
        probe.onFailure()
        assertEquals(2_000, probe.nextDelayMs())
        probe.onFailure()
        assertEquals(4_000, probe.nextDelayMs())
        probe.onFailure()
        assertEquals("封顶到 maxDelayMs", 5_000, probe.nextDelayMs())
        probe.onFailure()
        assertEquals(5_000, probe.nextDelayMs())
    }

    @Test
    fun offlineOnlyAfterThresholdAndRecovers() {
        val probe = probe()
        assertFalse(probe.onFailure().becameOffline)
        assertFalse(probe.offline)
        assertFalse(probe.onFailure().becameOffline)
        val third = probe.onFailure()
        assertTrue("第三次失败才判离线", third.becameOffline)
        assertTrue(probe.offline)
        assertEquals(3, probe.consecutiveFailures)

        val success = probe.onSuccess()
        assertTrue("恢复要能被识别（用于重拉数据）", success.becameOnline)
        assertFalse(probe.offline)
        assertEquals(0, probe.consecutiveFailures)
        assertEquals(1_000, probe.nextDelayMs())
    }

    @Test
    fun resetClearsFailures() {
        val probe = probe()
        repeat(3) { probe.onFailure() }
        assertTrue(probe.offline)
        probe.reset()
        assertFalse(probe.offline)
        assertEquals(0, probe.consecutiveFailures)
    }

    @Test
    fun loopbackHostsAreTaggedLocal() {
        assertTrue(isLoopbackHost("http://127.0.0.1:3080"))
        assertTrue(isLoopbackHost("http://localhost:3080"))
        assertTrue(isLoopbackHost("HTTPS://127.0.0.1:3080"))
        assertFalse(isLoopbackHost("https://dsh.example.com"))
        assertFalse(isLoopbackHost("http://192.168.1.20:3080"))

        assertEquals("本机", instanceBadge("http://127.0.0.1:3080"))
        assertEquals("远程", instanceBadge("https://dsh.example.com"))
    }
}
