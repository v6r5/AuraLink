package dev.auralink.zhiyao

data class ZhiyaoSendResult(
    val userMessage: ZhiyaoMessage,
    val assistantMessage: ZhiyaoMessage,
    val candidates: List<ZhiyaoMemory>
)

/** 对话主链路：写消息 → 规则抽取候选 → 生成回复 → 写回复；不调用模型。 */
class ZhiyaoConversationService(
    private val repository: ZhiyaoRepository,
    private val companion: ZhiyaoCompanion = ZhiyaoCompanion()
) {
    suspend fun send(text: String): ZhiyaoSendResult {
        val cleaned = text.trim()
        require(cleaned.isNotEmpty()) { "消息不能为空" }

        val userMessage = repository.addMessage("user", cleaned)
        val extracted = ZhiyaoExtractor.extract(cleaned)
        val candidates = if (extracted.isEmpty()) {
            emptyList()
        } else {
            repository.addCandidates(extracted, userMessage.id)
        }
        val confirmed = repository.memories().filter { it.status == ZhiyaoMemoryStatus.CONFIRMED }
        val reply = companion.reply(cleaned, confirmed, extracted)
        val assistant = repository.addMessage("assistant", reply, candidates.map { it.id })
        return ZhiyaoSendResult(userMessage, assistant, candidates)
    }
}
