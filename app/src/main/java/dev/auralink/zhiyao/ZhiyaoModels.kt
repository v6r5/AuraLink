package dev.auralink.zhiyao

/** 知遥 M1 领域模型：本地对话与记忆；不复制宿主记忆库，只保存伴侣域补充数据。 */
enum class ZhiyaoMemoryStatus { CANDIDATE, CONFIRMED, REJECTED, DELETED }

enum class ZhiyaoMemoryCategory(val label: String) {
    PREFERENCE("偏好"),
    IDENTITY("身份"),
    RELATIONSHIP("关系"),
    ROUTINE("习惯"),
    FACT("事实"),
    OTHER("其他")
}

data class ZhiyaoMemory(
    val id: String,
    val content: String,
    val category: ZhiyaoMemoryCategory,
    val status: ZhiyaoMemoryStatus,
    val confidence: Double,
    val sourceType: String,
    val sourceId: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
)

data class ZhiyaoMessage(
    val id: String,
    val role: String,
    val content: String,
    val createdAt: Long,
    val memoryIds: List<String> = emptyList()
)

data class ExtractedMemory(
    val content: String,
    val category: ZhiyaoMemoryCategory,
    val confidence: Double
)
