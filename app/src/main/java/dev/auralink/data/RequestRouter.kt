package dev.auralink.data

/**
 * 请求路由判定（纯逻辑，无 Android 依赖，可 JVM 单测）。
 *
 * 只回答「用哪个契约端点 / 哪个 capability / 什么作用域 / 要不要人工确认」。
 * 不执行请求，不维护任务状态，不写记忆。见 docs/SPEC-multi-agent-routing-v0.1.md。
 */
enum class RouteType { CHAT, TEXT, QUERY_MEMORY, QUERY_FILE, SIMPLE_FILE, CODE_ADVICE, CODE_CHANGE, PROFESSIONAL, HIGH_RISK, CLARIFY }

enum class ConfirmKind { NONE, PATH_CONFIRM, APPROVAL_DECISION }

/**
 * FR-5：clarify 时展示给用户的可选意图。
 * intent 供程序判定，label 是一句人话供 UI 渲染，routeType 表示选中后走向哪类判定。
 */
data class ClarifyOption(
    val intent: String,
    val label: String,
    val routeType: RouteType
)

data class RouteInput(
    val text: String,
    val attachmentCount: Int = 0,
    /** 已探测的宿主能力 id；空集表示未探测，不据此拦截。 */
    val capabilities: Set<String> = emptySet()
)

data class RouteDecision(
    val type: RouteType,
    val endpoint: String?,
    val capability: String?,
    val authScope: String?,
    val requiresApproval: Boolean,
    val confirmKind: ConfirmKind,
    val ruleId: String,
    val reason: String,
    val capabilityAvailable: Boolean,
    /** FR-5：仅 CLARIFY 结果给出可选项；其余结果为空列表，不静默猜测。 */
    val clarifyOptions: List<ClarifyOption> = emptyList()
) {

    /** FR-5：返回本次判定给出的候选意图（非 CLARIFY 结果为空列表）。 */
    fun clarifyCandidates(): List<ClarifyOption> = clarifyOptions

    /**
     * FR-5：CLARIFY 时给用户的一句可选提示；非 CLARIFY 或无候选返回 null。
     * 只描述候选，不替用户选，也不改判定。
     */
    fun clarifyHint(): String? {
        if (type != RouteType.CLARIFY || clarifyOptions.isEmpty()) return null
        return "意图不明确，可选：" + clarifyOptions.joinToString("；") { it.label }
    }

    /**
     * FR-2：执行前让用户看清「发到哪 / 什么作用域 / 要不要确认」。
     * 只格式化本判定的字段，不推断能力，不改语义。
     */
    fun summary(): String = buildString {
        append(endpoint ?: type.name)
        authScope?.let { append(" · 作用域 ").append(it) }
        when (confirmKind) {
            ConfirmKind.APPROVAL_DECISION -> append(" · 需审批确认")
            ConfirmKind.PATH_CONFIRM -> append(" · 需确认目标路径")
            ConfirmKind.NONE -> Unit
        }
        if (!capabilityAvailable && capability != null) {
            append(" · 能力 ").append(capability).append(" 不可用")
        }
    }
}

object RequestRouter {

    /** FR-5：空输入或意图未识别时给出的三项默认候选（闲聊 / 查记忆 / 找文件）。 */
    private val defaultClarifyOptions: List<ClarifyOption> = listOf(
        ClarifyOption("chat", "先聊两句（不发请求）", RouteType.CHAT),
        ClarifyOption("query_memory", "问记忆 / 历史", RouteType.QUERY_MEMORY),
        ClarifyOption("query_file", "查文件 / 目录", RouteType.QUERY_FILE)
    )

    /** FR-5：意图族 → 候选（intent / 人话标签 / 对应 RouteType），供冲突时按命中族生成选项。 */
    private val familyOptions: Map<String, ClarifyOption> = mapOf(
        "professional" to ClarifyOption("professional", "专业任务（小说 / 绘图 / 视频）", RouteType.PROFESSIONAL),
        "code" to ClarifyOption("code_change", "改代码 / 开发任务", RouteType.CODE_CHANGE),
        "filewrite" to ClarifyOption("simple_file", "生成文件 / 整理导出", RouteType.SIMPLE_FILE),
        "memory" to ClarifyOption("query_memory", "问记忆 / 历史", RouteType.QUERY_MEMORY),
        "filefind" to ClarifyOption("query_file", "查文件 / 目录", RouteType.QUERY_FILE),
        "text" to ClarifyOption("text", "文本处理（总结 / 翻译 / 改写）", RouteType.TEXT)
    )

    private val highRisk = listOf(
        "删除", "删掉", "清空", "覆盖", "合并", "发布", "凭证", "token",
        "密钥", "启动脚本", "系统配置", "卸载", "回滚"
    )
    private val professionalHint = listOf("小说", "章节", "大纲", "绘图", "画图", "视频", "分镜", "软件")
    private val writeHint = listOf("修改", "修复", "实现", "开发", "重构", "提pr", "提 pr", "提交", "补丁", "派活")
    private val codeHint = listOf("代码", "函数", "报错", "堆栈", "编译", "单测", "bug", "异常")
    private val fileWriteHint = listOf("整理成", "导出", "转换", "重命名", "生成表格", "汇总成")
    private val memoryHint = listOf("之前", "上次", "我记得", "偏好", "设置过", "历史", "风格")
    private val fileFindHint = listOf("找一下", "在哪", "哪个文件", "查找文件", "列出文件")
    private val textHint = listOf("总结", "翻译", "改写", "起标题", "文案", "润色", "摘要")

    private fun has(text: String, keys: List<String>) = keys.any { text.contains(it) }

    fun route(input: RouteInput): RouteDecision {
        val text = input.text.trim().lowercase()
        if (text.isEmpty()) return clarify("空输入", defaultClarifyOptions)

        // R1：高风险关键词只作提示；最终门禁由端点元数据（authScope=write + writable）确认。
        if (has(text, highRisk)) {
            return RouteDecision(
                type = RouteType.HIGH_RISK,
                endpoint = "POST /tasks/{taskId}/actions",
                capability = "tasks",
                authScope = "write",
                requiresApproval = true,
                confirmKind = ConfirmKind.APPROVAL_DECISION,
                ruleId = "R1",
                reason = "命中高风险提示词；须由 /approvals 决策二次确认",
                capabilityAvailable = available(input, "tasks")
            )
        }

        // R4 优先：问「我之前/上次/我记得…」是检索意图，句中的领域名词只是检索对象，不升级为专业任务。
        if (has(text, memoryHint) && !has(text, writeHint)) {
            return decision(RouteType.QUERY_MEMORY, "GET /memory", "memory", "read", "R4", "问历史/偏好/知识；回答须带来源", input)
        }

        // 先归族，再判冲突；同族多命中按更强意图取一。
        val families = linkedSetOf<String>()
        if (has(text, professionalHint)) families += "professional"
        if (has(text, writeHint)) families += "code"
        if (has(text, codeHint)) families += "code"
        if (has(text, fileWriteHint)) families += "filewrite"
        if (has(text, memoryHint)) families += "memory"
        if (has(text, fileFindHint)) families += "filefind"
        if (has(text, textHint)) families += "text"

        // 冲突时按命中族生成候选：一族一项，顺序即命中顺序。
        if (families.size > 1) return clarify(
            "多意图冲突：" + families.joinToString("/"),
            families.mapNotNull { familyOptions[it] }
        )

        return when (families.firstOrNull()) {
            null -> RouteDecision(
                type = RouteType.CHAT, endpoint = null, capability = null, authScope = null,
                requiresApproval = false, confirmKind = ConfirmKind.NONE, ruleId = "R7",
                reason = "无工具需求、非敏感", capabilityAvailable = true
            )
            "text" -> RouteDecision(
                type = RouteType.TEXT, endpoint = null, capability = null, authScope = null,
                requiresApproval = false, confirmKind = ConfirmKind.NONE, ruleId = "R7",
                reason = "文本处理，本机完成", capabilityAvailable = true
            )
            "memory" -> decision(RouteType.QUERY_MEMORY, "GET /memory", "memory", "read", "R4", "问历史/偏好/知识；回答须带来源", input)
            "filefind" -> decision(RouteType.QUERY_FILE, "GET /files/list", "files", "read", "R5", "找文件", input)
            "filewrite" -> RouteDecision(
                type = RouteType.SIMPLE_FILE,
                endpoint = "POST /dispatch",
                capability = "dispatch",
                authScope = "write",
                requiresApproval = false,
                confirmKind = ConfirmKind.PATH_CONFIRM,
                ruleId = "R3",
                reason = "授权目录写入；执行前显示目标路径与撤销方式",
                capabilityAvailable = available(input, "dispatch")
            )
            "professional" -> decision(RouteType.PROFESSIONAL, "POST /dispatch", "dispatch", "write", "R6", "专业任务派活", input)
            "code" -> if (has(text, writeHint)) {
                decision(RouteType.CODE_CHANGE, "POST /dispatch", "dispatch", "write", "R6", "改码派活；回执后进待审批", input)
            } else {
                decision(RouteType.CODE_ADVICE, "GET /tasks/{taskId}", "tasks", "read", "R2", "只读代码上下文", input)
            }
            else -> clarify("未识别意图", defaultClarifyOptions)
        }
    }

    private fun available(input: RouteInput, capability: String): Boolean =
        input.capabilities.isEmpty() || input.capabilities.contains(capability)

    private fun decision(
        type: RouteType, endpoint: String, capability: String, scope: String,
        ruleId: String, reason: String, input: RouteInput
) = RouteDecision(
        type = type, endpoint = endpoint, capability = capability, authScope = scope,
        requiresApproval = false, confirmKind = ConfirmKind.NONE, ruleId = ruleId,
        reason = reason, capabilityAvailable = available(input, capability)
)

    private fun clarify(reason: String, options: List<ClarifyOption> = emptyList()) = RouteDecision(
        type = RouteType.CLARIFY, endpoint = null, capability = null, authScope = null,
        requiresApproval = false, confirmKind = ConfirmKind.NONE, ruleId = "R8",
        reason = reason, capabilityAvailable = true, clarifyOptions = options
)
}
