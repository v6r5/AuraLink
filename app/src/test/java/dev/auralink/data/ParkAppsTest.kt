package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.11.3 外部应用入口纯逻辑测试（ADR 0009）。 */
class ParkAppsTest {

    private val goodUrl = "https://github.com/o/r/releases/download/v1.0.0/app-arm64-v8a.apk"
    private val sha = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"

    private fun release(vararg abis: ParkAbi) = ParkRelease("1.0.0", abis.associateBy { it.abi })

    private fun abi(name: String = "arm64-v8a", url: String = goodUrl) =
        ParkAbi(abi = name, url = url, size = 1000L, sha256 = sha)

    @Test
    fun `下载白名单只放行 github releases 的 https`() {
        assertTrue(isAllowedUrl(goodUrl))
        assertFalse(isAllowedUrl("http://github.com/o/r/releases/download/v1/a.apk"))
        assertFalse(isAllowedUrl("https://evil.com/o/r/releases/download/v1/a.apk"))
        assertFalse(isAllowedUrl("https://github.com/o/r/archive/v1.zip"))
    }

    @Test
    fun `sha256 长度不对一律不匹配`() {
        assertTrue(verifySha256(sha.uppercase(), sha))
        assertFalse(verifySha256("", ""))
        assertFalse(verifySha256("a".repeat(63), "a".repeat(63)))
        assertFalse(verifySha256(sha, "b".repeat(64)))
    }

    @Test
    fun `存储预检要求可用空间至少两倍体积`() {
        assertTrue(storageOk(2000L, 1000L))
        assertFalse(storageOk(1999L, 1000L))
        assertFalse(storageOk(0L, 1000L))
        assertFalse(storageOk(1000L, 0L))
    }

    @Test
    fun `ABI 选择按设备顺序取首个可用`() {
        val rel = release(abi("arm64-v8a"), abi("x86_64"))
        assertEquals("arm64-v8a", chooseAbi(listOf("arm64-v8a", "x86_64"), rel).getOrNull()?.abi)
        assertEquals("x86_64", chooseAbi(listOf("x86_64"), rel).getOrNull()?.abi)
        assertTrue(chooseAbi(listOf("mips"), rel).exceptionOrNull() is ParkFailure.UnsupportedAbi)
    }

    @Test
    fun `清单解析拒绝缺字段与非法 JSON`() {
        assertTrue(runCatching { parseRelease("not json") }.exceptionOrNull() is ParkFailure)
        assertTrue(runCatching { parseRelease("{\"abis\":{}}") }.exceptionOrNull() is ParkFailure)
        assertTrue(runCatching { parseRelease("{\"version\":\"1\",\"abis\":{\"arm64-v8a\":{\"url\":\"\"}}}") }.exceptionOrNull() is ParkFailure)
    }

    @Test
    fun `清单解析成功时保留 abi 元数据`() {
        val json = "{\"version\":\"2.1.0\",\"abis\":{\"arm64-v8a\":{\"url\":\"" + goodUrl + "\",\"size\":123,\"sha256\":\"" + sha + "\"}}}"
        val rel = parseRelease(json)
        assertEquals("2.1.0", rel.version)
        assertEquals(123L, rel.abis["arm64-v8a"]?.size)
        assertEquals("arm64-v8a", rel.abis["arm64-v8a"]?.abi)
    }

    @Test
    fun `状态文案区分四态`() {
        assertEquals("未安装", ParkState.NotInstalled.describe())
        assertTrue(ParkState.Downloading(42).describe().contains("42"))
        assertEquals("安装中…", ParkState.Installing.describe())
        assertEquals("炸了", ParkState.Error("X", "炸了").describe())
        assertTrue(ParkState.Error("INSTALL_FAILED").describe().contains("INSTALL_FAILED"))
    }

    @Test
    fun `体积格式化对 0 与非 0 都给可读结果`() {
        assertEquals("未知大小", formatParkSize(0L))
        assertTrue(formatParkSize(5L * 1024 * 1024).endsWith("MB"))
        assertTrue(formatParkSize(2048L).endsWith("KB"))
    }
}
