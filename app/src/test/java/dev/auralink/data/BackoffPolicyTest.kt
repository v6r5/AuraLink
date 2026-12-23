package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackoffPolicyTest {
    @Test fun `delay grows exponentially and caps`() {
        assertEquals(0L, BackoffPolicy.delayMs(0))
        assertEquals(1000L, BackoffPolicy.delayMs(1))
        assertEquals(2000L, BackoffPolicy.delayMs(2))
        assertEquals(4000L, BackoffPolicy.delayMs(3))
        assertEquals(16000L, BackoffPolicy.delayMs(5))
        assertEquals(30000L, BackoffPolicy.delayMs(6))
        assertEquals(30000L, BackoffPolicy.delayMs(20))
    }

    @Test fun `delay is monotonic`() {
        var prev = -1L
        for (n in 0..12) {
            val d = BackoffPolicy.delayMs(n)
            assertTrue(d >= prev)
            prev = d
        }
    }

    @Test fun `connectivity failure classification`() {
        assertTrue(BackoffPolicy.isConnectivityFailure(null))
        assertTrue(BackoffPolicy.isConnectivityFailure(0))
        assertTrue(BackoffPolicy.isConnectivityFailure(500))
        assertTrue(BackoffPolicy.isConnectivityFailure(503))
        assertFalse(BackoffPolicy.isConnectivityFailure(401))
        assertFalse(BackoffPolicy.isConnectivityFailure(404))
        assertFalse(BackoffPolicy.isConnectivityFailure(200))
    }

    @Test fun `offline threshold and counters`() {
        assertFalse(BackoffPolicy.shouldMarkOffline(1))
        assertTrue(BackoffPolicy.shouldMarkOffline(2))
        assertEquals(0, BackoffPolicy.nextFailuresAfterSuccess())
        assertEquals(1, BackoffPolicy.nextFailuresAfterFailure(0))
        assertEquals(2, BackoffPolicy.nextFailuresAfterFailure(1))
    }
}
