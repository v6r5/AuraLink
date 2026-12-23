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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 知遥库独立演进；M1 仅 v1。后续迁移按版本追加，不清空用户数据。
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

    companion object {
        private const val DB_NAME = "zhiyao.db"
        private const val DB_VERSION = 1
        private val MEMORY_COLUMNS = arrayOf(
            "id", "content", "category", "status", "confidence",
            "source_type", "source_id", "created_at", "updated_at", "deleted_at"
        )
    }
}
