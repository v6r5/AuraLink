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

/** 关系维度：与 docs/zhiyao/00-full-plan.md §3.3 同名，落库用 key。 */
enum class ZhiyaoRelationDimension(val key: String, val label: String) {
    TRUST("trust", "信任"),
    INTIMACY("intimacy", "亲密"),
    FAMILIARITY("familiarity", "熟悉"),
    COLLABORATION("collaboration", "协作"),
    EMOTIONAL_STABILITY("emotionalStability", "情绪稳定"),
    BOUNDARY_RESPECT("boundaryRespect", "边界尊重"),
    COMMUNICATION_QUALITY("communicationQuality", "沟通质量"),
    SHARED_EXPERIENCE("sharedExperience", "共同经历");

    companion object {
        fun fromKey(key: String): ZhiyaoRelationDimension? = entries.firstOrNull { it.key == key }
    }
}

/** 关系状态：8 维取值 0..1，只能由关系事件改写。 */
data class ZhiyaoRelationState(
    val values: Map<ZhiyaoRelationDimension, Double>,
    val updatedAt: Long,
    val version: Int
) {
    operator fun get(dimension: ZhiyaoRelationDimension): Double = values.getValue(dimension)
}

enum class ZhiyaoRelationEventType(val label: String) {
    FIRST_MEETING("初见"),
    MILESTONE("里程碑"),
    CONFLICT("冲突"),
    REPAIR("和好"),
    SHARED_GOAL("共同目标"),
    LEARNING("学习"),
    CREATION("共同创作"),
    BOUNDARY("边界"),
    MEMORY("记忆")
}

data class ZhiyaoRelationEvent(
    val id: String,
    val occurredAt: Long,
    val type: ZhiyaoRelationEventType,
    val title: String,
    val description: String,
    val emotion: String,
    val impact: Map<ZhiyaoRelationDimension, Double>,
    val evidenceIds: List<String> = emptyList(),
    val visibility: String = "private",
    val editable: Boolean = true
)
