package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.3 壳 → 环境 → 三选一 纯逻辑测试。 */
class ParkBootstrapTest {

    private val shaA = "a".repeat(64)
    private val shaB = "b".repeat(64)

    private fun releaseJson(withEnvironment: Boolean): String {
        val abis = "{\"arm64-v8a\":{\"url\":\"https://github.com/o/r/releases/download/v1/app.apk\",\"size\":1024,\"sha256\":\"$shaA\"}}"
        if (!withEnvironment) return "{\"version\":\"1.2.0\",\"abis\":$abis}"
        val env = "{\"downloadUrl\":\"https://github.com/o/r/releases/download/v1/env.zip\",\"size\":2048,\"hash\":\"$shaB\",\"name\":\"运行环境\",\"description\":\"含运行时\"}"
        return "{\"version\":\"1.2.0\",\"abis\":$abis,\"environment\":$env}"
    }

    @Test
    fun `parseRelease 解析可选 environment 并回退别名`() {
        val release = parseRelease(releaseJson(true))
        assertEquals("1.2.0", release.version)
        val env = release.environment
        assertTrue(env != null)
        assertEquals("https://github.com/o/r/releases/download/v1/env.zip", env?.url)
        assertEquals(2048L, env?.size)
        assertEquals("运行环境", env?.label)
        assertEquals("含运行时", env?.note)
        assertEquals(shaB, env?.sha256)
    }

    @Test
    fun `parseRelease 未提供 environment 时为 null，不伪造`() {
        assertNull(parseRelease(releaseJson(false)).environment)
    }

    @Test
    fun `阶段推进：未装壳→安装壳；壳已装→下载环境；两者就绪→完成`() {
        assertEquals(ParkBootstrapStage.SHELL, ParkBootstrapStage.of(shellInstalled = false, environmentReady = false))
        assertEquals(ParkBootstrapStage.ENVIRONMENT, ParkBootstrapStage.of(shellInstalled = true, environmentReady = false))
        assertEquals(ParkBootstrapStage.DONE, ParkBootstrapStage.of(shellInstalled = true, environmentReady = true))
    }

    @Test
    fun `三选一默认立即使用，未知键回退默认`() {
        assertEquals(ParkRootChoice.USE_NOW, ParkRootChoice.DEFAULT)
        assertEquals(ParkRootChoice.USE_NOW, ParkRootChoice.byKey(null))
        assertEquals(ParkRootChoice.BASIC, ParkRootChoice.byKey("basic"))
        assertEquals(ParkRootChoice.FULL, ParkRootChoice.byKey("full"))
        assertEquals(ParkRootChoice.USE_NOW, ParkRootChoice.byKey("bogus"))
    }
}