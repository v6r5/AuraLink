package dev.auralink.zhiyao

import java.util.UUID

interface ZhiyaoRepository {
    suspend fun messages(limit: Int = 100): List<ZhiyaoMessage>
    suspend fun addMessage(role: String, content: String, memoryIds: List<String> = emptyList()): ZhiyaoMessage
    suspend fun memories(includeDeleted: Boolean = false): List<ZhiyaoMemory>
    suspend fun addCandidates(candidates: List<ExtractedMemory>, sourceId: String): List<ZhiyaoMemory>
    suspend fun confirmMemory(id: String)
    suspend fun rejectMemory(id: String)
    suspend fun updateMemory(id: String, content: String)
    suspend fun deleteMemory(id: String)
    suspend fun searchMemories(query: String): List<ZhiyaoMemory>

    suspend fun relation(): ZhiyaoRelationState
    suspend fun relationEvents(limit: Int = 100): List<ZhiyaoRelationEvent>
    suspend fun appendRelationEvent(
        type: ZhiyaoRelationEventType,
        title: String,
        description: String,
        emotion: String,
        impact: Map<ZhiyaoRelationDimension, Double>,
        evidenceIds: List<String> = emptyList(),
        visibility: String = "private",
        editable: Boolean = true
    ): ZhiyaoRelationEvent
}

/** 内存实现：单测与无 SQLite 环境下的降级；不用于生产持久化。 */
class ZhiyaoInMemoryRepository : ZhiyaoRepository {
    private val messageList = mutableListOf<ZhiyaoMessage>()
    private val memoryList = mutableListOf<ZhiyaoMemory>()

    private var relationState = ZhiyaoRelationRules.baseline(System.currentTimeMillis())
    private val relationEventList = mutableListOf<ZhiyaoRelationEvent>()

    override suspend fun messages(limit: Int): List<ZhiyaoMessage> =
        messageList.takeLast(limit)

    override suspend fun addMessage(
        role: String,
        content: String,
        memoryIds: List<String>
    ): ZhiyaoMessage {
        val message = ZhiyaoMessage(newId("msg"), role, content, System.currentTimeMillis(), memoryIds)
        messageList.add(message)
        return message
    }

    override suspend fun memories(includeDeleted: Boolean): List<ZhiyaoMemory> =
        memoryList.filter { includeDeleted || it.status != ZhiyaoMemoryStatus.DELETED }

    override suspend fun addCandidates(
        candidates: List<ExtractedMemory>,
        sourceId: String
    ): List<ZhiyaoMemory> {
        val now = System.currentTimeMillis()
        val created = candidates.map {
            ZhiyaoMemory(
                id = newId("mem"),
                content = it.content,
                category = it.category,
                status = ZhiyaoMemoryStatus.CANDIDATE,
                confidence = it.confidence,
                sourceType = "chat",
                sourceId = sourceId,
                createdAt = now,
                updatedAt = now
            )
        }
        memoryList.addAll(created)
        return created
    }

    override suspend fun confirmMemory(id: String) = updateStatus(id, ZhiyaoMemoryStatus.CONFIRMED)
    override suspend fun rejectMemory(id: String) = updateStatus(id, ZhiyaoMemoryStatus.REJECTED)

    override suspend fun updateMemory(id: String, content: String) {
        val index = memoryList.indexOfFirst { it.id == id }
        if (index >= 0) {
            memoryList[index] = memoryList[index].copy(
                content = content,
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    override suspend fun deleteMemory(id: String) {
        val index = memoryList.indexOfFirst { it.id == id }
        if (index >= 0) {
            val now = System.currentTimeMillis()
            memoryList[index] = memoryList[index].copy(
                status = ZhiyaoMemoryStatus.DELETED,
                updatedAt = now,
                deletedAt = now
            )
        }
    }

    override suspend fun searchMemories(query: String): List<ZhiyaoMemory> {
        val q = query.trim()
        if (q.isEmpty()) return memories()
        return memoryList.filter {
            it.status != ZhiyaoMemoryStatus.DELETED && it.content.contains(q, ignoreCase = true)
        }
    }

    override suspend fun relation(): ZhiyaoRelationState = relationState

    override suspend fun relationEvents(limit: Int): List<ZhiyaoRelationEvent> =
        relationEventList.asReversed().take(limit)

    override suspend fun appendRelationEvent(
        type: ZhiyaoRelationEventType,
        title: String,
        description: String,
        emotion: String,
        impact: Map<ZhiyaoRelationDimension, Double>,
        evidenceIds: List<String>,
        visibility: String,
        editable: Boolean
    ): ZhiyaoRelationEvent {
        val now = System.currentTimeMillis()
        relationState = ZhiyaoRelationRules.applyImpact(relationState, impact, now)
        val event = ZhiyaoRelationEvent(
            id = newId("rel_evt"),
            occurredAt = now,
            type = type,
            title = title,
            description = description,
            emotion = emotion,
            impact = impact,
            evidenceIds = evidenceIds,
            visibility = visibility,
            editable = editable
        )
        relationEventList.add(event)
        return event
    }

    private fun updateStatus(id: String, status: ZhiyaoMemoryStatus) {
        val index = memoryList.indexOfFirst { it.id == id }
        if (index >= 0) {
            memoryList[index] = memoryList[index].copy(
                status = status,
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    private fun newId(prefix: String): String = "${prefix}_${UUID.randomUUID()}"
}
