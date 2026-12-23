package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestRouterTest {

    private fun route(text: String, caps: Set<String> = emptySet()) =
        RequestRouter.route(RouteInput(text = text, capabilities = caps))

    @Test
    fun emptyInputAsksForClarification() {
        val d = route("   ")
        assertEquals(RouteType.CLARIFY, d.type)
        assertEquals("R8", d.ruleId)
    }

    @Test
    fun plainChatHasNoEndpoint() {
        val d = route("你好")
        assertEquals(RouteType.CHAT, d.type)
        assertEquals("R7", d.ruleId)
        assertNull(d.endpoint)
        assertNull(d.capability)
        assertNull(d.authScope)
        assertEquals(ConfirmKind.NONE, d.confirmKind)
        assertFalse(d.requiresApproval)
    }

    @Test
    fun textProcessingStaysLocal() {
        val d = route("帮我总结这段话")
        assertEquals(RouteType.TEXT, d.type)
        assertNull(d.endpoint)
    }

    @Test
    fun memoryQuestionReadsMemoryWithSource() {
        val d = route("我之前定的小说风格是什么")
        assertEquals(RouteType.QUERY_MEMORY, d.type)
        assertEquals("GET /memory", d.endpoint)
        assertEquals("memory", d.capability)
        assertEquals("read", d.authScope)
        assertEquals("R4", d.ruleId)
    }

    @Test
    fun fileLookupUsesFilesList() {
        val d = route("找一下上周的报告在哪")
        assertEquals(RouteType.QUERY_FILE, d.type)
        assertEquals("GET /files/list", d.endpoint)
        assertEquals("read", d.authScope)
    }

    @Test
    fun codeQuestionIsReadOnly() {
        val d = route("这个函数为什么报错")
        assertEquals(RouteType.CODE_ADVICE, d.type)
        assertEquals("GET /tasks/{taskId}", d.endpoint)
        assertEquals("read", d.authScope)
        assertFalse(d.requiresApproval)
    }

    @Test
    fun codeChangeDispatchesWithoutApprovalGate() {
        val d = route("修复这个 bug 并提 PR")
        assertEquals(RouteType.CODE_CHANGE, d.type)
        assertEquals("POST /dispatch", d.endpoint)
        assertEquals("write", d.authScope)
        assertFalse(d.requiresApproval)
        assertEquals(ConfirmKind.NONE, d.confirmKind)
    }

    @Test
    fun professionalTaskDispatches() {
        val d = route("帮我写小说大纲")
        assertEquals(RouteType.PROFESSIONAL, d.type)
        assertEquals("POST /dispatch", d.endpoint)
    }

    @Test
    fun fileWriteNeedsPathConfirmation() {
        val d = route("把人物设定整理成一个总表")
        assertEquals(RouteType.SIMPLE_FILE, d.type)
        assertEquals(ConfirmKind.PATH_CONFIRM, d.confirmKind)
        assertEquals("write", d.authScope)
        assertFalse(d.requiresApproval)
    }

    @Test
    fun highRiskRequiresApprovalDecision() {
        for (text in listOf("删掉这个文件", "合并到主分支", "修改启动脚本", "导出 token")) {
            val d = route(text)
            assertEquals(text, RouteType.HIGH_RISK, d.type)
            assertEquals("R1", d.ruleId)
            assertTrue(text, d.requiresApproval)
            assertEquals(text, ConfirmKind.APPROVAL_DECISION, d.confirmKind)
            assertEquals(text, "write", d.authScope)
        }
    }

    @Test
    fun conflictOfTwoFamiliesAsksForClarification() {
        val d = route("总结一下并翻译，然后找一下文件")
        assertEquals(RouteType.CLARIFY, d.type)
        assertNull(d.endpoint)
    }

    @Test
    fun capabilityGateMarksUnavailable() {
        val blocked = route("帮我写小说大纲", caps = setOf("tasks"))
        assertFalse(blocked.capabilityAvailable)
        val ok = route("帮我写小说大纲", caps = setOf("dispatch"))
        assertTrue(ok.capabilityAvailable)
    }

    @Test
    fun unknownCapabilitiesDoNotBlock() {
        val d = route("我之前定的小说风格是什么", caps = emptySet())
        assertTrue(d.capabilityAvailable)
    }

    @Test
    fun highRiskWinsOverOtherIntents() {
        val d = route("修复代码后合并到主分支")
        assertEquals(RouteType.HIGH_RISK, d.type)
    }

    @Test
    fun summaryShowsEndpointScopeAndConfirmRequirement() {
        assertEquals("POST /tasks/{taskId}/actions · 作用域 write · 需审批确认", route("删掉这个文件").summary())
        assertEquals("POST /dispatch · 作用域 write · 需确认目标路径", route("把设定整理成总表").summary())
        assertEquals("GET /memory · 作用域 read", route("我之前定的小说风格").summary())
        assertEquals("CHAT", route("你好").summary())
    }

    @Test
    fun summaryMarksUnavailableCapability() {
        val d = route("帮我写小说大纲", caps = setOf("tasks"))
        assertEquals("POST /dispatch · 作用域 write · 能力 dispatch 不可用", d.summary())
    }

    @Test
    fun emptyInputClarifyOffersThreeCandidates() {
        val d = route("   ")
        assertEquals(RouteType.CLARIFY, d.type)
        val candidates = d.clarifyCandidates()
        assertTrue(candidates.isNotEmpty())
        assertEquals(3, candidates.size)
    }

    @Test
    fun conflictClarifyCandidatesMatchHitIntentsOnly() {
        // 「总结/翻译」归 text 族，「找一下」归 filefind 族，正好命中两族。
        val d = route("总结一下并翻译，然后找一下文件")
        assertEquals(RouteType.CLARIFY, d.type)
        val candidates = d.clarifyCandidates()
        assertEquals(2, candidates.size)
        assertEquals(setOf("text", "query_file"), candidates.map { it.intent }.toSet())
        assertEquals(setOf(RouteType.TEXT, RouteType.QUERY_FILE), candidates.map { it.routeType }.toSet())
    }

    @Test
    fun nonClarifyResultHasNoCandidates() {
        assertTrue(route("你好").clarifyCandidates().isEmpty())
        assertTrue(route("找一下上周的报告在哪").clarifyCandidates().isEmpty())
    }

    @Test
    fun emptyInputCandidatesAreNonBlankAndActionable() {
        val options = route("   ").clarifyCandidates()
        assertEquals(3, options.size)
        assertTrue(options.none { it.label.isBlank() || it.intent.isBlank() })
    }

    @Test
    fun conflictingTextAndCodeAsksForChoice() {
        // 「总结」= 文本意图，「代码」= 代码意图 → 多意图冲突，必须让用户选。
        val d = route("总结这段代码")
        assertEquals(RouteType.CLARIFY, d.type)
        assertNull(d.endpoint)
        assertEquals(setOf("text", "code_change"), d.clarifyCandidates().map { it.intent }.toSet())
    }

    @Test
    fun clarifyHintListsLabelsOnlyForClarify() {
        val hint = route("总结这段代码").clarifyHint()
        assertTrue(hint != null)
        assertTrue(hint!!.startsWith("意图不明确，可选："))
        assertTrue(hint.contains("文本处理"))
        assertTrue(hint.contains("改代码"))
        assertNull(route("你好").clarifyHint())
        assertNull(route("删掉这个文件").clarifyHint())
    }

    @Test
    fun memoryPhrasingWinsOverCodeIntent() {
        // 含「上次」(记忆) 且不含写意图 → R4 记忆检索优先，不算冲突。
        val d = route("上次那个报错")
        assertEquals(RouteType.QUERY_MEMORY, d.type)
        assertEquals("GET /memory", d.endpoint)
    }
}
