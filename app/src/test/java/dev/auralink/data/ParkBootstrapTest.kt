package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.3 壳 → 环境 → 二选一 纯逻辑测试。 */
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
    fun `二选一默认原生，未知键回退默认`() {
        assertEquals(ParkRootChoice.USE_NOW, ParkRootChoice.DEFAULT)
        assertEquals(ParkRootChoice.USE_NOW, ParkRootChoice.byKey(null))
        assertEquals(ParkRootChoice.USE_NOW, ParkRootChoice.byKey("basic"))
        assertEquals(ParkRootChoice.FULL, ParkRootChoice.byKey("full"))
        assertEquals(ParkRootChoice.USE_NOW, ParkRootChoice.byKey("bogus"))
    }

    @Test
    fun `末段只剩原生与完整版两项`() {
        // 用户要求（2026-12-23）：只留原生与完整版，基础版已删除。
        assertEquals(2, ParkRootChoice.entries.size)
        assertEquals(listOf("use_now", "full"), ParkRootChoice.entries.map { it.key })
        assertTrue(ParkRootChoice.entries.none { it.key == "basic" })
        assertTrue(ParkRootChoice.entries.all { it.label.isNotBlank() })
        assertEquals(ParkRootChoice.USE_NOW, ParkRootChoice.entries.first())
    }

    @Test
    fun `原生不装任何附加包，完整版装全部内置包`() {
        val native = ParkTiers.plan(ParkRootChoice.USE_NOW, listOf("a", "b"))
        assertTrue(native.installable)
        assertTrue(native.installs.isEmpty())

        val missing = ParkTiers.plan(ParkRootChoice.FULL, emptyList())
        assertEquals(false, missing.installable)
        assertEquals(ParkTiers.NO_MANIFEST, missing.unavailableReason)

        val full = ParkTiers.plan(ParkRootChoice.FULL, listOf("a", "b"))
        assertTrue(full.installable)
        assertEquals(listOf("a", "b"), full.installs)
    }
}
