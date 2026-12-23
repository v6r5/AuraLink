package dev.auralink.zhiyao

/** 规则型记忆抽取（M1 不引入模型抽取，避免未审的模型写入）。 */
object ZhiyaoExtractor {
    private data class Rule(
        val regex: Regex,
        val category: ZhiyaoMemoryCategory,
        val confidence: Double
    )

    private val rules = listOf(
        Rule(
            Regex("(?:请)?(?:记住|记一下|帮我记住|别忘了)[：:，,]?\\s*(.{2,120})"),
            ZhiyaoMemoryCategory.FACT,
            0.92
        ),
        Rule(
            Regex("我(?:很)?(?:喜欢|爱|讨厌|不喜欢|习惯|希望)([^。！？!?\\n]{2,80})"),
            ZhiyaoMemoryCategory.PREFERENCE,
            0.76
        ),
        Rule(
            Regex("我(?:叫|的名字是)([^。！？!?\\n]{1,30})"),
            ZhiyaoMemoryCategory.IDENTITY,
            0.95
        ),
        Rule(
            Regex("(?:以后|今后|从今天起)([^。！？!?\\n]{2,100})"),
            ZhiyaoMemoryCategory.ROUTINE,
            0.80
        ),
        Rule(
            Regex("我的([^。！？!?\\n]{2,60})(?:是|在)([^。！？!?\\n]{1,60})"),
            ZhiyaoMemoryCategory.FACT,
            0.66
        )
    )

    fun extract(text: String): List<ExtractedMemory> {
        val sentences = text.split(Regex("[。！？!?\\n]")).map { it.trim() }.filter { it.isNotEmpty() }
        val out = LinkedHashMap<String, ExtractedMemory>()
        for (sentence in sentences) {
            for (rule in rules) {
                val match = rule.regex.find(sentence) ?: continue
                val raw = buildString {
                    for (i in 1..match.groupValues.lastIndex) {
                        if (match.groupValues[i].isNotEmpty()) append(match.groupValues[i])
                    }
                }
                val content = normalize(raw)
                if (content.length < 2) continue
                val key = content.replace(Regex("\\s+"), "").lowercase()
                if (!out.containsKey(key)) {
                    out[key] = ExtractedMemory(content, rule.category, rule.confidence)
                }
            }
        }
        return out.values.toList()
    }

    private fun normalize(raw: String): String = raw
        .trim()
        .trim('，', ',', '：', ':', '；', ';', '。', '.', '！', '!', '？', '?')
        .replace(Regex("\\s+"), " ")
        .take(160)
}
