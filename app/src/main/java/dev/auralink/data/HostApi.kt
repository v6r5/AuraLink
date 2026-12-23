package dev.auralink.data

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit

const val CONTRACT_VERSION = "1.0"
const val ADAPTER_PREFIX = "/host-adapter/v1"

data class Availability(
    val status: String,
    val reasons: List<String>,
    val source: String,
    val checkedAt: String
)

data class Capability(
    val key: String,
    val status: String,
    val writable: Boolean,
    val reasons: List<String>,
    val subcapabilities: List<Capability>
)

data class HostMeta(
    val hostId: String,
    val hostKind: String,
    val hostName: String,
    val dshVersion: String,
    val adapterVersion: String,
    val contractMajor: Int,
    val contractMinor: Int,
    val capabilities: List<Capability>,
    /** v0.13 宿主声明允许的文件根（无则空；App 据此列文件，不伪造）。 */
    val filesRoots: List<String> = emptyList(),
    val availability: Availability
)

data class Dependency(val name: String, val status: String)

data class HostHealth(
    val status: String,
    val dependencies: List<Dependency>,
    val availability: Availability
)

// ---------- v0.2 只读投影 ----------

data class InboxItem(
    val id: String,
    val category: String,
    val title: String,
    val source: String,
    val at: String,
    val taskId: String?,
    val actionHints: List<String>
)

data class InboxCategory(
    val key: String,
    val availability: Availability,
    /** null 表示该分类不可用（不要用空列表冒充）。 */
    val items: List<InboxItem>?
)

data class InboxPage(
    val items: List<InboxItem>,
    val categories: List<InboxCategory>,
    val availability: Availability
)

data class TaskSummary(
    val id: String,
    val title: String,
    val status: String,
    val projectId: String?,
    val agentId: String?,
    val updatedAt: String?,
    val version: Int?
)

data class TaskPage(
    val items: List<TaskSummary>,
    val nextCursor: String?,
    val availability: Availability
)

data class TaskBlockItem(
    val id: String,
    val title: String,
    val subtitle: String
)

/** 任务详情里的一个块；items=null 表示该块没有可用数据。 */
data class TaskBlock(
    val availability: Availability?,
    val items: List<TaskBlockItem>?
)

data class TaskDetail(
    val title: String,
    val status: String,
    val overviewAvailability: Availability?,
    val messages: TaskBlock,
    val subtasks: TaskBlock,
    val outputs: TaskBlock,
    val availability: Availability
)

// ---------- v0.3 写路径回执 ----------

data class DispatchResult(
    val taskId: String?,
    val operationId: String?
)

data class TaskActionResult(
    val taskId: String,
    val action: String,
    val status: String,
    val taskVersion: Int?,
    val operationId: String?
)

data class ChatResult(
    val taskId: String,
    val accepted: Boolean
)

data class ApprovalResult(
    val approvalId: String,
    val decision: String,
    val status: String,
    val approvalVersion: Int?
)

// ---------- v0.8 审批队列（只读列表） ----------

data class ApprovalItem(
    val id: String,
    val status: String,
    val version: Int,
    val taskId: String?,
    val title: String,
    val requestedBy: String?,
    val summary: String?,
    val createdAt: String?
)

data class ApprovalPage(
    val items: List<ApprovalItem>,
    val availability: Availability
)

// ---------- v1.2 记忆写入（PUT /memories/{id}） ----------

data class MemoryWriteResult(
    val id: String,
    val version: Int? = null,
    val updatedAt: String? = null
)

data class MemoryMergeResult(
    val id: String,
    val version: Int? = null,
    val absorbed: List<String> = emptyList()
)

data class MemoryImportResult(
    val written: Int = 0,
    val skipped: List<String> = emptyList()
)

data class MemoryPolicySetting(
    val key: String,
    val value: String? = null
)

data class MemoryPolicies(
    val policies: List<MemoryPolicySetting>,
    val version: Int? = null
)

// ---------- v0.11 记忆 / 人格 / 情绪只读投影 ----------

data class MemoryItem(
    val id: String,
    val kind: String,
    val text: String,
    val at: String?,
    val tags: List<String>,
    val scope: String?,
    /** v1.2 写路径乐观锁版本；宿主未给则 null（编辑时不伪造）。 */
    val version: Int? = null
)

data class MemoryPage(
    val summary: String,
    /** null 表示宿主未提供 items（与空列表严格区分）。 */
    val items: List<MemoryItem>?,
    val availability: Availability
)

data class Persona(
    val name: String?,
    val summary: String?,
    val traits: List<String>,
    val availability: Availability
)

data class Emotion(
    val mood: String?,
    val intensity: Double?,
    val updatedAt: String?,
    val reason: String?,
    val availability: Availability
)

// ---------- v0.11.2 线路 / 模型 / 用量只读投影 ----------

/** API 线路投影（只含元数据，绝不含密钥）。 */
data class ProviderInfo(
    val name: String,
    val status: String? = null,
    val kind: String? = null,
    val detail: String? = null
)

data class ModelInfo(
    val id: String,
    val name: String? = null,
    val available: Boolean? = null,
    val free: Boolean? = null,
    val reasoningLevels: List<String> = emptyList(),
    val risk: String? = null
)

data class ModelSelection(
    val scope: String? = null,
    val modelId: String? = null,
    val reasoningLevel: String? = null,
    val version: Int? = null
)

/** 用量投影；宿主未给到的字段保持 null（不填 0，不伪造）。 */
data class UsageInfo(
    val source: String? = null,
    val period: String? = null,
    val used: Double? = null,
    val quota: Double? = null,
    val unit: String? = null,
    val updatedAt: String? = null
)

// ---------- v0.13 智能体 / 项目只读投影 ----------

/** 智能体投影：契约 Agent 只保证 id；其余字段宿主给到才展示。 */
data class AgentInfo(
    val id: String,
    val name: String? = null,
    val status: String? = null,
    val model: String? = null,
    val currentTaskId: String? = null
)

/** 项目投影：契约 Project 只保证 id。 */
data class ProjectInfo(
    val id: String,
    val name: String? = null,
    val status: String? = null,
    val updatedAt: String? = null
)

/** 服务项（/maintenance.services）。 */
data class MaintenanceService(
    val name: String,
    val status: String? = null,
    val detail: String? = null
)

/** 只读运维投影（/maintenance → data{health, services, maintenance}）。 */
data class MaintenanceInfo(
    val health: String? = null,
    val services: List<MaintenanceService> = emptyList(),
    val backups: Int? = null,
    val updatedAt: String? = null
)

// ---------- v0.15 对话只读投影（适配层先行） ----------

/** 会话投影：契约未定，仅取稳定字段；无 id 丢弃。 */
data class ChatInfo(
    val id: String,
    val title: String? = null,
    val lastMessage: String? = null,
    val updatedAt: String? = null,
    val unread: Int? = null,
    val taskId: String? = null
)

// ---------- v0.13 文件列表只读（adapter-first） ----------

data class FileEntry(
    val name: String,
    val path: String? = null,
    val type: String? = null,
    val size: Long? = null,
    val modifiedAt: String? = null
)

data class FileListPage(
    val entries: List<FileEntry>,
    val nextCursor: String? = null
)

// ---------- v0.25 文件内容只读（adapter-first） ----------

data class FileContent(
    val content: String,
    val truncated: Boolean? = null,
    val encoding: String? = null,
    val size: Long? = null
)

// ---------- v0.17 反馈/工单只读（adapter-first） ----------

data class FeedbackTicket(
    val id: String,
    val title: String? = null,
    val type: String? = null,
    val status: String? = null,
    val severity: String? = null,
    val updatedAt: String? = null
)

data class FeedbackCreateResult(val id: String, val status: String? = null)

data class CommentResult(val commentId: String)

// ---------- v0.18 通知只读（adapter-first） ----------

data class NotificationItem(
    val id: String,
    val title: String? = null,
    val body: String? = null,
    val unread: Boolean? = null,
    val createdAt: String? = null
)

// ---------- v0.27 资料库只读（契约已有 /library/items） ----------

data class LibraryItem(
    val id: String,
    val title: String? = null,
    val type: String? = null,
    val size: Long? = null
)

// ---------- v1.2 通知设置（GET/PUT；契约 v1.2） ----------

data class NotificationCategory(
    val key: String,
    val enabled: Boolean,
    val label: String? = null
)

data class DndWindow(
    val enabled: Boolean,
    val startMinute: Int? = null,
    val endMinute: Int? = null
)

data class NotificationSettings(
    val categories: List<NotificationCategory>,
    val dnd: DndWindow? = null,
    val sound: Boolean? = null,
    val vibration: Boolean? = null,
    val lockscreen: Boolean? = null,
    val version: Int? = null
)

// ---------- v0.22 安全只读（adapter-first） ----------

data class SecurityItem(
    val id: String,
    val title: String? = null,
    val status: String? = null,
    val severity: String? = null
)

// ---------- v0.21 备份只读（adapter-first） ----------

data class BackupInfo(
    val id: String,
    val createdAt: String? = null,
    val size: Long? = null,
    val status: String? = null
)

// ---------- v0.20 插件只读（adapter-first） ----------

data class PluginInfo(
    val id: String,
    val name: String? = null,
    val version: String? = null,
    val status: String? = null,
    val enabled: Boolean? = null
)

// ---------- v0.19 知识库只读（adapter-first） ----------

data class KnowledgeBase(
    val id: String,
    val name: String? = null,
    val documents: Int? = null,
    val chunks: Int? = null,
    val updatedAt: String? = null
)

data class KnowledgeBaseDetail(
    val id: String,
    val name: String? = null,
    val description: String? = null,
    val documents: Int? = null,
    val chunks: Int? = null,
    val updatedAt: String? = null
)

data class FeedbackDetail(
    val id: String,
    val title: String? = null,
    val type: String? = null,
    val status: String? = null,
    val severity: String? = null,
    val description: String? = null,
    val updatedAt: String? = null
)

// ---------- v0.24 只读详情（adapter-first） ----------

/** 知识库文档投影：契约只保证 id；name/size/status 宿主给到才展示。 */
data class KnowledgeDocument(
    val id: String,
    val name: String? = null,
    val size: Long? = null,
    val status: String? = null
)

/** 项目详情（只读）：契约只保证 id；其余字段宿主给到才展示。 */
data class ProjectDetail(
    val id: String,
    val name: String? = null,
    val status: String? = null,
    val description: String? = null
)

/** 智能体详情（只读）：契约只保证 id；其余字段宿主给到才展示。 */
data class AgentDetail(
    val id: String,
    val name: String? = null,
    val status: String? = null,
    val model: String? = null,
    val currentTaskId: String? = null
)

// ---------- v0.17 反馈附件 / 诊断导出（写，adapter-first） ----------

data class AttachmentResult(val attachmentId: String)

data class DiagnosticsExportResult(val exportId: String, val status: String? = null)

// ---------- v0.9 后端 /health 分项 ----------

data class BackendCheck(
    val name: String,
    val status: String,
    val detail: String?,
    val reason: String?
)

data class BackendHealth(
    val status: String,
    val version: String,
    val checks: List<BackendCheck>
)

// ---------- v0.7 事件流 ----------

data class HostEvent(
    val id: String,
    val type: String,
    val at: String,
    val taskId: String?,
    val status: String?
)

data class EventPage(
    val events: List<HostEvent>,
    val nextCursor: String?,
    /** true 表示游标断档：调用方要全量重取，不能当成「没有事件」。 */
    val gap: Boolean,
    val availability: Availability
)

sealed class ApiResult<out T> {
    data class Success<T>(
        val hostId: String,
        val generatedAt: String,
        val availability: Availability,
        val value: T,
        /** 本次请求的 X-Trace-Id（响应头回传，用于日志/审计串联）。 */
        val traceId: String? = null
    ) : ApiResult<T>()

    data class Failure(
        val httpStatus: Int?,
        val code: String,
        val message: String,
        val retryable: Boolean,
        val reason: String?,
        val traceId: String? = null
    ) : ApiResult<Nothing>()
}

/** 把失败映射成界面可读的中文文案，同时保留错误码便于排查。 */
fun ApiResult.Failure.displayMessage(): String = when (code) {
    "UNAUTHENTICATED" -> "token 无效或缺失（401 UNAUTHENTICATED）"
    "FORBIDDEN" -> "token 作用域不足（403 FORBIDDEN）"
    "VERSION_UNSUPPORTED" -> "契约版本不兼容（400 VERSION_UNSUPPORTED）：APP 只支持契约 major 1"
    "VALIDATION_FAILED" -> "请求校验失败（400 VALIDATION_FAILED${reason?.let { " · $it" } ?: ""}）"
    "NETWORK" -> message
    "CAPABILITY_UNAVAILABLE" -> "主机能力不可用${reason?.let { " · $it" } ?: ""}"
    "PROTOCOL_ERROR" -> "响应不符合契约：$message"
    else -> buildString {
        append(message)
        append("（")
        append(code)
        httpStatus?.let { append(" · HTTP $it") }
        reason?.let { append(" · $it") }
        append("）")
    }
}

/**
 * 宿主适配层 v1 的最小客户端。
 * 只做 /meta 与 /health；请求头固定带 Bearer token 与 X-Contract-Version。
 */
class HostApi(
    baseUrl: String,
    private val token: String,
    private val client: OkHttpClient = defaultClient()
) {
    private val baseUrl: String = baseUrl.trimEnd('/')

    fun fetchMeta(): ApiResult<HostMeta> = get("$baseUrl$ADAPTER_PREFIX/meta") { data, availability ->
        parseMeta(data, availability)
    }

    fun fetchHealth(): ApiResult<HostHealth> = get("$baseUrl$ADAPTER_PREFIX/health") { data, availability ->
        parseHealth(data, availability)
    }

    fun fetchInbox(): ApiResult<InboxPage> = get("$baseUrl$ADAPTER_PREFIX/inbox") { data, availability ->
        parseInbox(data, availability)
    }

    fun fetchTasks(cursor: String? = null, limit: Int? = null): ApiResult<TaskPage> {
        val query = buildList {
            if (!cursor.isNullOrBlank()) add("cursor=" + encodeQuery(cursor))
            if (limit != null) add("limit=$limit")
        }.joinToString("&")
        val suffix = if (query.isEmpty()) "" else "?$query"
        return get("$baseUrl$ADAPTER_PREFIX/tasks$suffix") { data, availability ->
            parseTasks(data, availability)
        }
    }

    fun fetchTask(taskId: String): ApiResult<TaskDetail> =
        get("$baseUrl$ADAPTER_PREFIX/tasks/${encodePathSegment(taskId)}") { data, availability ->
            parseTaskDetail(data, availability)
        }

    /** 审批队列（只读）：能力 approvals 非 ready 时调用方不应发请求。 */
    fun fetchApprovals(): ApiResult<ApprovalPage> =
        get("$baseUrl$ADAPTER_PREFIX/approvals") { data, availability ->
            parseApprovals(data, availability)
        }

    /** 记忆只读投影（能力 memory 非 ready 时调用方不应发请求）。 */
    /** v1.2 记忆编辑（写；Idempotency-Key + expectedVersion；能力 memory-write）。 */
    fun updateMemory(id: String, content: String, expectedVersion: Int, idempotencyKey: String): ApiResult<MemoryWriteResult> {
        val body = JSONObject().put("content", content).put("expectedVersion", expectedVersion)
        return put(
            url = "$baseUrl$ADAPTER_PREFIX/memories/" + encodePathSegment(id),
            body = body,
            idempotencyKey = idempotencyKey
        ) { data, _ -> parseMemoryWriteResult(data) }
    }

    /** v1.2 记忆合并（写；Idempotency-Key + expectedVersion）。 */
    fun mergeMemory(id: String, absorbIds: List<String>, expectedVersion: Int, idempotencyKey: String): ApiResult<MemoryMergeResult> {
        val body = JSONObject().put("absorbIds", JSONArray(absorbIds)).put("expectedVersion", expectedVersion)
        return post(
            url = "$baseUrl$ADAPTER_PREFIX/memories/" + encodePathSegment(id) + "/merge",
            body = body,
            idempotencyKey = idempotencyKey
        ) { data, _ -> parseMemoryMergeResult(data) }
    }

    /** v1.2 记忆导入（写；Idempotency-Key；无 expectedVersion）。 */
    fun importMemories(contents: List<String>, scope: String?, idempotencyKey: String): ApiResult<MemoryImportResult> {
        val records = JSONArray().apply { contents.forEach { c -> put(JSONObject().put("content", c)) } }
        val body = JSONObject().put("records", records)
        if (!scope.isNullOrBlank()) body.put("scope", scope)
        return post(
            url = "$baseUrl$ADAPTER_PREFIX/memories/import",
            body = body,
            idempotencyKey = idempotencyKey
        ) { data, _ -> parseMemoryImportResult(data) }
    }

    /** v1.2 记忆策略读（能力 memory-write）。 */
    fun fetchMemoryPolicies(): ApiResult<MemoryPolicies> =
        get("$baseUrl$ADAPTER_PREFIX/memory-policies") { data, _ -> parseMemoryPolicies(data) }

    /** v1.2 记忆策略写（Idempotency-Key + expectedVersion）。 */
    fun saveMemoryPolicies(policies: List<MemoryPolicySetting>, expectedVersion: Int, idempotencyKey: String): ApiResult<MemoryPolicies> {
        val arr = JSONArray()
        policies.forEach { p ->
            val o = JSONObject().put("key", p.key)
            p.value?.let { o.put("value", it) }
            arr.put(o)
        }
        val body = JSONObject().put("policies", arr).put("expectedVersion", expectedVersion)
        return put(
            url = "$baseUrl$ADAPTER_PREFIX/memory-policies",
            body = body,
            idempotencyKey = idempotencyKey
        ) { data, _ -> parseMemoryPolicies(data) }
    }

    fun fetchMemory(): ApiResult<MemoryPage> =
        get("$baseUrl$ADAPTER_PREFIX/memory") { data, availability ->
            parseMemory(data, availability)
        }

    /** 人格只读投影（能力 persona）。 */
    fun fetchPersona(): ApiResult<Persona> =
        get("$baseUrl$ADAPTER_PREFIX/persona") { data, availability ->
            parsePersona(data, availability)
        }

    /** 情绪只读投影（能力 emotion）；情绪只来自宿主投影，不在 App 侧推算。 */
    fun fetchEmotion(): ApiResult<Emotion> =
        get("$baseUrl$ADAPTER_PREFIX/emotion") { data, availability ->
            parseEmotion(data, availability)
        }

    /** v0.11.2 线路只读投影（能力 providers 非 ready 时调用方不应发请求）。 */
    fun fetchProviders(): ApiResult<List<ProviderInfo>> =
        get("$baseUrl$ADAPTER_PREFIX/providers") { data, _ -> parseProviders(data) }

    /** v0.11.2 模型目录（能力 models）。 */
    fun fetchModels(): ApiResult<List<ModelInfo>> =
        get("$baseUrl$ADAPTER_PREFIX/models") { data, _ -> parseModels(data) }

    /** v0.11.2 当前模型选择（能力 model-selection；scope 必填）。 */
    fun fetchModelSelection(scope: String): ApiResult<ModelSelection> =
        get("$baseUrl$ADAPTER_PREFIX/model-selection?scope=" + encodeQuery(scope)) { data, _ ->
            parseModelSelection(data)
        }

    /** v0.11.2 用量与额度（能力 usage）。 */
    fun fetchUsage(): ApiResult<UsageInfo> =
        get("$baseUrl$ADAPTER_PREFIX/usage") { data, _ -> parseUsage(data) }

    /** v0.13 智能体只读投影（能力 agents 非 ready 时调用方不应发请求）。 */
    fun fetchAgents(): ApiResult<List<AgentInfo>> =
        get("$baseUrl$ADAPTER_PREFIX/agents") { data, _ -> parseAgents(data) }

    /** v0.13 项目只读投影（能力 projects）。 */
    fun fetchProjects(): ApiResult<List<ProjectInfo>> =
        get("$baseUrl$ADAPTER_PREFIX/projects") { data, _ -> parseProjects(data) }

    /** v0.13 只读运维投影（能力 maintenance）。 */
    fun fetchMaintenance(): ApiResult<MaintenanceInfo> =
        get("$baseUrl$ADAPTER_PREFIX/maintenance") { data, _ -> parseMaintenance(data) }

    /** v0.15 对话列表只读投影（能力 chats；适配层先行，待契约 v1.1 收编）。 */
    fun fetchChats(): ApiResult<List<ChatInfo>> =
        get("$baseUrl$ADAPTER_PREFIX/chats") { data, _ -> parseChats(data) }

    /** v0.13 文件列表只读（能力 files；root 必须是宿主声明允许根）。 */
    fun fetchFiles(root: String, path: String = ""): ApiResult<FileListPage> {
        val q = "root=" + encodeQuery(root) + "&path=" + encodeQuery(path)
        return get("$baseUrl$ADAPTER_PREFIX/files/list?$q") { data, _ -> parseFiles(data) }
    }

    /** v0.25 文件内容只读（能力 files；文本上限由宿主裁剪并回传 truncated）。 */
    fun fetchFileContent(root: String, path: String): ApiResult<FileContent> {
        val q = "root=" + encodeQuery(root) + "&path=" + encodeQuery(path)
        return get("$baseUrl$ADAPTER_PREFIX/files/content?$q") { data, _ -> parseFileContent(data) }
    }

    /** v0.17 反馈/工单列表只读（能力 feedback；适配层先行）。 */
    fun fetchFeedbackTickets(): ApiResult<List<FeedbackTicket>> =
        get("$baseUrl$ADAPTER_PREFIX/feedback/tickets") { data, _ -> parseFeedbackTickets(data) }

    /** v0.18 通知列表只读（能力 notifications；适配层先行）。 */
    fun fetchNotifications(): ApiResult<List<NotificationItem>> =
        get("$baseUrl$ADAPTER_PREFIX/notifications") { data, _ -> parseNotifications(data) }

    /** v1.4 dsh-api 转发（非契约路由；宿主未注入 provider 时 503 NO_PROVIDER）。返回 data.result 的 JSON 文本。 */
    /** v1.4 dsh-api 命名空间清单（免 token 能力，来自插件内反射）。 */
    fun listDshApiNamespaces(): ApiResult<List<DshApiNamespace>> {
        return get("$baseUrl$ADAPTER_PREFIX/dsh-api/namespaces") { data, _ -> parseDshApiNamespaces(data) }
    }

    fun callDshApi(namespace: String, method: String, args: JSONObject = JSONObject()): ApiResult<String?> {
        val body = JSONObject().put("namespace", namespace).put("method", method).put("args", args)
        return post(
            url = "$baseUrl$ADAPTER_PREFIX/dsh-api/call",
            body = body,
            idempotencyKey = "dshapi-" + UUID.randomUUID().toString()
        ) { data, _ -> parseDshApiResult(data) }
    }

    /** v1.2 通知设置读（能力 notification-settings）。 */
    fun fetchNotificationSettings(): ApiResult<NotificationSettings> =
        get("$baseUrl$ADAPTER_PREFIX/notification-settings") { data, _ -> parseNotificationSettings(data) }

    /** v1.2 通知设置写（能力 notification-settings；Idempotency-Key + expectedVersion）。 */
    fun saveNotificationSettings(settings: NotificationSettings, expectedVersion: Int, idempotencyKey: String): ApiResult<NotificationSettings> {
        val body = JSONObject()
        body.put("categories", JSONArray().apply {
            settings.categories.forEach { c ->
                val one = JSONObject().put("key", c.key).put("enabled", c.enabled)
                if (!c.label.isNullOrBlank()) one.put("label", c.label)
                put(one)
            }
        })
        settings.dnd?.let { d ->
            val dj = JSONObject().put("enabled", d.enabled)
            d.startMinute?.let { dj.put("startMinute", it) }
            d.endMinute?.let { dj.put("endMinute", it) }
            body.put("dnd", dj)
        }
        settings.sound?.let { body.put("sound", it) }
        settings.vibration?.let { body.put("vibration", it) }
        settings.lockscreen?.let { body.put("lockscreen", it) }
        body.put("expectedVersion", expectedVersion)
        return put(
            url = "$baseUrl$ADAPTER_PREFIX/notification-settings",
            body = body,
            idempotencyKey = idempotencyKey
        ) { data, _ -> parseNotificationSettings(data) }
    }

    /** v0.27 资料库列表只读（能力 library；契约已有端点）。 */
    fun fetchLibraryItems(): ApiResult<List<LibraryItem>> =
        get("$baseUrl$ADAPTER_PREFIX/library/items") { data, _ -> parseLibraryItems(data) }

    /** v0.22 安全总览只读（能力 security；适配层先行）。 */
    fun fetchSecuritySummary(): ApiResult<List<SecurityItem>> =
        get("$baseUrl$ADAPTER_PREFIX/security/summary") { data, _ -> parseSecurityItems(data) }

    /** v0.21 备份列表只读（能力 backup；适配层先行）。 */
    fun fetchBackups(): ApiResult<List<BackupInfo>> =
        get("$baseUrl$ADAPTER_PREFIX/maintenance/backups") { data, _ -> parseBackups(data) }

    /** v0.20 插件列表只读（能力 plugins；适配层先行）。 */
    fun fetchPlugins(): ApiResult<List<PluginInfo>> =
        get("$baseUrl$ADAPTER_PREFIX/plugins") { data, _ -> parsePlugins(data) }

    /** v0.19 知识库列表只读（能力 knowledge；适配层先行）。 */
    fun fetchKnowledgeBases(): ApiResult<List<KnowledgeBase>> =
        get("$baseUrl$ADAPTER_PREFIX/knowledge-bases") { data, _ -> parseKnowledgeBases(data) }

    /** v0.19 知识库详情只读（能力 knowledge；适配层先行）。 */
    fun fetchKnowledgeBaseDetail(id: String): ApiResult<KnowledgeBaseDetail> =
        get("$baseUrl$ADAPTER_PREFIX/knowledge-bases/" + encodePathSegment(id)) { data, _ -> parseKnowledgeBaseDetail(data) }

    /** v0.24 知识库文档列表只读（能力 knowledge；适配层先行）。 */
    fun fetchKnowledgeDocuments(kbId: String): ApiResult<List<KnowledgeDocument>> =
        get("$baseUrl$ADAPTER_PREFIX/knowledge-bases/" + encodePathSegment(kbId) + "/documents") { data, _ -> parseKnowledgeDocuments(data) }

    /** v0.24 项目详情只读（能力 projects；适配层先行）。 */
    fun fetchProjectDetail(id: String): ApiResult<ProjectDetail> =
        get("$baseUrl$ADAPTER_PREFIX/projects/" + encodePathSegment(id)) { data, _ -> parseProjectDetail(data) }

    /** v0.24 智能体详情只读（能力 agents；适配层先行）。 */
    fun fetchAgentDetail(id: String): ApiResult<AgentDetail> =
        get("$baseUrl$ADAPTER_PREFIX/agents/" + encodePathSegment(id)) { data, _ -> parseAgentDetail(data) }

    /** v0.17 FB-009 追加反馈评论（写；需 Idempotency-Key；适配层先行）。 */
    fun postFeedbackComment(ticketId: String, text: String, idempotencyKey: String): ApiResult<CommentResult> =
        post(
            url = "$baseUrl$ADAPTER_PREFIX/feedback/tickets/" + encodePathSegment(ticketId) + "/comments",
            body = JSONObject().put("text", text),
            idempotencyKey = idempotencyKey
        ) { data, _ -> CommentResult(commentId = data.optString("commentId", "").ifBlank { data.optString("id", "") }) }

    /** v0.17 反馈详情只读（能力 feedback；适配层先行）。 */
    fun fetchFeedbackDetail(id: String): ApiResult<FeedbackDetail> =
        get("$baseUrl$ADAPTER_PREFIX/feedback/tickets/" + encodePathSegment(id)) { data, _ -> parseFeedbackDetail(data) }

    /** v0.17 新建反馈（写；需 Idempotency-Key；适配层先行）。 */
    fun submitFeedback(type: String, title: String, description: String, severity: String?, idempotencyKey: String): ApiResult<FeedbackCreateResult> {
        val body = JSONObject().put("type", type).put("title", title)
        if (description.isNotBlank()) body.put("description", description)
        if (!severity.isNullOrBlank()) body.put("severity", severity)
        return post(
            url = "$baseUrl$ADAPTER_PREFIX/feedback/tickets",
            body = body,
            idempotencyKey = idempotencyKey
        ) { data, _ -> FeedbackCreateResult(id = data.optString("id", ""), status = data.optString("status", "").takeIf { it.isNotBlank() }) }
    }

    /** v0.17 上传反馈附件（写；需 Idempotency-Key；适配层先行）。 */
    fun uploadFeedbackAttachment(
        ticketId: String,
        fileName: String,
        size: Long,
        sha256: String,
        idempotencyKey: String
    ): ApiResult<AttachmentResult> {
        val body = JSONObject()
            .put("ticketId", ticketId)
            .put("fileName", fileName)
            .put("size", size)
            .put("sha256", sha256)
        return post(
            url = "$baseUrl$ADAPTER_PREFIX/feedback/attachments",
            body = body,
            idempotencyKey = idempotencyKey
        ) { data, _ -> parseAttachmentResult(data) }
    }

    /** v0.17 导出诊断包（写；需 Idempotency-Key；适配层先行）。 */
    fun exportDiagnostics(scope: String, idempotencyKey: String): ApiResult<DiagnosticsExportResult> {
        val body = JSONObject().put("scope", scope)
        return post(
            url = "$baseUrl$ADAPTER_PREFIX/diagnostics/export",
            body = body,
            idempotencyKey = idempotencyKey
        ) { data, _ -> parseDiagnosticsExport(data) }
    }

    /** 事件流增量：cursor 传上次的 nextCursor；gap=true 时调用方必须全量重取。 */
    fun fetchEvents(cursor: String? = null, limit: Int? = null): ApiResult<EventPage> {
        val query = buildList {
            if (!cursor.isNullOrBlank()) add("cursor=" + encodeQuery(cursor))
            if (limit != null) add("limit=$limit")
        }.joinToString("&")
        val suffix = if (query.isEmpty()) "" else "?$query"
        return get("$baseUrl$ADAPTER_PREFIX/events$suffix") { data, availability ->
            val array = data.optJSONArray("events") ?: JSONArray()
            val events = buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val payload = item.optJSONObject("payload")
                    add(
                        HostEvent(
                            id = item.optString("id"),
                            type = item.optString("type"),
                            at = item.optString("at"),
                            taskId = payload?.optString("taskId")?.takeIf { it.isNotBlank() },
                            status = payload?.optString("status")?.takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
            EventPage(
                events = events,
                nextCursor = data.optString("nextCursor").takeIf { it.isNotBlank() && it != "null" },
                gap = data.optBoolean("gap", false),
                availability = availability
            )
        }
    }

    /**
     * 派活：必须带 Idempotency-Key；同一 key + 同一 body 重放返回首次响应。
     *
     * v0.12：可选 title（契约 DISPATCH_FIELDS 已受理）。结构化目标书用它把会话名设成
     * 「目的」首行；title 为空时不发该字段，保持旧请求体形状不变。
     */
    fun dispatch(goal: String, idempotencyKey: String, title: String? = null): ApiResult<DispatchResult> {
        val body = JSONObject().put("goal", goal)
        if (!title.isNullOrBlank()) body.put("title", title)
        return post(
            url = "$baseUrl$ADAPTER_PREFIX/dispatch",
            body = body,
            idempotencyKey = idempotencyKey
        ) { data, _ -> parseDispatchResult(data) }
    }

    /** 任务动作（pause/resume/stop）：必须带 expectedVersion 与 Idempotency-Key。 */
    fun taskAction(
        taskId: String,
        action: String,
        expectedVersion: Int,
        idempotencyKey: String
    ): ApiResult<TaskActionResult> =
        post(
            url = "$baseUrl$ADAPTER_PREFIX/tasks/${encodePathSegment(taskId)}/actions",
            body = JSONObject().put("action", action).put("expectedVersion", expectedVersion),
            idempotencyKey = idempotencyKey
        ) { data, _ -> parseTaskActionResult(data) }

    /** 审批决定：必须带 expectedVersion 与 Idempotency-Key；reject 时 reason 必填。 */
    fun approvalDecision(
        approvalId: String,
        decision: String,
        reason: String?,
        expectedVersion: Int,
        idempotencyKey: String
    ): ApiResult<ApprovalResult> {
        val body = JSONObject().put("decision", decision).put("expectedVersion", expectedVersion)
        if (!reason.isNullOrBlank()) body.put("reason", reason)
        return post(
            url = "$baseUrl$ADAPTER_PREFIX/approvals/${encodePathSegment(approvalId)}/decision",
            body = body,
            idempotencyKey = idempotencyKey
        ) { data, _ -> parseApprovalResult(data) }
    }

    /**
     * 在既有任务（会话）里追加一条消息 —— 契约 v1 未定义，属 minor 扩展：
     * 宿主未实现时返回 503 CAPABILITY_UNAVAILABLE，App 侧按能力门禁降级。
     */
    fun sendMessage(taskId: String, text: String, idempotencyKey: String): ApiResult<ChatResult> =
        post(
            url = "$baseUrl$ADAPTER_PREFIX/tasks/${encodePathSegment(taskId)}/messages",
            body = JSONObject().put("text", text),
            idempotencyKey = idempotencyKey
        ) { data, _ ->
            ChatResult(
                taskId = data.optString("taskId", taskId),
                accepted = data.optBoolean("accepted", true)
            )
        }

    /** 重放本地待发队列用：按契约相对路径直接 POST，成功即已生效。 */
    fun postRaw(path: String, body: String, idempotencyKey: String): ApiResult<String> {
        val json = try {
            JSONObject(body)
        } catch (e: Exception) {
            return ApiResult.Failure(null, "BAD_BODY", "待发队列里的请求体已损坏：${e.message}", false, null)
        }
        return post(
            url = "$baseUrl$ADAPTER_PREFIX$path",
            body = json,
            idempotencyKey = idempotencyKey
        ) { _, _ -> "ok" }
    }

    private fun <T> get(url: String, parseData: (JSONObject, Availability) -> T): ApiResult<T> {
        val traceId = UUID.randomUUID().toString()
        val request = try {
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("X-Contract-Version", CONTRACT_VERSION)
                .header("Accept", "application/json")
                .header("X-Trace-Id", traceId)
                .get()
                .build()
        } catch (e: IllegalArgumentException) {
            return ApiResult.Failure(null, "BAD_URL", "主机地址无效：${e.message}", false, null, traceId)
        }
        return execute(request, traceId, parseData)
    }

    private fun <T> post(
        url: String,
        body: JSONObject,
        idempotencyKey: String,
        parseData: (JSONObject, Availability) -> T
    ): ApiResult<T> {
        val traceId = UUID.randomUUID().toString()
        val request = try {
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("X-Contract-Version", CONTRACT_VERSION)
                .header("Accept", "application/json")
                .header("Idempotency-Key", idempotencyKey)
                .header("X-Trace-Id", traceId)
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
        } catch (e: IllegalArgumentException) {
            return ApiResult.Failure(null, "BAD_URL", "主机地址无效：${e.message}", false, null, traceId)
        }
        return execute(request, traceId, parseData)
    }

    /** v1.2 PUT 请求（写；带 Idempotency-Key）。 */
    private fun <T> put(
        url: String,
        body: JSONObject,
        idempotencyKey: String,
        parseData: (JSONObject, Availability) -> T
    ): ApiResult<T> {
        val traceId = UUID.randomUUID().toString()
        val request = try {
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("X-Contract-Version", CONTRACT_VERSION)
                .header("Accept", "application/json")
                .header("Idempotency-Key", idempotencyKey)
                .header("X-Trace-Id", traceId)
                .put(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
        } catch (e: IllegalArgumentException) {
            return ApiResult.Failure(null, "BAD_URL", "主机地址无效：${e.message}", false, null, traceId)
        }
        return execute(request, traceId, parseData)
    }

    private fun <T> execute(
        request: Request,
        requestTraceId: String,
        parseData: (JSONObject, Availability) -> T
    ): ApiResult<T> {
        return try {
            client.newCall(request).execute().use { response ->
                val traceId = response.header("X-Trace-Id")?.takeIf { it.isNotBlank() } ?: requestTraceId
                val bodyText = response.body?.string().orEmpty()
                val json = try {
                    JSONObject(bodyText)
                } catch (e: Exception) {
                    null
                }

                if (!response.isSuccessful) {
                    val error = json?.optJSONObject("error")
                    if (error != null) {
                        ApiResult.Failure(
                            httpStatus = response.code,
                            code = error.optString("code", "HTTP_${response.code}"),
                            message = error.optString("message", "请求失败"),
                            retryable = error.optBoolean("retryable", false),
                            reason = error.optJSONObject("details")
                                ?.optString("reason")
                                ?.takeIf { it.isNotBlank() },
                            traceId = traceId
                        )
                    } else {
                        ApiResult.Failure(
                            httpStatus = response.code,
                            code = "HTTP_${response.code}",
                            message = "主机返回 HTTP ${response.code}（响应不是契约错误外壳）",
                            retryable = response.code >= 500,
                            reason = null,
                            traceId = traceId
                        )
                    }
                } else if (json == null) {
                    ApiResult.Failure(response.code, "PROTOCOL_ERROR", "响应不是 JSON", false, null, traceId)
                } else {
                    parseEnvelope(json, traceId, parseData)
                }
            }
        } catch (e: IOException) {
            ApiResult.Failure(
                httpStatus = null,
                code = "NETWORK",
                message = "无法连接主机：${e.message ?: e.javaClass.simpleName}",
                retryable = true,
                reason = null,
                traceId = requestTraceId
            )
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

private val SCHEMA_VERSION_RE = Regex("^1\\.[0-9]+$")
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/**
 * 解析并校验契约外壳。
 * unavailable 时 data 必须为 null；ready / partial 时 data 必须非 null。
 */
internal fun <T> parseEnvelope(
    json: JSONObject,
    traceId: String? = null,
    parseData: (JSONObject, Availability) -> T
): ApiResult<T> {
    val hostId = json.optString("hostId", "")
    val schemaVersion = json.optString("schemaVersion", "")
    val generatedAt = json.optString("generatedAt", "")
    val availabilityJson = json.optJSONObject("availability")

    if (hostId.isBlank() || generatedAt.isBlank() || !SCHEMA_VERSION_RE.matches(schemaVersion) || availabilityJson == null) {
        return ApiResult.Failure(
            null, "PROTOCOL_ERROR",
            "响应外壳不符合契约 v1（hostId / schemaVersion / generatedAt / availability）",
            false, null, traceId
        )
    }

    val status = availabilityJson.optString("status", "")
    val reasons = availabilityJson.optJSONArray("reasons").stringList()
    val availability = Availability(
        status = status,
        reasons = reasons,
        source = availabilityJson.optString("source", ""),
        checkedAt = availabilityJson.optString("checkedAt", "")
    )
    if (status !in setOf("ready", "partial", "unavailable")) {
        return ApiResult.Failure(null, "PROTOCOL_ERROR", "availability.status 非法：$status", false, null, traceId)
    }

    val data = json.optJSONObject("data")
    if (status == "unavailable") {
        if (data != null) {
            return ApiResult.Failure(null, "PROTOCOL_ERROR", "availability=unavailable 但 data 非 null", false, null, traceId)
        }
        return ApiResult.Failure(
            httpStatus = 200,
            code = "CAPABILITY_UNAVAILABLE",
            message = "主机声明能力不可用",
            retryable = false,
            reason = reasons.firstOrNull(),
            traceId = traceId
        )
    }
    if (data == null) {
        return ApiResult.Failure(null, "PROTOCOL_ERROR", "availability=$status 但 data 为 null", false, null, traceId)
    }

    return try {
        ApiResult.Success(hostId, generatedAt, availability, parseData(data, availability), traceId)
    } catch (e: Exception) {
        ApiResult.Failure(
            null, "PROTOCOL_ERROR",
            "解析 data 失败：${e.message ?: e.javaClass.simpleName}",
            false, null, traceId
        )
    }
}

internal fun parseMeta(data: JSONObject, availability: Availability): HostMeta {
    val contract = data.optJSONObject("contract")
    val capsJson = data.optJSONObject("capabilities")
    val capabilities = capsJson?.keys()?.asSequence()?.map { key ->
        parseCapability(key, capsJson.optJSONObject(key) ?: JSONObject())
    }?.toList() ?: emptyList()

    return HostMeta(
        hostId = data.optString("hostId", ""),
        hostKind = data.optString("hostKind", ""),
        hostName = data.optString("hostName", ""),
        dshVersion = data.optString("dshVersion", ""),
        adapterVersion = data.optString("adapterVersion", ""),
        contractMajor = contract?.optInt("major", -1) ?: -1,
        contractMinor = contract?.optInt("minor", -1) ?: -1,
        capabilities = capabilities,
        filesRoots = data.optJSONObject("files")?.optJSONArray("roots").stringList() ?: emptyList(),
        availability = availability
    )
}

internal fun parseCapability(key: String, obj: JSONObject): Capability {
    val subJson = obj.optJSONObject("subcapabilities")
    val subs = subJson?.keys()?.asSequence()?.map { subKey ->
        parseCapability(subKey, subJson.optJSONObject(subKey) ?: JSONObject())
    }?.toList() ?: emptyList()

    return Capability(
        key = key,
        status = obj.optString("status", "unknown"),
        writable = obj.optBoolean("writable", false),
        reasons = obj.optJSONArray("reasons").stringList(),
        subcapabilities = subs
    )
}

internal fun parseHealth(data: JSONObject, availability: Availability): HostHealth {
    val depsJson = data.optJSONArray("dependencies")
    val deps = if (depsJson == null) {
        emptyList()
    } else {
        (0 until depsJson.length()).mapNotNull { i ->
            depsJson.optJSONObject(i)?.let { dep ->
                Dependency(dep.optString("name", "?"), dep.optString("status", "unknown"))
            }
        }
    }
    return HostHealth(
        status = data.optString("status", "unknown"),
        dependencies = deps,
        availability = availability
    )
}

internal fun parseInbox(data: JSONObject, availability: Availability): InboxPage {
    val items = data.optJSONArray("items").objects().map { parseInboxItem(it) }
    val categories = data.optJSONArray("categories").objects().map { category ->
        val categoryAvailability = parseAvailability(category.optJSONObject("availability"))
            ?: Availability("unknown", emptyList(), "", "")
        val categoryItems = category.optJSONArray("items")?.objects()?.map { parseInboxItem(it) }
        InboxCategory(
            key = category.optString("key", ""),
            availability = categoryAvailability,
            items = categoryItems
        )
    }
    return InboxPage(items = items, categories = categories, availability = availability)
}

internal fun parseInboxItem(obj: JSONObject): InboxItem = InboxItem(
    id = obj.optString("id", ""),
    category = obj.optString("category", ""),
    title = obj.optString("title", ""),
    source = obj.optString("source", ""),
    at = obj.optString("at", ""),
    taskId = obj.optString("taskId", "").takeIf { it.isNotBlank() },
    actionHints = obj.optJSONArray("actionHints").stringList()
)

internal fun parseTasks(data: JSONObject, availability: Availability): TaskPage {
    val items = data.optJSONArray("items").objects().map { obj ->
        TaskSummary(
            id = obj.optString("id", "").ifBlank { obj.optString("taskId", "") },
            title = obj.optString("title", "").ifBlank { obj.optString("goal", "") },
            status = obj.optString("status", ""),
            projectId = obj.optString("projectId", "").takeIf { it.isNotBlank() },
            agentId = obj.optString("agentId", "").takeIf { it.isNotBlank() },
            updatedAt = obj.optString("updatedAt", "").ifBlank { obj.optString("at", "") }.takeIf { it.isNotBlank() },
            version = if (obj.has("version") && !obj.isNull("version")) obj.optInt("version") else null
        )
    }
    val nextCursor = if (data.isNull("nextCursor")) {
        null
    } else {
        data.optString("nextCursor", "").takeIf { it.isNotBlank() }
    }
    return TaskPage(items = items, nextCursor = nextCursor, availability = availability)
}

internal fun parseTaskDetail(data: JSONObject, availability: Availability): TaskDetail {
    val overview = data.optJSONObject("overview")
    return TaskDetail(
        title = overview?.optString("title", "") ?: "",
        status = overview?.optString("status", "") ?: "",
        overviewAvailability = parseAvailability(overview?.optJSONObject("availability")),
        messages = parseTaskBlock(data.optJSONObject("messages")),
        subtasks = parseTaskBlock(data.optJSONObject("subtasks")),
        outputs = parseTaskBlock(data.optJSONObject("outputs")),
        availability = availability
    )
}

internal fun parseTaskBlock(obj: JSONObject?): TaskBlock {
    if (obj == null) return TaskBlock(availability = null, items = null)
    val availability = parseAvailability(obj.optJSONObject("availability"))
    val items = obj.optJSONArray("items")?.objects()?.map { item ->
        val id = item.firstString("id", "name", "key")
        val title = item.firstString("title", "name", "text", "content", "label")
        val subtitle = item.firstString("status", "role", "type", "at", "updatedAt")
        TaskBlockItem(
            id = id,
            title = title.take(200),
            subtitle = subtitle.take(120)
        )
    }
    return TaskBlock(availability = availability, items = items)
}

internal fun parseDispatchResult(data: JSONObject): DispatchResult = DispatchResult(
    taskId = data.optString("taskId", "").takeIf { it.isNotBlank() },
    operationId = data.optString("operationId", "").takeIf { it.isNotBlank() }
)

internal fun parseTaskActionResult(data: JSONObject): TaskActionResult = TaskActionResult(
    taskId = data.optString("taskId", ""),
    action = data.optString("action", ""),
    status = data.optString("status", ""),
    taskVersion = if (data.has("taskVersion") && !data.isNull("taskVersion")) data.optInt("taskVersion") else null,
    operationId = data.optString("operationId", "").takeIf { it.isNotBlank() }
)

internal fun parseApprovalResult(data: JSONObject): ApprovalResult = ApprovalResult(
    approvalId = data.optString("approvalId", ""),
    decision = data.optString("decision", ""),
    status = data.optString("status", ""),
    approvalVersion = if (data.has("approvalVersion") && !data.isNull("approvalVersion")) {
        data.optInt("approvalVersion")
    } else {
        null
    }
)

internal fun parseApprovals(data: JSONObject, availability: Availability): ApprovalPage {
    val items = data.optJSONArray("items").objects().map { obj ->
        ApprovalItem(
            id = obj.optString("id", ""),
            status = obj.optString("status", "").ifBlank { "pending" },
            version = obj.optInt("version", 0),
            taskId = obj.optString("taskId", "").takeIf { it.isNotBlank() },
            title = obj.firstString("title", "subject", "summary"),
            requestedBy = obj.optString("requestedBy", "").takeIf { it.isNotBlank() },
            summary = obj.optString("summary", "").takeIf { it.isNotBlank() },
            createdAt = obj.optString("createdAt", "").takeIf { it.isNotBlank() }
        )
    }
    return ApprovalPage(items = items, availability = availability)
}

internal fun parseMemoryMergeResult(data: JSONObject): MemoryMergeResult = MemoryMergeResult(
    id = data.optString("id", ""),
    version = if (data.has("version") && !data.isNull("version")) data.optInt("version") else null,
    absorbed = data.optJSONArray("absorbed")?.stringList() ?: emptyList()
)

internal fun parseMemoryImportResult(data: JSONObject): MemoryImportResult = MemoryImportResult(
    written = if (data.has("written") && !data.isNull("written")) data.optInt("written", 0) else 0,
    skipped = data.optJSONArray("skipped")?.stringList() ?: emptyList()
)

internal fun parseMemoryPolicies(data: JSONObject): MemoryPolicies {
    val arr = data.optJSONArray("policies")
    val list = buildList {
        if (arr != null) for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val key = o.optString("key", "").ifBlank { o.optString("name", "") }
            if (key.isBlank()) continue
            add(MemoryPolicySetting(key = key, value = o.optString("value", "").takeIf { it.isNotBlank() }))
        }
    }
    return MemoryPolicies(policies = list, version = if (data.has("version") && !data.isNull("version")) data.optInt("version") else null)
}

internal fun parseMemoryWriteResult(data: JSONObject): MemoryWriteResult = MemoryWriteResult(
    id = data.optString("id", ""),
    version = if (data.has("version") && !data.isNull("version")) data.optInt("version") else null,
    updatedAt = data.optString("updatedAt", "").takeIf { it.isNotBlank() }
)

internal fun parseMemory(data: JSONObject, availability: Availability): MemoryPage {
    val summary = data.optString("summary", "")
    val itemsJson = data.optJSONArray("items")
    val items = itemsJson?.objects()?.mapNotNull { obj ->
        val text = obj.firstString("text", "content", "summary", "title")
        if (text.isBlank()) return@mapNotNull null
        MemoryItem(
            id = obj.optString("id", ""),
            kind = obj.firstString("kind", "type"),
            text = text,
            at = obj.optString("at", "").takeIf { it.isNotBlank() },
            tags = obj.optJSONArray("tags").stringList().filter { it.isNotBlank() },
            scope = obj.optString("scope", "").takeIf { it.isNotBlank() },
            version = if (obj.has("version") && !obj.isNull("version")) obj.optInt("version") else null
        )
    }
    return MemoryPage(summary = summary, items = items, availability = availability)
}

internal fun parsePersona(data: JSONObject, availability: Availability): Persona = Persona(
    name = data.firstString("name", "displayName", "title").takeIf { it.isNotBlank() },
    summary = data.firstString("summary", "description", "persona").takeIf { it.isNotBlank() },
    traits = data.optJSONArray("traits").stringList().filter { it.isNotBlank() },
    availability = availability
)

internal fun parseEmotion(data: JSONObject, availability: Availability): Emotion {
    val mood = data.firstString("mood", "emotion", "state").takeIf { it.isNotBlank() }
    val intensity = if (data.has("intensity") && !data.isNull("intensity")) {
        (data.opt("intensity") as? Number)?.toDouble()?.takeIf { it.isFinite() }
    } else {
        null
    }
    return Emotion(
        mood = mood,
        intensity = intensity,
        updatedAt = data.firstString("updatedAt", "at").takeIf { it.isNotBlank() },
        reason = data.optString("reason", "").takeIf { it.isNotBlank() },
        availability = availability
    )
}

// ---------- v0.11.2 解析（缺必填即失败，不伪造） ----------

internal fun parseProviders(data: JSONObject): List<ProviderInfo> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val name = obj.optString("name", "").trim()
        if (name.isEmpty()) return@mapNotNull null
        ProviderInfo(
            name = name,
            status = obj.optString("status", "").takeIf { it.isNotBlank() },
            kind = obj.optString("kind", "").takeIf { it.isNotBlank() },
            detail = obj.optString("detail", "").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseModels(data: JSONObject): List<ModelInfo> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        // 契约 Model 的标识只有 id/modelId；不用 name 顶替，否则无 id 的脏数据会被误当成模型。
        val id = obj.firstString("id", "modelId")
        if (id.isBlank()) return@mapNotNull null
        ModelInfo(
            id = id,
            name = obj.optString("name", "").takeIf { it.isNotBlank() },
            available = if (obj.has("available") && !obj.isNull("available")) obj.optBoolean("available") else null,
            free = if (obj.has("free") && !obj.isNull("free")) obj.optBoolean("free") else null,
            reasoningLevels = obj.optJSONArray("reasoningLevels").stringList(),
            risk = obj.optString("risk", "").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseModelSelection(data: JSONObject): ModelSelection = ModelSelection(
    scope = data.optString("scope", "").takeIf { it.isNotBlank() },
    modelId = data.optString("modelId", "").takeIf { it.isNotBlank() },
    reasoningLevel = data.optString("reasoningLevel", "").takeIf { it.isNotBlank() },
    version = if (data.has("version") && !data.isNull("version")) data.optInt("version") else null
)

/** 用量：宿主没给的字段留 null；一个字段都没有视为解析失败。 */
internal fun parseUsage(data: JSONObject): UsageInfo {
    fun num(key: String): Double? =
        if (data.has(key) && !data.isNull(key)) (data.opt(key) as? Number)?.toDouble() else null
    return UsageInfo(
        source = data.optString("source", "").takeIf { it.isNotBlank() },
        period = data.optString("period", "").takeIf { it.isNotBlank() },
        used = num("used"),
        quota = num("quota"),
        unit = data.optString("unit", "").takeIf { it.isNotBlank() },
        updatedAt = data.optString("updatedAt", "").takeIf { it.isNotBlank() }
    )
}

internal fun parseAgents(data: JSONObject): List<AgentInfo> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "agentId")
        if (id.isBlank()) return@mapNotNull null
        AgentInfo(
            id = id,
            name = obj.optString("name", "").takeIf { it.isNotBlank() },
            status = obj.optString("status", "").takeIf { it.isNotBlank() },
            model = obj.firstString("model", "modelId").takeIf { it.isNotBlank() },
            currentTaskId = obj.firstString("currentTaskId", "taskId").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseProjects(data: JSONObject): List<ProjectInfo> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "projectId")
        if (id.isBlank()) return@mapNotNull null
        ProjectInfo(
            id = id,
            name = obj.optString("name", "").takeIf { it.isNotBlank() },
            status = obj.optString("status", "").takeIf { it.isNotBlank() },
            updatedAt = obj.optString("updatedAt", "").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseMaintenance(data: JSONObject): MaintenanceInfo {
    val services = data.optJSONArray("services")?.objects()?.mapNotNull { obj ->
        val name = obj.firstString("name", "id")
        if (name.isBlank()) return@mapNotNull null
        MaintenanceService(
            name = name,
            status = obj.optString("status", "").takeIf { it.isNotBlank() },
            detail = obj.optString("detail", "").takeIf { it.isNotBlank() }
        )
    } ?: emptyList()
    val backups = if (data.has("backups") && !data.isNull("backups")) data.optInt("backups") else null
    return MaintenanceInfo(
        health = data.optString("health", "").takeIf { it.isNotBlank() },
        services = services,
        backups = backups,
        updatedAt = data.optString("updatedAt", "").takeIf { it.isNotBlank() }
    )
}

internal fun parseChats(data: JSONObject): List<ChatInfo> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "chatId", "sessionId")
        if (id.isBlank()) return@mapNotNull null
        ChatInfo(
            id = id,
            title = obj.optString("title", "").takeIf { it.isNotBlank() },
            lastMessage = obj.optString("lastMessage", "").takeIf { it.isNotBlank() },
            updatedAt = obj.optString("updatedAt", "").takeIf { it.isNotBlank() },
            unread = if (obj.has("unread") && !obj.isNull("unread")) obj.optInt("unread") else null,
            taskId = obj.optString("taskId", "").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseFiles(data: JSONObject): FileListPage {
    val entries = data.optJSONArray("entries")?.objects()?.mapNotNull { obj ->
        val name = obj.firstString("name", "path")
        if (name.isBlank()) return@mapNotNull null
        FileEntry(
            name = name,
            path = obj.optString("path", "").takeIf { it.isNotBlank() },
            type = obj.optString("type", "").takeIf { it.isNotBlank() },
            size = if (obj.has("size") && !obj.isNull("size")) obj.optLong("size") else null,
            modifiedAt = obj.optString("modifiedAt", "").takeIf { it.isNotBlank() }
        )
    } ?: emptyList()
    return FileListPage(
        entries = entries,
        nextCursor = data.optString("nextCursor", "").takeIf { it.isNotBlank() && it != "null" }
    )
}

internal fun parseFileContent(data: JSONObject): FileContent = FileContent(
    content = data.optString("content", ""),
    truncated = if (data.has("truncated") && !data.isNull("truncated")) data.optBoolean("truncated") else null,
    encoding = data.optString("encoding", "").takeIf { it.isNotBlank() },
    size = if (data.has("size") && !data.isNull("size")) data.optLong("size") else null
)

internal fun parseFeedbackTickets(data: JSONObject): List<FeedbackTicket> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "ticketId", "fbId")
        if (id.isBlank()) return@mapNotNull null
        FeedbackTicket(
            id = id,
            title = obj.optString("title", "").takeIf { it.isNotBlank() },
            type = obj.optString("type", "").takeIf { it.isNotBlank() },
            status = obj.optString("status", "").takeIf { it.isNotBlank() },
            severity = obj.optString("severity", "").takeIf { it.isNotBlank() },
            updatedAt = obj.optString("updatedAt", "").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseFeedbackDetail(data: JSONObject): FeedbackDetail = FeedbackDetail(
    id = data.firstString("id", "ticketId", "fbId"),
    title = data.optString("title", "").takeIf { it.isNotBlank() },
    type = data.optString("type", "").takeIf { it.isNotBlank() },
    status = data.optString("status", "").takeIf { it.isNotBlank() },
    severity = data.optString("severity", "").takeIf { it.isNotBlank() },
    description = data.optString("description", "").takeIf { it.isNotBlank() },
    updatedAt = data.optString("updatedAt", "").takeIf { it.isNotBlank() }
)

internal fun parseAttachmentResult(data: JSONObject): AttachmentResult = AttachmentResult(
    attachmentId = data.optString("attachmentId", "").ifBlank { data.optString("id", "") }
)

internal fun parseDiagnosticsExport(data: JSONObject): DiagnosticsExportResult = DiagnosticsExportResult(
    exportId = data.optString("exportId", "").ifBlank { data.optString("id", "") },
    status = data.optString("status", "").takeIf { it.isNotBlank() }
)

internal fun parseNotifications(data: JSONObject): List<NotificationItem> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "notificationId")
        if (id.isBlank()) return@mapNotNull null
        NotificationItem(
            id = id,
            title = obj.optString("title", "").takeIf { it.isNotBlank() },
            body = obj.optString("body", "").takeIf { it.isNotBlank() },
            unread = if (obj.has("unread") && !obj.isNull("unread")) obj.optBoolean("unread") else null,
            createdAt = obj.optString("createdAt", "").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseKnowledgeBases(data: JSONObject): List<KnowledgeBase> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "kbId")
        if (id.isBlank()) return@mapNotNull null
        KnowledgeBase(
            id = id,
            name = obj.optString("name", "").takeIf { it.isNotBlank() },
            documents = if (obj.has("documents") && !obj.isNull("documents")) obj.optInt("documents") else null,
            chunks = if (obj.has("chunks") && !obj.isNull("chunks")) obj.optInt("chunks") else null,
            updatedAt = obj.optString("updatedAt", "").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseKnowledgeBaseDetail(data: JSONObject): KnowledgeBaseDetail = KnowledgeBaseDetail(
    id = data.firstString("id", "kbId"),
    name = data.optString("name", "").takeIf { it.isNotBlank() },
    description = data.optString("description", "").takeIf { it.isNotBlank() },
    documents = if (data.has("documents") && !data.isNull("documents")) data.optInt("documents") else null,
    chunks = if (data.has("chunks") && !data.isNull("chunks")) data.optInt("chunks") else null,
    updatedAt = data.optString("updatedAt", "").takeIf { it.isNotBlank() }
)

internal fun parseKnowledgeDocuments(data: JSONObject): List<KnowledgeDocument> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "documentId", "docId")
        if (id.isBlank()) return@mapNotNull null
        KnowledgeDocument(
            id = id,
            name = obj.optString("name", "").takeIf { it.isNotBlank() },
            size = if (obj.has("size") && !obj.isNull("size")) obj.optLong("size") else null,
            status = obj.optString("status", "").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseProjectDetail(data: JSONObject): ProjectDetail = ProjectDetail(
    id = data.firstString("id", "projectId"),
    name = data.optString("name", "").takeIf { it.isNotBlank() },
    status = data.optString("status", "").takeIf { it.isNotBlank() },
    description = data.optString("description", "").takeIf { it.isNotBlank() }
)

internal fun parseAgentDetail(data: JSONObject): AgentDetail = AgentDetail(
    id = data.firstString("id", "agentId"),
    name = data.optString("name", "").takeIf { it.isNotBlank() },
    status = data.optString("status", "").takeIf { it.isNotBlank() },
    model = data.firstString("model", "modelId").takeIf { it.isNotBlank() },
    currentTaskId = data.firstString("currentTaskId", "taskId").takeIf { it.isNotBlank() }
)

internal fun parsePlugins(data: JSONObject): List<PluginInfo> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "name")
        if (id.isBlank()) return@mapNotNull null
        PluginInfo(
            id = id,
            name = obj.optString("name", "").takeIf { it.isNotBlank() },
            version = obj.optString("version", "").takeIf { it.isNotBlank() },
            status = obj.optString("status", "").takeIf { it.isNotBlank() },
            enabled = if (obj.has("enabled") && !obj.isNull("enabled")) obj.optBoolean("enabled") else null
        )
    }
}

internal fun parseBackups(data: JSONObject): List<BackupInfo> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "backupId", "name")
        if (id.isBlank()) return@mapNotNull null
        BackupInfo(
            id = id,
            createdAt = obj.optString("createdAt", "").takeIf { it.isNotBlank() },
            size = if (obj.has("size") && !obj.isNull("size")) obj.optLong("size") else null,
            status = obj.optString("status", "").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseSecurityItems(data: JSONObject): List<SecurityItem> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "key", "name")
        if (id.isBlank()) return@mapNotNull null
        SecurityItem(
            id = id,
            title = obj.optString("title", "").takeIf { it.isNotBlank() },
            status = obj.optString("status", "").takeIf { it.isNotBlank() },
            severity = obj.optString("severity", "").takeIf { it.isNotBlank() }
        )
    }
}

internal fun parseLibraryItems(data: JSONObject): List<LibraryItem> {
    val items = data.optJSONArray("items")?.objects() ?: emptyList()
    return items.mapNotNull { obj ->
        val id = obj.firstString("id", "itemId", "name")
        if (id.isBlank()) return@mapNotNull null
        LibraryItem(
            id = id,
            title = obj.optString("title", "").takeIf { it.isNotBlank() } ?: obj.optString("name", "").takeIf { it.isNotBlank() },
            type = obj.optString("type", "").takeIf { it.isNotBlank() } ?: obj.optString("kind", "").takeIf { it.isNotBlank() },
            size = if (obj.has("size") && !obj.isNull("size")) obj.optLong("size") else null
        )
    }
}

/** v1.4 dsh-api 命名空间（只读清单条目）。 */
data class DshApiNamespace(val namespace: String, val methods: List<String>)

internal fun parseDshApiNamespaces(data: JSONObject): List<DshApiNamespace> {
    val array = data.optJSONArray("namespaces") ?: return emptyList()
    val out = ArrayList<DshApiNamespace>(array.length())
    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        val ns = item.optString("namespace", "").trim()
        if (ns.isEmpty()) continue
        val methodsArray = item.optJSONArray("methods")
        val methods = ArrayList<String>()
        if (methodsArray != null) {
            for (j in 0 until methodsArray.length()) {
                val m = methodsArray.optString(j, "").trim()
                if (m.isNotEmpty()) methods.add(m)
            }
        }
        out.add(DshApiNamespace(ns, methods))
    }
    return out
}

internal fun parseDshApiResult(data: JSONObject): String? {
    val v = data.opt("result") ?: return null
    if (v == JSONObject.NULL) return null
    return v.toString()
}

internal fun parseNotificationSettings(data: JSONObject): NotificationSettings {
    val catsJson = data.optJSONArray("categories")
    val categories = buildList {
        if (catsJson != null) for (i in 0 until catsJson.length()) {
            val o = catsJson.optJSONObject(i) ?: continue
            val key = o.optString("key", "").ifBlank { o.optString("id", "") }
            if (key.isBlank()) continue
            add(NotificationCategory(key = key, enabled = o.optBoolean("enabled", false), label = o.optString("label", "").takeIf { it.isNotBlank() }))
        }
    }
    val dndJson = data.optJSONObject("dnd")
    val dnd = dndJson?.let {
        DndWindow(
            enabled = it.optBoolean("enabled", false),
            startMinute = if (it.has("startMinute") && !it.isNull("startMinute")) it.optInt("startMinute") else null,
            endMinute = if (it.has("endMinute") && !it.isNull("endMinute")) it.optInt("endMinute") else null
        )
    }
    return NotificationSettings(
        categories = categories,
        dnd = dnd,
        sound = if (data.has("sound") && !data.isNull("sound")) data.optBoolean("sound") else null,
        vibration = if (data.has("vibration") && !data.isNull("vibration")) data.optBoolean("vibration") else null,
        lockscreen = if (data.has("lockscreen") && !data.isNull("lockscreen")) data.optBoolean("lockscreen") else null,
        version = if (data.has("version") && !data.isNull("version")) data.optInt("version") else null
    )
}

internal fun parseBackendHealth(json: JSONObject): BackendHealth? {
    val status = json.optString("status", "")
    if (status !in setOf("ok", "degraded", "fail")) return null
    val checksJson = json.optJSONObject("checks") ?: return null
    val checks = checksJson.keys().asSequence().mapNotNull { key ->
        val obj = checksJson.optJSONObject(key) ?: return@mapNotNull null
        val checkStatus = obj.optString("status", "")
        if (checkStatus !in setOf("ok", "degraded", "fail")) return@mapNotNull null
        BackendCheck(
            name = key,
            status = checkStatus,
            detail = obj.optString("detail", "").takeIf { it.isNotBlank() },
            reason = obj.optString("reason", "").takeIf { it.isNotBlank() }
        )
    }.toList()
    return BackendHealth(
        status = status,
        version = json.optString("version", ""),
        checks = checks
    )
}

/** 读取 PR Agent 后端（backend/）的 GET /health；不携带设备 token（后端 /health 无需鉴权）。 */
object BackendHealthClient {
    fun fetch(baseUrl: String, client: OkHttpClient = HostApi.defaultClient()): ApiResult<BackendHealth> {
        val url = baseUrl.trim().trimEnd('/') + "/health"
        val request = try {
            Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
        } catch (e: IllegalArgumentException) {
            return ApiResult.Failure(null, "BAD_URL", "后端地址无效：${e.message}", false, null)
        }
        return try {
            client.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty()
                val json = try {
                    JSONObject(bodyText)
                } catch (e: Exception) {
                    null
                }
                if (!response.isSuccessful) {
                    val error = json?.optJSONObject("error")
                    ApiResult.Failure(
                        httpStatus = response.code,
                        code = error?.optString("code", "HTTP_${response.code}") ?: "HTTP_${response.code}",
                        message = error?.optString("message", "后端健康检查失败") ?: "后端返回 HTTP ${response.code}",
                        retryable = response.code >= 500,
                        reason = null
                    )
                } else if (json == null) {
                    ApiResult.Failure(response.code, "PROTOCOL_ERROR", "后端响应不是 JSON", false, null)
                } else {
                    val health = parseBackendHealth(json)
                        ?: return ApiResult.Failure(
                            response.code, "PROTOCOL_ERROR",
                            "后端 /health 响应缺少 status/checks", false, null
                        )
                    ApiResult.Success(
                        hostId = "backend",
                        generatedAt = "",
                        availability = Availability(health.status, emptyList(), "backend:/health", ""),
                        value = health
                    )
                }
            }
        } catch (e: IOException) {
            ApiResult.Failure(
                httpStatus = null,
                code = "NETWORK",
                message = "无法连接后端：${e.message ?: e.javaClass.simpleName}",
                retryable = true,
                reason = null
            )
        }
    }
}

internal fun parseAvailability(obj: JSONObject?): Availability? {
    if (obj == null) return null
    val status = obj.optString("status", "")
    if (status !in setOf("ready", "partial", "unavailable")) return null
    return Availability(
        status = status,
        reasons = obj.optJSONArray("reasons").stringList(),
        source = obj.optString("source", ""),
        checkedAt = obj.optString("checkedAt", "")
    )
}

private fun JSONObject.firstString(vararg keys: String): String {
    for (key in keys) {
        if (!has(key) || isNull(key)) continue
        val value = optString(key, "")
        if (value.isNotBlank()) return value
    }
    return ""
}

private fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it) }
}

private fun encodeQuery(value: String): String =
    java.net.URLEncoder.encode(value, "UTF-8")

internal fun encodePathSegment(value: String): String =
    java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

private fun JSONArray?.stringList(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { i ->
        optString(i).takeIf { it.isNotBlank() }
    }
}

/** 主机地址校验：明文 http 仅允许本机回环（D2：远程强制 TLS）。 */
object HostUrl {
    sealed interface Check {
        data class Ok(val baseUrl: String) : Check
        data class Rejected(val reason: String) : Check
    }

    fun check(raw: String): Check {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return Check.Rejected("请输入主机地址")

        val withScheme = if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) trimmed else "http://$trimmed"

        val uri = try {
            URI(withScheme)
        } catch (e: Exception) {
            return Check.Rejected("地址格式无效")
        }

        val scheme = uri.scheme?.lowercase() ?: return Check.Rejected("地址缺少协议")
        val host = uri.host?.lowercase() ?: return Check.Rejected("地址缺少主机名")
        if (scheme != "http" && scheme != "https") return Check.Rejected("只支持 http / https")
        if (uri.port !in -1..65535) return Check.Rejected("端口无效")
        if (!uri.path.isNullOrEmpty() && uri.path != "/") return Check.Rejected("只填主机地址和端口，不要带路径")
        if (!uri.query.isNullOrEmpty() || !uri.fragment.isNullOrEmpty()) return Check.Rejected("地址不要带查询参数或片段")
        if (scheme == "http" && !isLoopback(host)) {
            return Check.Rejected("远程主机必须使用 https（D2）；仅本机地址允许 http")
        }

        val port = if (uri.port > 0) ":${uri.port}" else ""
        return Check.Ok("$scheme://$host$port")
    }

    fun isLoopback(host: String): Boolean =
        host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]"

    /**
     * scheme + host + 有效端口（同源判定用）。
     * 换线路时若同源未变，内置 WebView 可以继续用；变了就必须重建，避免沿用旧源的 cookie
     *（SPEC-v0.11.1 FR-9 / ADR 0005）。
     */
    fun origin(raw: String): String {
        val base = when (val check = check(raw)) {
            is Check.Ok -> check.baseUrl
            is Check.Rejected -> raw.trim()
        }
        val uri = runCatching { URI(base) }.getOrNull() ?: return base
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (scheme.isBlank() || host.isBlank()) return base
        val port = when {
            uri.port > 0 -> uri.port
            scheme == "https" -> 443
            else -> 80
        }
        return "$scheme://$host:$port"
    }
}
