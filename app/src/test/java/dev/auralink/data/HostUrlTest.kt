package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HostUrlTest {
    private fun ok(raw: String): String {
        val result = HostUrl.check(raw)
        assertTrue("$raw should be accepted but was $result", result is HostUrl.Check.Ok)
        return (result as HostUrl.Check.Ok).baseUrl
    }

    private fun rejected(raw: String): String {
        val result = HostUrl.check(raw)
        assertTrue("$raw should be rejected but was $result", result is HostUrl.Check.Rejected)
        return (result as HostUrl.Check.Rejected).reason
    }

    @Test
    fun loopbackHttpIsAllowed() {
        assertEquals("http://127.0.0.1:3080", ok("http://127.0.0.1:3080"))
        assertEquals("http://localhost:3080", ok("localhost:3080"))
        assertEquals("http://127.0.0.1", ok("127.0.0.1/"))
        assertEquals("http://[::1]:3080", ok("http://[::1]:3080"))
    }

    @Test
    fun httpsIsAllowedForRemoteHosts() {
        assertEquals("https://host.example.com", ok("https://host.example.com"))
        assertEquals("https://host.example.com:8443", ok("https://host.example.com:8443/"))
    }

    @Test
    fun remotePlainHttpIsRejected() {
        val reason = rejected("http://192.168.1.5:3080")
        assertTrue(reason.contains("https"))
        assertTrue(rejected("192.168.1.5:3080").contains("https"))
    }

    @Test
    fun emptyOrMalformedIsRejected() {
        rejected("")
        rejected("   ")
        rejected("http://")
        rejected("http://127.0.0.1:3080/host-adapter/v1")
        rejected("http://127.0.0.1:3080?token=abc")
    }

    @Test
    fun originKeepsSchemeHostAndEffectivePort() {
        assertEquals("http://127.0.0.1:3080", HostUrl.origin("http://127.0.0.1:3080"))
        assertEquals("https://host.example.com:443", HostUrl.origin("https://host.example.com"))
        assertEquals("https://host.example.com:8443", HostUrl.origin("https://host.example.com:8443/"))
        // 被 HostUrl 拒绝的地址也要能算出同源键，避免换线路时同源判断失效。
        assertEquals("http://192.168.1.5:80", HostUrl.origin("http://192.168.1.5"))
    }
}

