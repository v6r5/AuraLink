package dev.auralink.zhiyao

/**
 * M1 本地陪伴回复器。
 *
 * 不伪造模型能力：当前没有接入模型时，只做规则型回应与记忆确认引导。
 * 模型流式对话作为 M1.3 的未完成项记录在 SPEC 中。
 */
class ZhiyaoCompanion {
    fun reply(
        text: String,
        memories: List<ZhiyaoMemory>,
        candidates: List<ExtractedMemory>
    ): String {
        val trimmed = text.trim()
        val relevant = memories.firstOrNull { overlap(it.content, trimmed) >= 2 }

        if (candidates.isNotEmpty()) {
            val first = candidates.first()
            return buildString {
                append("我听到一件值得留下的事：")
                append(first.content)
                append("。我先放进候选记忆，等你确认后才会长期保留。")
                if (relevant != null) {
                    append("\n我还记得：")
                    append(relevant.content)
                    append("。")
                }
            }
        }

        if (trimmed.contains("你好") || trimmed.contains("嗨") || trimmed.contains("在吗")) {
            return "我在。今天想先聊聊，还是想让我帮你记下一件事？"
        }

        if (trimmed.contains("记得") || trimmed.contains("记忆")) {
            return if (relevant != null) {
                "我记得这条：${relevant.content}。如果它过时了，你可以在记忆页编辑或删除。"
            } else {
                "我还没有相关的长期记忆。你可以直接说「记住……」，我会先放候选，等你确认。"
            }
        }

        if (trimmed.endsWith("?") || trimmed.endsWith("？") ||
            trimmed.contains("为什么") || trimmed.contains("怎么") || trimmed.contains("是什么")
        ) {
            return "这个问题需要接上模型后才能认真回答。当前是本地模式，我先把你的问题留在对话里，不编造答案。"
        }

        return buildString {
            append("我在听：")
            append(trimmed.take(80))
            append("。")
            append(if (relevant != null) "这让我想起：${relevant.content}。" else "如果这件事值得长期记住，说「记住」加一句话，我会生成候选。")
        }
    }

    private fun overlap(memory: String, text: String): Int {
        val chars = memory.filter { it.isLetterOrDigit() }.toSet()
        return text.filter { it.isLetterOrDigit() }.count { chars.contains(it) }
    }
}
