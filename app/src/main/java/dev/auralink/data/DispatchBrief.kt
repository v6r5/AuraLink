package dev.auralink.data

/**
 * 派活「目标书」字段规范（v0.12）。
 *
 * 依据：docs/SPEC-v0.12.md；方法来源 khazix-skills/leader 的「目标七问」。
 * 纯逻辑、无 Android 依赖，可在 JVM 单测里钉住；目标书最终仍以 goal 纯文本提交，
 * 契约与适配层都不变（见 SPEC-v0.12 NFR-2）。
 *
 * 三条规则：
 * 1. 只有「目的 / 完成态 / 验收证据」必填，其余四项留空时不写进目标书（不伪造）；
 * 2. 组合后的全文不得超过 LIMIT（对齐适配层 MAX_GOAL_CHARS=2000）；
 * 3. 字段值一律来自用户输入，本类不做任何自动补全或猜测。
 */
data class BriefFields(
    val purpose: String = "",
    val doneWhen: String = "",
    val evidence: String = "",
    val antiCheat: String = "",
    val boundaries: String = "",
    val tradeoffs: String = "",
    val unknowns: String = ""
)

/** 单字段规格：UI 渲染与纯逻辑共用同一份定义，避免两边各写一套。 */
data class BriefFieldSpec(
    val key: String,
    val label: String,
    val hint: String,
    val required: Boolean,
    val maxChars: Int
)

object DispatchBrief {

    /** 目标书全文上限（与适配层 MAX_GOAL_CHARS 一致）。 */
    const val LIMIT = 2000

    /** 任务标题上限：只取「目的」首行，避免把整段目标书塞进会话名。 */
    const val TITLE_LIMIT = 48

    val SPECS: List<BriefFieldSpec> = listOf(
        BriefFieldSpec("purpose", "1 目的（为什么干）", "遇到岔路口时靠这句自己判断", true, 300),
        BriefFieldSpec("doneWhen", "2 完成态（做到什么算完）", "具体到能一眼判断，如：5 张场景卡全部生成并通过自检", true, 300),
        BriefFieldSpec(
            "evidence", "3 验收证据（每行一条）", "要能贴出实际输出，不接受「做完了」", true, 400
        ),
        BriefFieldSpec("antiCheat", "4 反作弊（点名禁止的偷懒姿势）", "如：不许跳过测试 / mock 被测对象 / 删断言", false, 300),
        BriefFieldSpec("boundaries", "5 地界（可动 / 不可动）", "如：只改 docs/，不碰 app/ 与契约 JSON", false, 300),
        BriefFieldSpec("tradeoffs", "6 取舍（冲突时先保什么）", "如：算得对 > 做得全 > 做得快", false, 200),
        BriefFieldSpec("unknowns", "7 未知（拿不准的写这里）", "写进待裁决清单、跳过做别的，不要硬闯", false, 300)
    )

    /** 按 key 取值；未知 key 返回空串（不抛异常，便于 UI 泛化绑定）。 */
    fun valueOf(fields: BriefFields, key: String): String = when (key) {
        "purpose" -> fields.purpose
        "doneWhen" -> fields.doneWhen
        "evidence" -> fields.evidence
        "antiCheat" -> fields.antiCheat
        "boundaries" -> fields.boundaries
        "tradeoffs" -> fields.tradeoffs
        "unknowns" -> fields.unknowns
        else -> ""
    }

    /** 写入一个字段：按规格截断；未知 key 原样返回。 */
    fun withField(fields: BriefFields, key: String, value: String): BriefFields {
        val max = SPECS.firstOrNull { it.key == key }?.maxChars ?: LIMIT
        val text = value.take(max)
        return when (key) {
            "purpose" -> fields.copy(purpose = text)
            "doneWhen" -> fields.copy(doneWhen = text)
            "evidence" -> fields.copy(evidence = text)
            "antiCheat" -> fields.copy(antiCheat = text)
            "boundaries" -> fields.copy(boundaries = text)
            "tradeoffs" -> fields.copy(tradeoffs = text)
            "unknowns" -> fields.copy(unknowns = text)
            else -> fields
        }
    }

    /** 七个字段全空。 */
    fun isEmpty(fields: BriefFields): Boolean = SPECS.all { valueOf(fields, it.key).isBlank() }

    /**
     * 组合成目标书纯文本。只包含非空段落，段落顺序固定，便于执行者按同一结构读。
     * 空字段不会产出占位文字（不伪造内容）。
     */
    fun compose(fields: BriefFields): String {
        val blocks = mutableListOf<String>()

        fun section(head: String, body: String) {
            val text = body.trim()
            if (text.isNotEmpty()) blocks += head + "\n" + text
        }

        fun bullets(head: String, body: String) {
            val lines = body.lineSequence()
                .map { it.trim().trimStart('-', '·', '*').trim() }
                .filter { it.isNotEmpty() }
                .toList()
            if (lines.isNotEmpty()) blocks += head + "\n" + lines.joinToString("\n") { "- " + it }
        }

        section("【目标】", fields.purpose)
        section("【完成态】", fields.doneWhen)
        bullets("【验收证据】", fields.evidence)
        bullets("【反作弊】", fields.antiCheat)
        section("【地界】", fields.boundaries)
        section("【取舍】", fields.tradeoffs)
        bullets("【待裁决】", fields.unknowns)
        return blocks.joinToString("\n\n")
    }

    /** 必填与长度问题；空列表才允许提交。 */
    fun issues(fields: BriefFields): List<String> {
        val text = compose(fields)
        if (text.isEmpty()) return listOf("目标书为空，至少填写「目的」")
        val out = mutableListOf<String>()
        for (spec in SPECS) {
            if (spec.required && valueOf(fields, spec.key).trim().isEmpty()) {
                out += "「" + spec.label + "」必填"
            }
        }
        if (text.length > LIMIT) {
            out += "目标书 " + text.length + " 字，超过 " + LIMIT + " 字上限，请精简"
        }
        return out
    }

    /** 建议项：不阻塞提交，只在 UI 以弱提示展示。 */
    fun suggestions(fields: BriefFields): List<String> {
        if (isEmpty(fields)) return emptyList()
        val out = mutableListOf<String>()
        if (fields.antiCheat.isBlank()) out += "建议补「反作弊」：点名禁止跳过测试 / mock 被测对象 / 删断言"
        if (fields.boundaries.isBlank()) out += "建议补「地界」：哪些文件可动、哪些不许碰"
        if (fields.tradeoffs.isBlank()) out += "建议补「取舍」：冲突时先保什么"
        if (fields.evidence.isNotBlank() && !looksCheckable(fields.evidence)) {
            out += "「验收证据」建议写成可复现命令或可核对产物，而不是「已完成」"
        }
        return out
    }

    /** 证据是否像「可核对的东西」：含命令/输出/测试/截图/日志，或带路径/后缀。 */
    private fun looksCheckable(text: String): Boolean {
        val markers = listOf("命令", "输出", "测试", "截图", "日志", "/", ".", "`", "exit")
        return markers.any { text.contains(it) }
    }

    /** 任务标题：目的首行截断；目的为空时退化为完成态；都为空则 null。 */
    fun title(fields: BriefFields): String? {
        val base = fields.purpose.trim().lineSequence().firstOrNull { it.isNotBlank() }
            ?: fields.doneWhen.trim().lineSequence().firstOrNull { it.isNotBlank() }
            ?: return null
        return base.trim().take(TITLE_LIMIT)
    }

    /** 剩余可用字数（可为负，表示超限）。 */
    fun remaining(fields: BriefFields): Int = LIMIT - compose(fields).length
}
