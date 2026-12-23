package dev.auralink.zhiyao

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 知遥独立本地库（M1）：只存伴侣域对话与记忆，不复制宿主记忆库。 */
class ZhiyaoStore(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
), ZhiyaoRepository {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE zhiyao_messages (
                id TEXT PRIMARY KEY NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                memory_ids TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_zhiyao_messages_at ON zhiyao_messages(created_at)")
        db.execSQL(
            """
            CREATE TABLE zhiyao_memories (
                id TEXT PRIMARY KEY NOT NULL,
                content TEXT NOT NULL,
                category TEXT NOT NULL,
                status TEXT NOT NULL,
                confidence REAL NOT NULL,
                source_type TEXT NOT NULL,
                source_id TEXT,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                deleted_at INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_zhiyao_memories_status ON zhiyao_memories(status, created_at DESC)")
        createRelationSchema(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 知遥库独立演进：按版本追加，只做增量，不清空用户数据。
        if (oldVersion < 2) createRelationSchema(db)
    }

    override suspend fun messages(limit: Int): List<ZhiyaoMessage> = withContext(Dispatchers.IO) {
        val out = mutableListOf<ZhiyaoMessage>()
        readableDatabase.query(
            "zhiyao_messages",
            arrayOf("id", "role", "content", "created_at", "memory_ids"),
            null,
            null,
            null,
            null,
            "created_at DESC",
            limit.toString()
        ).use { cursor ->
            while (cursor.moveToNext()) out.add(cursor.toMessage())
        }
        out.reversed()
    }

    override suspend fun addMessage(
        role: String,
        content: String,
        memoryIds: List<String>
    ): ZhiyaoMessage = withContext(Dispatchers.IO) {
        val message = ZhiyaoMessage(
            id = "msg_${UUID.randomUUID()}",
            role = role,
            content = content,
            createdAt = System.currentTimeMillis(),
            memoryIds = memoryIds
        )
        writableDatabase.insertOrThrow(
            "zhiyao_messages",
            null,
            ContentValues().apply {
                put("id", message.id)
                put("role", message.role)
                put("content", message.content)
                put("created_at", message.createdAt)
                put("memory_ids", message.memoryIds.joinToString(","))
            }
        )
        message
    }

    override suspend fun memories(includeDeleted: Boolean): List<ZhiyaoMemory> =
        withContext(Dispatchers.IO) {
            val selection = if (includeDeleted) null else "status != ?"
            val args = if (includeDeleted) null else arrayOf(ZhiyaoMemoryStatus.DELETED.name)
            val out = mutableListOf<ZhiyaoMemory>()
            readableDatabase.query(
                "zhiyao_memories",
                MEMORY_COLUMNS,
                selection,
                args,
                null,
                null,
                "created_at DESC"
            ).use { cursor ->
                while (cursor.moveToNext()) out.add(cursor.toMemory())
            }
            out
        }

    override suspend fun addCandidates(
        candidates: List<ExtractedMemory>,
        sourceId: String
    ): List<ZhiyaoMemory> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val created = candidates.map {
            ZhiyaoMemory(
                id = "mem_${UUID.randomUUID()}",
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
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (memory in created) db.insertOrThrow("zhiyao_memories", null, memory.values())
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        created
    }

    override suspend fun confirmMemory(id: String) = setStatus(id, ZhiyaoMemoryStatus.CONFIRMED)
    override suspend fun rejectMemory(id: String) = setStatus(id, ZhiyaoMemoryStatus.REJECTED)

    override suspend fun updateMemory(id: String, content: String) = withContext(Dispatchers.IO) {
        writableDatabase.update(
            "zhiyao_memories",
            ContentValues().apply {
                put("content", content)
                put("updated_at", System.currentTimeMillis())
            },
            "id = ?",
            arrayOf(id)
        )
        Unit
    }

    override suspend fun deleteMemory(id: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        writableDatabase.update(
            "zhiyao_memories",
            ContentValues().apply {
                put("status", ZhiyaoMemoryStatus.DELETED.name)
                put("updated_at", now)
                put("deleted_at", now)
            },
            "id = ?",
            arrayOf(id)
        )
        Unit
    }

    override suspend fun searchMemories(query: String): List<ZhiyaoMemory> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext memories()
        val out = mutableListOf<ZhiyaoMemory>()
        readableDatabase.query(
            "zhiyao_memories",
            MEMORY_COLUMNS,
            "status != ? AND content LIKE ?",
            arrayOf(ZhiyaoMemoryStatus.DELETED.name, "%$q%"),
            null,
            null,
            "created_at DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) out.add(cursor.toMemory())
        }
        out
    }

    private suspend fun setStatus(id: String, status: ZhiyaoMemoryStatus) = withContext(Dispatchers.IO) {
        writableDatabase.update(
            "zhiyao_memories",
            ContentValues().apply {
                put("status", status.name)
                put("updated_at", System.currentTimeMillis())
            },
            "id = ?",
            arrayOf(id)
        )
        Unit
    }

    override suspend fun relation(): ZhiyaoRelationState = withContext(Dispatchers.IO) {
        writableDatabase.readRelation()
    }

    override suspend fun relationEvents(limit: Int): List<ZhiyaoRelationEvent> =
        withContext(Dispatchers.IO) {
            val out = mutableListOf<ZhiyaoRelationEvent>()
            readableDatabase.query(
                "zhiyao_relation_events",
                EVENT_COLUMNS,
                null,
                null,
                null,
                null,
                "occurred_at DESC, rowid DESC",
                limit.toString()
            ).use { cursor ->
                while (cursor.moveToNext()) out.add(cursor.toRelationEvent())
            }
            out
        }

    override suspend fun appendRelationEvent(
        type: ZhiyaoRelationEventType,
        title: String,
        description: String,
        emotion: String,
        impact: Map<ZhiyaoRelationDimension, Double>,
        evidenceIds: List<String>,
        visibility: String,
        editable: Boolean
    ): ZhiyaoRelationEvent = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val event = ZhiyaoRelationEvent(
            id = "rel_evt_${UUID.randomUUID()}",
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
        val db = writableDatabase
        db.beginTransaction()
        try {
            val next = ZhiyaoRelationRules.applyImpact(db.readRelation(), impact, now)
            db.insertOrThrow("zhiyao_relation_events", null, event.valuesRow())
            db.update("zhiyao_relation_state", next.valuesRow(), "id = ?", arrayOf("1"))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        event
    }

    private fun SQLiteDatabase.readRelation(): ZhiyaoRelationState =
        query(
            "zhiyao_relation_state",
            RELATION_COLUMNS,
            "id = ?",
            arrayOf("1"),
            null,
            null,
            null
        ).use { cursor ->
            if (cursor.moveToNext()) {
                cursor.toRelationState()
            } else {
                ZhiyaoRelationRules.baseline(System.currentTimeMillis()).also { seed ->
                    insertWithOnConflict(
                        "zhiyao_relation_state",
                        null,
                        seed.valuesRow(),
                        SQLiteDatabase.CONFLICT_IGNORE
                    )
                }
            }
        }

    private fun ZhiyaoRelationState.valuesRow(): ContentValues = ContentValues().apply {
        put("id", 1)
        for (dimension in ZhiyaoRelationDimension.entries) put(dimension.key, get(dimension))
        put("updated_at", updatedAt)
        put("version", version)
    }

    private fun ZhiyaoRelationEvent.valuesRow(): ContentValues = ContentValues().apply {
        put("id", id)
        put("occurred_at", occurredAt)
        put("type", type.name)
        put("title", title)
        put("description", description)
        put("emotion", emotion)
        put("impact", impact.entries.joinToString(",") { (dimension, delta) -> dimension.key + "=" + delta })
        put("evidence_ids", evidenceIds.joinToString(","))
        put("visibility", visibility)
        put("editable", if (editable) 1 else 0)
    }

    private fun Cursor.toRelationState(): ZhiyaoRelationState {
        val cursor = this
        return ZhiyaoRelationState(
            values = ZhiyaoRelationDimension.entries.associateWith {
                cursor.getDouble(cursor.getColumnIndexOrThrow(it.key))
            },
            updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at")),
            version = cursor.getInt(cursor.getColumnIndexOrThrow("version"))
        )
    }

    private fun Cursor.toRelationEvent(): ZhiyaoRelationEvent = ZhiyaoRelationEvent(
        id = getString(getColumnIndexOrThrow("id")),
        occurredAt = getLong(getColumnIndexOrThrow("occurred_at")),
        type = ZhiyaoRelationEventType.valueOf(getString(getColumnIndexOrThrow("type"))),
        title = getString(getColumnIndexOrThrow("title")),
        description = getString(getColumnIndexOrThrow("description")),
        emotion = getString(getColumnIndexOrThrow("emotion")),
        impact = getString(getColumnIndexOrThrow("impact")).split(',')
            .filter { it.isNotBlank() }
            .associate { pair ->
                val parts = pair.split('=', limit = 2)
                val dimension = ZhiyaoRelationDimension.fromKey(parts[0])
                requireNotNull(dimension) { "未知关系维度：" + parts[0] } to parts[1].toDouble()
            },
        evidenceIds = getString(getColumnIndexOrThrow("evidence_ids")).split(',')
            .filter { it.isNotBlank() },
        visibility = getString(getColumnIndexOrThrow("visibility")),
        editable = getInt(getColumnIndexOrThrow("editable")) != 0
    )

    private fun ZhiyaoMemory.values(): ContentValues = ContentValues().apply {
        put("id", id)
        put("content", content)
        put("category", category.name)
        put("status", status.name)
        put("confidence", confidence)
        put("source_type", sourceType)
        if (sourceId == null) putNull("source_id") else put("source_id", sourceId)
        put("created_at", createdAt)
        put("updated_at", updatedAt)
        if (deletedAt == null) putNull("deleted_at") else put("deleted_at", deletedAt)
    }

    private fun Cursor.toMessage(): ZhiyaoMessage = ZhiyaoMessage(
        id = getString(0),
        role = getString(1),
        content = getString(2),
        createdAt = getLong(3),
        memoryIds = getString(4).orEmpty().split(',').filter { it.isNotBlank() }
    )

    private fun Cursor.toMemory(): ZhiyaoMemory = ZhiyaoMemory(
        id = getString(0),
        content = getString(1),
        category = ZhiyaoMemoryCategory.valueOf(getString(2)),
        status = ZhiyaoMemoryStatus.valueOf(getString(3)),
        confidence = getDouble(4),
        sourceType = getString(5),
        sourceId = if (isNull(6)) null else getString(6),
        createdAt = getLong(7),
        updatedAt = getLong(8),
        deletedAt = if (isNull(9)) null else getLong(9)
    )

    private fun createRelationSchema(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS zhiyao_relation_state (
                id INTEGER PRIMARY KEY NOT NULL,
                trust REAL NOT NULL,
                intimacy REAL NOT NULL,
                familiarity REAL NOT NULL,
                collaboration REAL NOT NULL,
                emotionalStability REAL NOT NULL,
                boundaryRespect REAL NOT NULL,
                communicationQuality REAL NOT NULL,
                sharedExperience REAL NOT NULL,
                updated_at INTEGER NOT NULL,
                version INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS zhiyao_relation_events (
                id TEXT PRIMARY KEY NOT NULL,
                occurred_at INTEGER NOT NULL,
                type TEXT NOT NULL,
                title TEXT NOT NULL,
                description TEXT NOT NULL,
                emotion TEXT NOT NULL,
                impact TEXT NOT NULL,
                evidence_ids TEXT NOT NULL DEFAULT '',
                visibility TEXT NOT NULL,
                editable INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_zhiyao_relation_events_at " +
                "ON zhiyao_relation_events(occurred_at DESC)"
        )
        db.insertWithOnConflict(
            "zhiyao_relation_state",
            null,
            ZhiyaoRelationRules.baseline(System.currentTimeMillis()).valuesRow(),
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    companion object {
        private const val DB_NAME = "zhiyao.db"
        private const val DB_VERSION = 2
        private val MEMORY_COLUMNS = arrayOf(
            "id", "content", "category", "status", "confidence",
            "source_type", "source_id", "created_at", "updated_at", "deleted_at"
        )
        private val RELATION_COLUMNS = arrayOf(
            "id", "trust", "intimacy", "familiarity", "collaboration",
            "emotionalStability", "boundaryRespect", "communicationQuality",
            "sharedExperience", "updated_at", "version"
        )
        private val EVENT_COLUMNS = arrayOf(
            "id", "occurred_at", "type", "title", "description", "emotion",
            "impact", "evidence_ids", "visibility", "editable"
        )
    }
}
