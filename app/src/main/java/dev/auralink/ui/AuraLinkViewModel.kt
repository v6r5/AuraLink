package dev.auralink.ui

import android.app.Application
import android.content.Intent
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.auralink.data.ApiResult
import dev.auralink.data.ApprovalPage
import dev.auralink.data.AuditEntry
import dev.auralink.data.BriefFields
import dev.auralink.data.DispatchBrief
import dev.auralink.data.DshApiNamespace
import dev.auralink.data.BackendHealth
import dev.auralink.data.BackendHealthClient
import dev.auralink.data.EventFeed
import dev.auralink.data.FileContent
import dev.auralink.data.FileListPage
import dev.auralink.data.HostApi
import dev.auralink.data.HostHealth
import dev.auralink.data.HostLine
import dev.auralink.data.HostLines
import dev.auralink.data.HostMeta
import dev.auralink.data.FrontMode
import dev.auralink.data.HealthProbe
import dev.auralink.data.HostProfile
import dev.auralink.data.HostProbe
import dev.auralink.data.HostStore
import dev.auralink.data.HostUrl
import dev.auralink.data.LineProbe
import dev.auralink.data.SidebarPrefs
import dev.auralink.data.UiPrefs
import dev.auralink.data.InboxPage
import dev.auralink.data.Emotion
import dev.auralink.data.MemoryPage
import dev.auralink.data.ModelInfo
import dev.auralink.data.AgentInfo
import dev.auralink.data.ProjectInfo
import dev.auralink.data.MaintenanceInfo
import dev.auralink.data.ThemeMode
import dev.auralink.data.ChatInfo
import dev.auralink.data.FeedbackTicket
import dev.auralink.data.NotificationItem
import dev.auralink.data.KnowledgeBase
import dev.auralink.data.KnowledgeBaseDetail
import dev.auralink.data.KnowledgeDocument
import dev.auralink.data.ProjectDetail
import dev.auralink.data.AgentDetail
import dev.auralink.data.PluginInfo
import dev.auralink.data.BackupInfo
import dev.auralink.data.SecurityItem
import dev.auralink.data.LibraryItem
import dev.auralink.data.NotificationSettings
import dev.auralink.data.MemoryPolicies
import dev.auralink.data.MemoryPolicySetting
import dev.auralink.data.FeaturePreset
import dev.auralink.data.FeatureCatalog
import dev.auralink.data.FeedbackDetail
import dev.auralink.data.ProviderInfo
import dev.auralink.data.RequestRouter
import dev.auralink.data.RouteDecision
import dev.auralink.data.RouteInput
import dev.auralink.data.UsageInfo
import dev.auralink.data.Persona
import dev.auralink.data.ParkApps
import dev.auralink.data.ParkFailure
import dev.auralink.data.ParkInstaller
import dev.auralink.data.ParkState
import dev.auralink.data.ParkBootstrapStage
import dev.auralink.data.ParkRootChoice
import dev.auralink.data.chooseAbi
import dev.auralink.data.PetPrefs
import dev.auralink.data.PetSkinCatalog
import dev.auralink.data.PetUi
import dev.auralink.data.TaskDetail
import dev.auralink.data.TaskPage
import dev.auralink.data.displayMessage
import dev.auralink.data.encodePathSegment
import dev.auralink.ui.shell.CoreTab
import dev.auralink.ui.shell.NavState
import dev.auralink.ui.shell.Route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.json.JSONObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { Connect, Home }

sealed interface Connection {
    data object Idle : Connection
    data object Connecting : Connection

    data class Connected(
        val hostUrl: String,
        val meta: HostMeta,
        val health: HostHealth,
        val checkedAt: Long,
        /** 前台探活连续失败达到阈值后置位；不影响已拿到的能力表。 */
        val offline: Boolean = false,
        val probeFailures: Int = 0,
        /** v0.11.1 多线路：当前生效的线路（address 即 hostUrl）。 */
        val lineId: String = "",
        val lineLabel: String = "",
        val lineKind: String = ""
    ) : Connection

    data class Unreachable(
        val hostUrl: String,
        val message: String,
        /** 多线路探测逐条失败的原因（空 = 单地址失败/地址非法）。 */
        val attempts: List<LineProbe> = emptyList()
    ) : Connection
}

/** 每个页面的加载状态；Failed 与空数据是两回事。 */
sealed interface LoadState<out T> {
    data object Idle : LoadState<Nothing>
    data object Loading : LoadState<Nothing>
    data class Ready<T>(val value: T) : LoadState<T>
    data class Failed(val message: String) : LoadState<Nothing>
}

data class UiState(
    val screen: Screen = Screen.Connect,
    val urlInput: String = "http://127.0.0.1:3080",
    val tokenInput: String = "",
    val connection: Connection = Connection.Idle,
    val formError: String? = null,
    /** 壳路由与返回栈（v0.10.1）：tab / selectedTaskId / auditOpen 均由路由派生。 */
    val nav: NavState = NavState(),
    val sidebars: SidebarPrefs = SidebarPrefs(),
    val inbox: LoadState<InboxPage> = LoadState.Idle,
    /** 审批队列（v0.8）：仅当 approvals 能力 ready 时才请求；不可用时显示原因码。 */
    val approvals: LoadState<ApprovalPage> = LoadState.Idle,
    val approvalUi: ApprovalUi = ApprovalUi(),
    val tasks: LoadState<TaskPage> = LoadState.Idle,
    val loadingMoreTasks: Boolean = false,
    val loadMoreError: String? = null,
    val taskDetail: LoadState<TaskDetail> = LoadState.Idle,
    val dispatch: DispatchUi = DispatchUi(),
    val write: WriteUi = WriteUi(),
    /** 已保存的主机（SQLite hosts 表）；当前主机由 connection 决定。 */
    val hosts: List<HostProfile> = emptyList(),
    /** 前端承载模式：原生 / DSH 原生 Web（两种）。 */
    val frontMode: FrontMode = FrontMode.NATIVE,
    /** 自研对话面板：对当前任务追加消息。 */
    val chat: ChatUi = ChatUi(),
    /** 本地待发写队列条数（outbox）；>0 时「我的」显示入口。 */
    val outboxPending: Int = 0,
    /** token 安全存储降级（Keystore 不可用，仅内存保存，重启需重输）时置位。 */
    val tokenVaultDegraded: Boolean = false,
    /** 本地审计查看页（v0.9）：只读投影，支持类型/时间筛选与文本导出。 */
    val audit: LoadState<List<AuditEntry>> = LoadState.Idle,
    /** PR Agent 后端 /health 分项展示（v0.9）。 */
    val backendUrl: String = "http://127.0.0.1:8787",
    val backendHealth: LoadState<BackendHealth> = LoadState.Idle,
    /** /events 增量游标与最近活动（只读投影）。 */
    val events: EventFeed = EventFeed(),
    /** v0.11 记忆 / 人格 / 情绪只读投影；只来自宿主，不在 App 侧推算。 */
    val memory: LoadState<MemoryPage> = LoadState.Idle,
    val memorySaveMessage: String? = null,
    /** v1.2 记忆导入回执与策略投影。 */
    val memoryImportMessage: String? = null,
    val memoryPoliciesView: LoadState<MemoryPolicies> = LoadState.Idle,
    val memoryPolicySaveMessage: String? = null,
    /** v1.4 dsh-api 转发结果（原始 JSON 文本；null=无结果）。 */
    val dshApiResult: LoadState<String?> = LoadState.Idle,
    /** v1.4 dsh-api 命名空间清单（只读）。 */
    val dshNamespaces: LoadState<List<DshApiNamespace>> = LoadState.Idle,
    val persona: LoadState<Persona> = LoadState.Idle,
    val emotion: LoadState<Emotion> = LoadState.Idle,
    /** v0.11.2 模型与用量只读投影。 */
    val modelsView: LoadState<ModelsOverview> = LoadState.Idle,
    /** v0.13 智能体 / 项目只读投影。 */
    val agentsView: LoadState<List<AgentInfo>> = LoadState.Idle,
    val projectsView: LoadState<List<ProjectInfo>> = LoadState.Idle,
    /** v0.13 只读运维投影。 */
    val maintenanceView: LoadState<MaintenanceInfo> = LoadState.Idle,
    /** v0.14 本地存储占用（cache+files+databases 合计，字节；null=未采集）。 */
    val localStorageBytes: Long? = null,
    /** v0.14 SET-002 外观：主题模式。 */
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** v0.23 功能预设：档位 + 可见项集合。 */
    val featurePreset: FeaturePreset = FeaturePreset.DEFAULT,
    val featureCustom: Set<String> = emptySet(),
    /** v0.15 对话只读投影（适配层先行）。 */
    val chatsView: LoadState<List<ChatInfo>> = LoadState.Idle,
    /** v0.17 反馈/工单只读投影（适配层先行）。 */
    val feedbackView: LoadState<List<FeedbackTicket>> = LoadState.Idle,
    /** v0.17 FB-002 新建反馈：提交状态与回执/错误文案。 */
    val feedbackSubmitBusy: Boolean = false,
    val feedbackMessage: String? = null,
    /** v0.18 通知只读投影（适配层先行）。 */
    val notificationsView: LoadState<List<NotificationItem>> = LoadState.Idle,
    /** v0.19 知识库只读投影（适配层先行）。 */
    val knowledgeView: LoadState<List<KnowledgeBase>> = LoadState.Idle,
    /** v0.19 知识库详情只读。 */
    val kbDetail: LoadState<KnowledgeBaseDetail?> = LoadState.Idle,
    /** v0.24 KB-003 知识库文档列表只读。 */
    val kbDocsView: LoadState<List<KnowledgeDocument>> = LoadState.Idle,
    /** v0.24 PROJ-002 项目详情只读（Ready.value 可为 null 表示无详情）。 */
    val projectDetail: LoadState<ProjectDetail?> = LoadState.Idle,
    /** v0.24 AGENT-002 智能体详情只读（Ready.value 可为 null 表示无详情）。 */
    val agentDetail: LoadState<AgentDetail?> = LoadState.Idle,
    /** v0.20 插件只读投影（适配层先行）。 */
    val pluginsView: LoadState<List<PluginInfo>> = LoadState.Idle,
    /** v0.21 备份只读投影（适配层先行）。 */
    val backupsView: LoadState<List<BackupInfo>> = LoadState.Idle,
    /** v0.22 安全只读投影（适配层先行）。 */
    val securityView: LoadState<List<SecurityItem>> = LoadState.Idle,
    /** v0.27 资料库只读投影。 */
    val libraryView: LoadState<List<LibraryItem>> = LoadState.Idle,
    /** v1.2 通知设置（GET/PUT）。 */
    val notifSettingsView: LoadState<NotificationSettings> = LoadState.Idle,
    val notifSaveMessage: String? = null,
    /** v0.25 文件浏览只读投影：目录列表 + 文件内容（adapter-first）。 */
    val filesView: LoadState<FileListPage> = LoadState.Idle,
    val fileContent: LoadState<FileContent?> = LoadState.Idle,
    /** v0.17 FB-003 反馈详情四态投影（Ready.value 可为 null 表示无详情）。 */
    val feedbackDetail: LoadState<FeedbackDetail?> = LoadState.Idle,
    /** v0.17 FB-007 附件上传回执/错误。 */
    val feedbackAttachMessage: String? = null,
    /** v0.17 诊断包导出回执/错误。 */
    val diagnosticsExportMessage: String? = null,
    /** v0.11.3 外部应用入口：状态只来自真实探测。 */
    val parkState: ParkState = ParkState.NotInstalled,
    val parkBusy: Boolean = false,
    val parkMessage: String? = null,
    /** v1.3 壳→环境→详情页→二选一（原生 / 完整版）。 */
    val parkStage: ParkBootstrapStage = ParkBootstrapStage.SHELL,
    val parkEnvReady: Boolean = false,
    val parkEnvProgress: Int = 0,
    val parkRootChoice: ParkRootChoice = ParkRootChoice.DEFAULT,
    /** 是否内置了发布清单（缺省 false：不伪造下载地址）。 */
    val parkHasManifest: Boolean = false,
    /** 宠物本机外观偏好；真实人格/情绪只来自宿主 persona/emotion 只读投影。 */
    val pet: PetUi = PetUi(),
    /** v0.11.1 多线路候选：当前主机的线路（只来自 host_lines 表）。 */
    val lines: List<HostLine> = emptyList(),
    /** 线路管理/换线路的目标主机；还没有保存过主机时为 null。 */
    val activeHostId: String? = null,
    /** 线路编辑对话框（增/改）。 */
    val lineEditor: LineEditorUi = LineEditorUi(),
    /** 成功换了线路时的非静默提示（一次性，点掉即消失）。 */
    val lineNotice: String? = null
) {
    val route: Route get() = nav.route

    /** 兼容旧字段：当前路由归属的核心 Tab 下标（0/1/2）。 */
    val tab: Int get() = route.coreTab.index

    /** 兼容旧字段：任务详情路由中的 taskId。 */
    val selectedTaskId: String? get() = (route as? Route.TaskDetail)?.taskId

    /** 兼容旧字段：是否在本地审计页。 */
    val auditOpen: Boolean get() = route is Route.Audit
}

/** v0.11.2 同一主机的模型 / 线路 / 用量只读投影（模型选择需 scope，暂不在本切片）。 */
data class ModelsOverview(
    val providers: List<ProviderInfo> = emptyList(),
    val models: List<ModelInfo> = emptyList(),
    val usage: UsageInfo? = null
)

data class ChatUi(
    val text: String = "",
    val sending: Boolean = false,
    val error: String? = null,
    val receipt: String? = null,
    val idempotencyKey: String? = null
)

/** 审批队列的展开项与拒绝理由草稿（纯界面状态）。 */
data class ApprovalUi(
    val expandedId: String? = null,
    val reason: String = ""
)

/** 派活方式：直接写目标（v0.3 旧路径）/ 结构化目标书（v0.12）。 */
enum class DispatchMode { PLAIN, STRUCTURED }

/**
 * 派活表单状态。requestedKey 在提交成功后才作废，失败重试沿用同一个键。
 *
 * v0.12：mode=STRUCTURED 时由 [fields] 组合出 [goal]（纯文本，契约不变）；
 * 切换方式不丢已填内容，便于用户在两种写法间来回比较。
 */
data class DispatchUi(
    val open: Boolean = false,
    val mode: DispatchMode = DispatchMode.PLAIN,
    val goal: String = "",
    val fields: BriefFields = BriefFields(),
    val confirmOpen: Boolean = false,
    val submitting: Boolean = false,
    val error: String? = null,
    val receipt: String? = null,
    val idempotencyKey: String? = null,
    /** FR-2：由 RequestRouter 判定的「端点 · 作用域 · 确认要求」，只做展示。 */
    val routeNotice: String? = null,
    /** FR-5：判定为 CLARIFY 时的可选意图提示；非空时不得直接提交。 */
    val clarifyHint: String? = null
)

/** 写操作（任务动作、审批决定）的确认与回执状态。 */
data class WriteUi(
    val confirm: WriteConfirm? = null,
    val submitting: Boolean = false,
    val error: String? = null,
    val receipt: String? = null
)

/** 线路编辑（/connect 的地址列表）：新增或改标签/优先级。 */
data class LineEditorUi(
    val open: Boolean = false,
    val editingId: String? = null,
    val url: String = "",
    val label: String = "",
    val priority: String = HostLines.PRIORITY_DEFAULT.toString(),
    val error: String? = null
)

sealed interface WriteConfirm {
    data class TaskAction(val taskId: String, val action: String, val expectedVersion: Int) : WriteConfirm
    data class Approval(val approvalId: String, val decision: String, val reason: String, val expectedVersion: Int) : WriteConfirm
}

class AuraLinkViewModel(application: Application) : AndroidViewModel(application) {
    private val store = HostStore(application)
    private val uiPrefs = UiPrefs(application)
    private val petPrefs = PetPrefs(application)
    private val parkInstaller = ParkInstaller(application)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var connectJob: Job? = null
    private var inboxJob: Job? = null
    private var tasksJob: Job? = null
    private var detailJob: Job? = null
    private var writeJob: Job? = null
    private var healthJob: Job? = null
    private var eventsJob: Job? = null
    private var approvalsJob: Job? = null
    private var memoryJob: Job? = null
    private var personaJob: Job? = null
    private var emotionJob: Job? = null
    private var modelsJob: Job? = null
    private var agentsJob: Job? = null
    private var agentDetailJob: Job? = null
    private var projectsJob: Job? = null
    private var projectDetailJob: Job? = null
    private var maintenanceJob: Job? = null
    private var storageJob: Job? = null
    private var chatsJob: Job? = null
    private var feedbackJob: Job? = null
    private var feedbackComposeKey: String? = null
    private var notificationsJob: Job? = null
    private var knowledgeJob: Job? = null
    private var kbDocsJob: Job? = null
    private var pluginsJob: Job? = null
    private var backupsJob: Job? = null
    private var securityJob: Job? = null
    private var libraryJob: Job? = null
    private var notifSettingsJob: Job? = null
    private var filesJob: Job? = null
    private var fileContentJob: Job? = null
    private var parkJob: Job? = null
    private val healthProbe = HealthProbe()

    /** 只保存在内存里，不进 UiState（避免被日志/状态快照带出）。 */
    private var currentToken: String = ""

    init {
        val saved = store.load()
        val savedHosts = store.hosts()
        val active = runCatching { store.active() }.getOrNull()
        val activeLines = active?.let { runCatching { store.lines(it.id) }.getOrNull() }.orEmpty()
        if (saved != null) {
            currentToken = saved.token
            _state.value = UiState(
                screen = Screen.Home,
                urlInput = saved.url,
                tokenInput = saved.token,
                connection = Connection.Connecting,
                hosts = savedHosts,
                sidebars = uiPrefs.sidebars(),
                frontMode = uiPrefs.frontMode(),
                backendUrl = uiPrefs.backendUrl(),
                tokenVaultDegraded = store.tokenStorageDegraded,
                pet = PetUi(name = petPrefs.name(), skinId = petPrefs.skinId()),
                activeHostId = active?.id,
                lines = activeLines
            )
            connect(restoring = true)
        } else {
            _state.update {
                it.copy(
                    hosts = savedHosts,
                    sidebars = uiPrefs.sidebars(),
                    frontMode = uiPrefs.frontMode(),
                    backendUrl = uiPrefs.backendUrl(),
                    tokenVaultDegraded = store.tokenStorageDegraded,
                    pet = PetUi(name = petPrefs.name(), skinId = petPrefs.skinId()),
                    outboxPending = runCatching { store.pendingCount() }.getOrDefault(0),
                    activeHostId = active?.id,
                    lines = activeLines
                )
            }
        }
        _state.update { it.copy(themeMode = uiPrefs.themeMode(), featurePreset = uiPrefs.featurePreset(), featureCustom = uiPrefs.featureCustom()) }
    }

    /** 切换到另一台已保存的主机（v0.4 / G-20）：复用其地址与 token 后重新连接。 */
    fun switchHost(id: String) {
        val host = store.hosts().firstOrNull { it.id == id } ?: return
        store.activate(id)
        val line = store.activeLine(id)
        val lines = store.lines(id)
        _state.update {
            it.copy(
                urlInput = line?.url ?: host.baseUrl,
                tokenInput = host.token,
                formError = null,
                hosts = store.hosts(),
                activeHostId = id,
                lines = lines,
                lineEditor = LineEditorUi(),
                lineNotice = null
            )
        }
        connect(restoring = false)
    }

    // ---------- v0.11.1 多线路候选：线路管理（SPEC-v0.11.1 FR-7） ----------

    /** 汇总当前主机的线路（含上次探测真实结果）；没有保存过主机时为空。 */
    fun refreshLines() {
        val active = runCatching { store.active() }.getOrNull()
        val lines = active?.let { runCatching { store.lines(it.id) }.getOrNull() }.orEmpty()
        _state.update { it.copy(lines = lines, activeHostId = active?.id) }
    }

    /** 打开「添加线路」对话框；还没有保存主机时如实提示（不伪造一条可用线路）。 */
    fun openLineEditor() {
        val active = runCatching { store.active() }.getOrNull()
        _state.update {
            it.copy(
                lineEditor = LineEditorUi(
                    open = true,
                    priority = ((it.lines.minOfOrNull { line -> line.priority } ?: HostLines.PRIORITY_DEFAULT) + 10).toString(),
                    error = if (active == null) "先成功连接一次主机并保存，才能为它添加线路" else null
                )
            )
        }
    }

    /** 编辑已有线路的地址/标签/优先级（同一地址 id 稳定，探测历史保留）。 */
    fun editLine(lineId: String) {
        val line = runCatching { store.line(lineId) }.getOrNull() ?: return
        _state.update {
            it.copy(
                lineEditor = LineEditorUi(
                    open = true,
                    editingId = line.id,
                    url = line.url,
                    label = line.label,
                    priority = line.priority.toString()
                )
            )
        }
    }

    fun closeLineEditor() {
        _state.update { it.copy(lineEditor = LineEditorUi()) }
    }

    fun onLineUrlChange(value: String) {
        _state.update { it.copy(lineEditor = it.lineEditor.copy(url = value, error = null)) }
    }

    fun onLineLabelChange(value: String) {
        _state.update { it.copy(lineEditor = it.lineEditor.copy(label = value.take(40), error = null)) }
    }

    fun onLinePriorityChange(value: String) {
        _state.update {
            it.copy(lineEditor = it.lineEditor.copy(priority = value.filter { ch -> ch.isDigit() }.take(3), error = null))
        }
    }

    /** 保存线路；地址先过 HostUrl（远程明文 http 一律拒绝），失败保留草稿并显示原因。 */
    fun saveLineDraft() {
        val draft = _state.value.lineEditor
        val active = runCatching { store.active() }.getOrNull()
        if (active == null) {
            _state.update { it.copy(lineEditor = draft.copy(error = "先成功连接一次主机并保存，才能添加线路")) }
            return
        }
        val priority = draft.priority.trim().toIntOrNull()
        if (priority == null || priority !in 0..999) {
            _state.update { it.copy(lineEditor = draft.copy(error = "优先级需为 0–999 的整数")) }
            return
        }
        val line = runCatching { store.saveLine(active.id, draft.url, draft.label, priority) }.getOrNull()
        if (line == null) {
            _state.update {
                it.copy(lineEditor = draft.copy(error = "地址不合法：只填主机与端口；远程主机必须使用 https"))
            }
            return
        }
        runCatching { store.audit("line_saved", "${line.url} · priority=$priority") }
        val lines = runCatching { store.lines(active.id) }.getOrDefault(emptyList())
        _state.update {
            it.copy(lineEditor = LineEditorUi(), activeHostId = active.id, lines = lines)
        }
    }

    /** 删除线路；至少保留一条（否则主机没有可连地址）。 */
    fun removeLine(lineId: String) {
        val active = runCatching { store.active() }.getOrNull() ?: return
        val lines = runCatching { store.lines(active.id) }.getOrDefault(emptyList())
        if (lines.size <= 1) {
            _state.update { it.copy(lineEditor = it.lineEditor.copy(error = "至少保留一条线路")) }
            return
        }
        runCatching { store.removeLine(lineId) }
        runCatching { store.audit("line_removed", lineId) }
        val remaining = runCatching { store.lines(active.id) }.getOrDefault(emptyList())
        _state.update {
            it.copy(
                lines = remaining,
                activeHostId = active.id,
                lineEditor = it.lineEditor.copy(error = null)
            )
        }
    }

    /** 把某条线路设为当前并优先探测它（失败仍会按优先级试其它线路）。 */
    fun useLine(lineId: String) {
        val active = runCatching { store.active() }.getOrNull() ?: return
        val line = runCatching { store.lines(active.id) }.getOrDefault(emptyList())
            .firstOrNull { it.id == lineId } ?: return
        runCatching { store.activateLine(active.id, lineId) }
        _state.update {
            it.copy(
                urlInput = line.url,
                tokenInput = it.tokenInput.ifBlank { active.token },
                formError = null,
                lineNotice = null
            )
        }
        connect(restoring = false, preferredUrl = line.url)
    }

    /** 手动重试一条线路：先清掉它的冷却状态，再按优先级探测（冷却只挡自动排序）。 */
    fun retryLine(lineId: String) {
        val active = runCatching { store.active() }.getOrNull() ?: return
        val line = runCatching { store.lines(active.id) }.getOrDefault(emptyList())
            .firstOrNull { it.id == lineId } ?: return
        runCatching { store.recordProbe(lineId, HostLines.STATUS_UNKNOWN, "") }
        val lines = runCatching { store.lines(active.id) }.getOrDefault(emptyList())
        _state.update {
            it.copy(urlInput = line.url, formError = null, lines = lines, lineNotice = null)
        }
        connect(restoring = false, preferredUrl = line.url)
    }

    fun dismissLineNotice() {
        _state.update { it.copy(lineNotice = null) }
    }

    /** 切前端承载模式（Q1-B / ADR 0005）；只改 UI 偏好，不发请求。 */
    fun switchFrontMode(mode: FrontMode) {
        uiPrefs.setFrontMode(mode)
        _state.update { it.copy(frontMode = mode) }
    }

    fun onChatTextChange(value: String) {
        _state.update { it.copy(chat = it.chat.copy(text = value, error = null, receipt = null)) }
    }

    /** 自研对话面板发送：追加消息到当前任务（失败保留同一个幂等键）。 */
    fun sendChat() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val taskId = snapshot.selectedTaskId ?: return
        val text = snapshot.chat.text.trim()
        if (text.isEmpty()) {
            _state.update { it.copy(chat = it.chat.copy(error = "请输入消息")) }
            return
        }
        val gate = capabilityFailureFor(snapshot, "tasks", "任务")
        if (gate != null) {
            _state.update { it.copy(chat = it.chat.copy(error = gate)) }
            return
        }
        val key = snapshot.chat.idempotencyKey ?: newIdempotencyKey("chat")
        _state.update { it.copy(chat = it.chat.copy(sending = true, error = null, receipt = null, idempotencyKey = key)) }

        writeJob?.cancel()
        writeJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).sendMessage(taskId, text, key)
            }
            when (result) {
                is ApiResult.Success -> {
                    _state.update { it.copy(chat = ChatUi(receipt = "已发送")) }
                    openTask(taskId)
                }

                is ApiResult.Failure -> {
                    if (result.code == "NETWORK") {
                        val queued = withContext(Dispatchers.IO) {
                            store.enqueueWrite(
                                method = "POST",
                                path = "/tasks/" + taskId + "/messages",
                                idempotencyKey = key,
                                body = "{\"text\":" + JSONObject.quote(text) + "}"
                            )
                        }
                        if (queued >= 0) {
                            _state.update {
                                it.copy(
                                    chat = it.chat.copy(
                                        sending = false,
                                        error = "网络不可达：已加入待发队列（未生效），恢复后自动重试",
                                        idempotencyKey = key
                                    )
                                )
                            }
                            refreshOutboxCount()
                            return@launch
                        }
                    }
                    _state.update {
                        it.copy(
                            chat = it.chat.copy(
                                sending = false,
                                error = result.displayMessage(),
                                idempotencyKey = key
                            )
                        )
                    }
                }
            }
        }
    }

    fun onUrlChange(value: String) {
        _state.update { it.copy(urlInput = value, formError = null) }
    }

    fun onTokenChange(value: String) {
        _state.update { it.copy(tokenInput = value, formError = null) }
    }

    fun selectTab(index: Int) {
        val tab = CoreTab.fromIndex(index)
        _state.update {
            it.copy(
                nav = it.nav.selectTab(tab),
                taskDetail = LoadState.Idle,
                chat = ChatUi()
            )
        }
        ensureTabLoaded()
    }

    // ---------- v0.10.1 工具优先壳：路由导航与侧栏偏好 ----------

    /**
     * 壳内导航入口（侧栏筛选/工具入口/扩展入口共用）。
     * 核心根路由与筛选（/inbox?filter=、/tasks?status=）清栈切换；其余页压栈，返回键/返回按钮可回退。
     */
    fun openRoute(route: Route) {
        when (route) {
            is Route.Inbox, is Route.Tasks -> {
                _state.update {
                    if (it.route == route) it else it.copy(
                        nav = it.nav.goCore(route),
                        taskDetail = LoadState.Idle,
                        chat = ChatUi()
                    )
                }
                ensureTabLoaded()
            }

            Route.Me -> {
                _state.update {
                    if (it.route == route) it else it.copy(
                        nav = it.nav.goCore(route),
                        taskDetail = LoadState.Idle,
                        chat = ChatUi()
                    )
                }
            }

            is Route.TaskDetail -> openTask(route.taskId)
            Route.Audit -> openAudit()
            Route.BackendHealth -> openBackendHealth()
            is Route.Extension -> {
                _state.update {
                    if (it.route == route) it else it.copy(nav = it.nav.go(route))
                }
                ensureExtensionLoaded(route)
            }

            is Route.NotFound -> _state.update {
                if (it.route == route) it else it.copy(nav = it.nav.go(route))
            }
        }
    }

    /** 进入扩展页时按模块懒加载只读投影（pet → persona+emotion；memory → memory）。 */
    private fun ensureExtensionLoaded(route: Route.Extension) {
        when (route.moduleId) {
            "pet" -> {
                if (_state.value.persona is LoadState.Idle) loadPersona()
                if (_state.value.emotion is LoadState.Idle) loadEmotion()
            }

            "memory" -> if (_state.value.memory is LoadState.Idle) loadMemory()
        }
    }

    /** 返回上一页（系统返回键 / 顶栏返回）；已在核心根页时不动。 */
    fun navigateBack() {
        val snapshot = _state.value
        val next = snapshot.nav.back()
        if (next == snapshot.nav) return
        val leavingDetail = snapshot.route is Route.TaskDetail && next.route !is Route.TaskDetail
        if (leavingDetail) detailJob?.cancel()
        _state.update {
            it.copy(
                nav = next,
                taskDetail = if (leavingDetail) LoadState.Idle else it.taskDetail,
                chat = if (leavingDetail) ChatUi() else it.chat
            )
        }
        ensureTabLoaded()
    }

    /** 宽屏（≥840dp）左侧栏折叠开关：240dp ↔ 72dp。 */
    fun toggleLeftSidebar() {
        val collapsed = !_state.value.sidebars.leftCollapsed
        uiPrefs.setLeftCollapsed(collapsed)
        _state.update { it.copy(sidebars = it.sidebars.copy(leftCollapsed = collapsed)) }
    }

    /** 中屏（600–839dp）左侧栏展开开关：默认 72dp 图标栏 ↔ 240dp（单独持久化）。 */
    fun toggleMediumLeftSidebar() {
        val expanded = !_state.value.sidebars.mediumLeftExpanded
        uiPrefs.setMediumLeftExpanded(expanded)
        _state.update { it.copy(sidebars = it.sidebars.copy(mediumLeftExpanded = expanded)) }
    }

    fun toggleRightSidebar() {
        val collapsed = !_state.value.sidebars.rightCollapsed
        uiPrefs.setRightCollapsed(collapsed)
        _state.update { it.copy(sidebars = it.sidebars.copy(rightCollapsed = collapsed)) }
    }

    // ---------- v0.9 本地审计查看（只读） ----------

    fun openAudit() {
        _state.update {
            if (it.route == Route.Audit) it else it.copy(nav = it.nav.go(Route.Audit))
        }
        loadAudit()
    }

    fun closeAudit() {
        navigateBack()
    }

    fun openBackendHealth() {
        _state.update {
            if (it.route == Route.BackendHealth) it else it.copy(nav = it.nav.go(Route.BackendHealth))
        }
    }

    fun closeBackendHealth() {
        navigateBack()
    }

    fun loadAudit() {
        _state.update { it.copy(audit = LoadState.Loading) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { store.auditEntries(limit = 200) }
            }
            result.fold(
                onSuccess = { entries ->
                    _state.update { it.copy(audit = LoadState.Ready(entries)) }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(audit = LoadState.Failed("读取本地审计失败：${error.message ?: error.javaClass.simpleName}"))
                    }
                }
            )
        }
    }

    // ---------- v0.9 后端 /health 分项 ----------

    fun onBackendUrlChange(value: String) {
        uiPrefs.setBackendUrl(value)
        _state.update { it.copy(backendUrl = value) }
    }

    fun checkBackendHealth() {
        val snapshot = _state.value
        val check = HostUrl.check(snapshot.backendUrl)
        if (check is HostUrl.Check.Rejected) {
            _state.update { it.copy(backendHealth = LoadState.Failed("后端地址无效：${check.reason}")) }
            return
        }
        val baseUrl = (check as HostUrl.Check.Ok).baseUrl
        _state.update { it.copy(backendHealth = LoadState.Loading) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                BackendHealthClient.fetch(baseUrl)
            }
            when (result) {
                is ApiResult.Success -> _state.update {
                    it.copy(backendHealth = LoadState.Ready(result.value))
                }

                is ApiResult.Failure -> _state.update {
                    it.copy(backendHealth = LoadState.Failed(result.displayMessage()))
                }
            }
        }
    }

    /** 用户在连接页点「连接并进入」。 */
    fun connect() = connect(restoring = false)

    /** 工作台顶部「刷新」或不可达页「重试」。 */
    fun refresh() {
        if (_state.value.connection is Connection.Connected) {
            connect(restoring = true)
        } else {
            connect(restoring = false)
        }
    }

    /** 回到连接页（保留已填内容）。 */
    fun editConnection() {
        connectJob?.cancel()
        healthJob?.cancel()
        val active = runCatching { store.active() }.getOrNull()
        val lines = active?.let { runCatching { store.lines(it.id) }.getOrNull() }.orEmpty()
        _state.update {
            it.copy(
                screen = Screen.Connect,
                connection = Connection.Idle,
                formError = null,
                activeHostId = active?.id,
                lines = lines,
                lineEditor = LineEditorUi(),
                lineNotice = null
            )
        }
    }

    /** 清除保存的连接信息。 */
    fun disconnect() {
        connectJob?.cancel()
        healthJob?.cancel()
        eventsJob?.cancel()
        approvalsJob?.cancel()
        healthProbe.reset()
        inboxJob?.cancel()
        tasksJob?.cancel()
        detailJob?.cancel()
        store.clear()
        currentToken = ""
        _state.value = UiState(
            screen = Screen.Connect,
            urlInput = "",
            tokenInput = "",
            connection = Connection.Idle,
            // 界面偏好不随连接清除：断开后重连仍保留侧栏折叠/前端承载/后端地址。
            sidebars = uiPrefs.sidebars(),
            frontMode = uiPrefs.frontMode(),
            backendUrl = uiPrefs.backendUrl(),
            pet = PetUi(name = petPrefs.name(), skinId = petPrefs.skinId())
        )
    }

    /**
     * 重连/刷新成功后保留当前核心页（含筛选 query），子页回落到来源核心页；
     * 避免刷新详情/筛选页时被无条件重置到 `/inbox`。
     */
    private fun preservedCoreRoute(nav: NavState): Route {
        val current = nav.route
        if (current is Route.Inbox || current is Route.Tasks) return current
        val fromStack = nav.backStack.lastOrNull {
            it is Route.Inbox || it is Route.Tasks || it is Route.Me
        }
        return fromStack ?: current.coreTab.rootRoute
    }

    // ---------- v0.2 只读投影 ----------

    fun loadInbox() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "inbox", "收件箱")
        if (gate != null) {
            _state.update { it.copy(inbox = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(inbox = LoadState.Loading) }
        inboxJob?.cancel()
        inboxJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).fetchInbox()
            }
            when (result) {
                is ApiResult.Success -> _state.update { it.copy(inbox = LoadState.Ready(result.value)) }
                is ApiResult.Failure -> _state.update { it.copy(inbox = LoadState.Failed(result.displayMessage())) }
            }
        }
    }

    /**
     * 审批队列（v0.8）：approvals 能力非 ready 时**不发请求**，直接显示原因码
     * （如 NO_PROVIDER），绝不用空列表冒充「没有待审批」。
     */
    fun loadApprovals() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "approvals", "审批")
        if (gate != null) {
            approvalsJob?.cancel()
            _state.update { it.copy(approvals = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(approvals = LoadState.Loading) }
        approvalsJob?.cancel()
        approvalsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).fetchApprovals()
            }
            when (result) {
                is ApiResult.Success -> _state.update { it.copy(approvals = LoadState.Ready(result.value)) }
                is ApiResult.Failure -> _state.update {
                    it.copy(approvals = LoadState.Failed(result.displayMessage()))
                }
            }
        }
    }

    /** 点选审批条目：展开/收起决定操作；切换时清空上一条的理由草稿。 */
    fun toggleApproval(approvalId: String) {
        _state.update {
            val expanded = if (it.approvalUi.expandedId == approvalId) null else approvalId
            it.copy(approvalUi = ApprovalUi(expandedId = expanded, reason = ""))
        }
    }

    fun onApprovalReasonChange(value: String) {
        _state.update {
            it.copy(approvalUi = it.approvalUi.copy(reason = value.take(1000)))
        }
    }

    fun loadTasks() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "tasks", "任务")
        if (gate != null) {
            _state.update { it.copy(tasks = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(tasks = LoadState.Loading, loadMoreError = null) }
        tasksJob?.cancel()
        tasksJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).fetchTasks()
            }
            when (result) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        tasks = LoadState.Ready(result.value),
                        // 全量重取完成：断档提示收掉，事件基线由下一次拉取重建。
                        events = it.events.copy(gap = false)
                    )
                }
                is ApiResult.Failure -> _state.update { it.copy(tasks = LoadState.Failed(result.displayMessage())) }
            }
        }
    }

    fun loadMoreTasks() {
        val snapshot = _state.value
        if (snapshot.loadingMoreTasks) return
        val connection = snapshot.connection as? Connection.Connected ?: return
        val page = (snapshot.tasks as? LoadState.Ready)?.value ?: return
        val cursor = page.nextCursor ?: return

        _state.update { it.copy(loadingMoreTasks = true, loadMoreError = null) }
        tasksJob?.cancel()
        tasksJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).fetchTasks(cursor = cursor)
            }
            when (result) {
                is ApiResult.Success -> {
                    val next = result.value
                    _state.update { state ->
                        val current = (state.tasks as? LoadState.Ready)?.value
                        if (current == null) {
                            state.copy(loadingMoreTasks = false)
                        } else {
                            state.copy(
                                tasks = LoadState.Ready(
                                    current.copy(
                                        items = current.items + next.items,
                                        nextCursor = next.nextCursor,
                                        availability = next.availability
                                    )
                                ),
                                loadingMoreTasks = false
                            )
                        }
                    }
                }

                is ApiResult.Failure -> _state.update {
                    it.copy(loadingMoreTasks = false, loadMoreError = result.displayMessage())
                }
            }
        }
    }

    /**
     * 拉 `/events` 增量（G-46）：游标由 [EventFeed] 维护，`gap` 时全量重取任务并把游标归零。
     * 只在连接可用、能力已就绪且非离线时执行；离开工作台即停止（ADR 0004，不做后台轮询）。
     */
    fun pullEvents() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        if (connection.offline) return
        val capability = connection.meta.capabilities.firstOrNull { it.key == "events" } ?: return
        if (capability.status != "ready") return
        if (eventsJob?.isActive == true) return
        val cursor = snapshot.events.cursor
        eventsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).fetchEvents(cursor)
            }
            when (result) {
                is ApiResult.Success -> {
                    val page = result.value
                    _state.update { it.copy(events = EventFeed.onPage(it.events, page)) }
                    if (page.gap) {
                        store.audit("events_gap", "游标断档，全量重取任务", traceId = result.traceId.orEmpty())
                        _state.update {
                            it.copy(events = EventFeed.afterFullRefresh(it.events).copy(gap = true))
                        }
                        loadTasks()
                    }
                }

                is ApiResult.Failure -> _state.update {
                    it.copy(events = EventFeed.onFailure(it.events, result.displayMessage()))
                }
            }
        }
    }

    fun openTask(taskId: String) {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        _state.update {
            it.copy(
                nav = it.nav.go(Route.TaskDetail(taskId)),
                taskDetail = LoadState.Loading,
                chat = ChatUi()
            )
        }
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).fetchTask(taskId)
            }
            if (_state.value.selectedTaskId != taskId) return@launch
            when (result) {
                is ApiResult.Success -> _state.update { it.copy(taskDetail = LoadState.Ready(result.value)) }
                is ApiResult.Failure -> _state.update { it.copy(taskDetail = LoadState.Failed(result.displayMessage())) }
            }
        }
    }

    fun closeTask() {
        detailJob?.cancel()
        _state.update { it.copy(nav = it.nav.back(), taskDetail = LoadState.Idle, chat = ChatUi()) }
    }

    // ---------- v0.3 写路径 ----------

    fun openDispatch() {
        _state.update {
            it.copy(
                dispatch = DispatchUi(open = true, idempotencyKey = newIdempotencyKey("dispatch"))
            )
        }
    }

    fun closeDispatch() {
        _state.update { it.copy(dispatch = DispatchUi()) }
    }

    fun onDispatchGoalChange(value: String) {
        _state.update {
            val goal = value.take(2000)
            val decision = routeDecisionFor(it, goal)
            it.copy(
                dispatch = it.dispatch.copy(
                    goal = goal,
                    error = null,
                    routeNotice = decision?.summary(),
                    clarifyHint = decision?.clarifyHint()
                )
            )
        }
    }

    /** 切换派活方式：不丢弃另一种方式已填的内容。 */
    fun setDispatchMode(mode: DispatchMode) {
        _state.update {
            val dispatch = it.dispatch
            val goal = if (mode == DispatchMode.STRUCTURED) DispatchBrief.compose(dispatch.fields) else dispatch.goal
            val decision = routeDecisionFor(it, goal)
            it.copy(
                dispatch = dispatch.copy(
                    mode = mode,
                    goal = goal,
                    error = null,
                    routeNotice = decision?.summary(),
                    clarifyHint = decision?.clarifyHint()
                )
            )
        }
    }

    /**
     * 结构化目标书单字段输入：写入后立即重算 goal（供二次确认展示同一份全文），
     * 超长由 [DispatchBrief.issues] 在提交前拦下，这里不做静默截断。
     */
    fun onDispatchFieldChange(key: String, value: String) {
        _state.update {
            val fields = DispatchBrief.withField(it.dispatch.fields, key, value)
            val goal = DispatchBrief.compose(fields)
            val decision = routeDecisionFor(it, goal)
            it.copy(
                dispatch = it.dispatch.copy(
                    fields = fields,
                    goal = goal,
                    error = null,
                    routeNotice = decision?.summary(),
                    clarifyHint = decision?.clarifyHint()
                )
            )
        }
    }

    fun requestDispatchConfirm() {
        val snapshot = _state.value
        val dispatch = snapshot.dispatch
        val goal = if (dispatch.mode == DispatchMode.STRUCTURED) {
            DispatchBrief.compose(dispatch.fields)
        } else {
            dispatch.goal.trim()
        }
        if (dispatch.mode == DispatchMode.STRUCTURED) {
            val issues = DispatchBrief.issues(dispatch.fields)
            if (issues.isNotEmpty()) {
                _state.update { it.copy(dispatch = it.dispatch.copy(goal = goal, error = issues.joinToString("；"))) }
                return
            }
        }
        if (goal.isEmpty()) {
            _state.update { it.copy(dispatch = it.dispatch.copy(error = "请填写目标描述")) }
            return
        }
        if (dispatch.clarifyHint != null) {
            _state.update { it.copy(dispatch = it.dispatch.copy(error = dispatch.clarifyHint)) }
            return
        }
        val gate = capabilityFailureFor(snapshot, "dispatch", "派活")
        if (gate != null) {
            _state.update { it.copy(dispatch = it.dispatch.copy(error = gate)) }
            return
        }
        val key = snapshot.dispatch.idempotencyKey ?: newIdempotencyKey("dispatch")
        _state.update {
            it.copy(dispatch = it.dispatch.copy(goal = goal, confirmOpen = true, error = null, idempotencyKey = key))
        }
    }

    fun cancelDispatchConfirm() {
        _state.update { it.copy(dispatch = it.dispatch.copy(confirmOpen = false)) }
    }

    fun confirmDispatch() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val dispatch = snapshot.dispatch
        val goal = if (dispatch.mode == DispatchMode.STRUCTURED) {
            DispatchBrief.compose(dispatch.fields)
        } else {
            dispatch.goal.trim()
        }
        val title = if (dispatch.mode == DispatchMode.STRUCTURED) DispatchBrief.title(dispatch.fields) else null
        val key = dispatch.idempotencyKey ?: newIdempotencyKey("dispatch")
        if (goal.isEmpty()) {
            _state.update { it.copy(dispatch = it.dispatch.copy(confirmOpen = false, error = "请填写目标描述")) }
            return
        }

        _state.update {
            it.copy(dispatch = it.dispatch.copy(confirmOpen = false, submitting = true, error = null, receipt = null))
        }
        writeJob?.cancel()
        writeJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).dispatch(goal, key, title)
            }
            when (result) {
                is ApiResult.Success -> {
                    val receipt = listOfNotNull(
                        result.value.taskId?.let { "taskId=$it" },
                        result.value.operationId?.let { "operationId=$it" }
                    ).joinToString(" · ").ifBlank { "已受理" }
                    _state.update {
                        it.copy(
                            dispatch = DispatchUi(receipt = receipt),
                            tasks = LoadState.Idle
                        )
                    }
                    if (_state.value.tab == 1) loadTasks()
                }

                is ApiResult.Failure -> _state.update {
                    // 失败保留表单与同一个幂等键，便于真正幂等重试
                    it.copy(
                        dispatch = it.dispatch.copy(
                            submitting = false,
                            error = result.displayMessage(),
                            idempotencyKey = key
                        )
                    )
                }
            }
        }
    }

    fun dismissDispatchReceipt() {
        _state.update { it.copy(dispatch = DispatchUi()) }
    }

    fun requestTaskAction(taskId: String, action: String) {
        val snapshot = _state.value
        val gate = capabilityFailureFor(snapshot, "tasks", "任务")
        if (gate != null) {
            _state.update { it.copy(write = WriteUi(error = gate)) }
            return
        }
        val version = currentTaskVersion(snapshot)
        _state.update {
            it.copy(write = WriteUi(confirm = WriteConfirm.TaskAction(taskId, action, version)))
        }
    }

    fun requestApprovalDecision(approvalId: String, decision: String, reason: String, expectedVersion: Int) {
        val snapshot = _state.value
        val gate = capabilityFailureFor(snapshot, "approvals", "审批")
        if (gate != null) {
            _state.update { it.copy(write = WriteUi(error = gate)) }
            return
        }
        if (decision == "reject" && reason.isBlank()) {
            _state.update { it.copy(write = WriteUi(error = "拒绝必须填写理由")) }
            return
        }
        if (reason.length > 1000) {
            _state.update { it.copy(write = WriteUi(error = "理由不能超过 1000 字")) }
            return
        }
        _state.update {
            it.copy(write = WriteUi(confirm = WriteConfirm.Approval(approvalId, decision, reason.trim(), expectedVersion)))
        }
    }

    fun cancelWrite() {
        _state.update { it.copy(write = WriteUi()) }
    }

    fun confirmWrite() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val confirm = snapshot.write.confirm ?: return
        _state.update { it.copy(write = it.write.copy(confirm = null, submitting = true, error = null, receipt = null)) }

        writeJob?.cancel()
        writeJob = viewModelScope.launch {
            val key = newIdempotencyKey("write")
            val outcome: String = when (confirm) {
                is WriteConfirm.TaskAction -> {
                    val result = withContext(Dispatchers.IO) {
                        HostApi(connection.hostUrl, currentToken)
                            .taskAction(confirm.taskId, confirm.action, confirm.expectedVersion, key)
                    }
                    when (result) {
                        is ApiResult.Success -> {
                            val value = result.value
                            val receipt = "动作=${value.action} 状态=${value.status}" +
                                (value.taskVersion?.let { " · taskVersion=$it" } ?: "")
                            _state.update { it.copy(write = WriteUi(receipt = receipt)) }
                            openTask(confirm.taskId)
                            receipt
                        }

                        is ApiResult.Failure -> {
                            _state.update { it.copy(write = WriteUi(error = result.displayMessage())) }
                            result.code
                        }
                    }
                }

                is WriteConfirm.Approval -> {
                    val body = JSONObject()
                        .put("decision", confirm.decision)
                        .put("expectedVersion", confirm.expectedVersion)
                    if (confirm.reason.isNotBlank()) body.put("reason", confirm.reason)
                    val path = "/approvals/${encodePathSegment(confirm.approvalId)}/decision"
                    val result = withContext(Dispatchers.IO) {
                        HostApi(connection.hostUrl, currentToken).approvalDecision(
                            confirm.approvalId,
                            confirm.decision,
                            confirm.reason,
                            confirm.expectedVersion,
                            key
                        )
                    }
                            when (result) {
                                is ApiResult.Success -> {
                                    val value = result.value
                                    val receipt = "审批=${value.approvalId} 决定=${value.decision} 状态=${value.status}" +
                                        (value.approvalVersion?.let { " · version=$it" } ?: "")
                                    _state.update {
                                        it.copy(
                                            write = WriteUi(receipt = receipt),
                                            approvals = LoadState.Idle,
                                            approvalUi = ApprovalUi(),
                                            inbox = LoadState.Idle
                                        )
                                    }
                                    // 不做乐观删除：成功后重取队列（FR-7），收件箱也同步刷新。
                                    loadApprovals()
                                    if (_state.value.tab == 0) loadInbox()
                                    receipt
                                }

                                is ApiResult.Failure -> {
                                    if (result.code == "NETWORK") {
                                        // FR-6：网络不可达时入本地 outbox，保留同一个幂等键供重放。
                                        val queued = withContext(Dispatchers.IO) {
                                            store.enqueueWrite(
                                                method = "POST",
                                                path = path,
                                                idempotencyKey = key,
                                                body = body.toString()
                                            )
                                        }
                                        if (queued >= 0) {
                                            _state.update {
                                                it.copy(
                                                    write = WriteUi(
                                                        error = "网络不可达：审批决定已加入待发队列（未生效），恢复后自动重试"
                                                    )
                                                )
                                            }
                                            refreshOutboxCount()
                                            return@launch
                                        }
                                    }
                                    val conflict = result.code == "CONFLICT" &&
                                        (result.reason == "VERSION_CONFLICT" || result.reason == "ACTION_NOT_ALLOWED")
                                    val message = result.displayMessage() +
                                        if (conflict) "；已重新读取审批队列" else ""
                                    _state.update { it.copy(write = WriteUi(error = message)) }
                                    when {
                                        // FR-5：版本冲突 / 已被处理 → 说明情况并重取队列。
                                        conflict -> loadApprovals()
                                        result.code == "CAPABILITY_UNAVAILABLE" -> _state.update {
                                            it.copy(
                                                approvals = LoadState.Failed(
                                                    "审批能力不可用（${result.reason ?: "unavailable"}）"
                                                )
                                            )
                                        }
                                    }
                                    result.code
                                }
                            }
                }
            }
            if (outcome.isBlank()) return@launch
        }
    }

    fun dismissWrite() {
        _state.update { it.copy(write = WriteUi()) }
    }

    /** 详情里可用的 expectedVersion；契约未给版本时按 0 处理（服务端会以 VERSION_CONFLICT 拒绝）。 */
    private fun currentTaskVersion(snapshot: UiState): Int {
        val detail = (snapshot.taskDetail as? LoadState.Ready)?.value
        val summary = (snapshot.tasks as? LoadState.Ready)?.value?.items
            ?.firstOrNull { it.id == snapshot.selectedTaskId }
        return summary?.version ?: detail?.let { 0 } ?: 0
    }

    /** FR-2：把路由判定压成一行展示文本；未连接时按「能力未探测」处理，不据此拦截。 */
    private fun routeDecisionFor(snapshot: UiState, goal: String): RouteDecision? {
        if (goal.isBlank()) return null
        val connection = snapshot.connection as? Connection.Connected
        val caps = connection?.meta?.capabilities
            ?.filter { it.status == "ready" }
            ?.map { it.key }
            ?.toSet()
            ?: emptySet()
        return RequestRouter.route(RouteInput(text = goal, capabilities = caps))
    }

    private fun capabilityFailureFor(snapshot: UiState, key: String, label: String): String? {
        val connection = snapshot.connection as? Connection.Connected ?: return "$label 需要先连接主机"
        return capabilityFailure(connection, key, label)
    }

    /** 刷新待发队列条数（UI 徽标用）。 */
    fun refreshOutboxCount() {
        val count = runCatching { store.pendingCount() }.getOrDefault(0)
        _state.update { it.copy(outboxPending = count) }
    }

    /**
     * 重放本地待发写队列（幂等键复用）：
     * - 成功 → 删除条目；
     * - 网络失败 → 指数退避后再试（条目保留）；
     * - 业务失败（4xx/5xx 非网络）→ 不自动重试，记审计并丢弃条目，由用户重新操作。
     */
    fun flushOutbox() {
        val connection = _state.value.connection as? Connection.Connected ?: return
        viewModelScope.launch {
            val pending = withContext(Dispatchers.IO) { store.pendingWrites() }
            if (pending.isEmpty()) {
                refreshOutboxCount()
                return@launch
            }
            val outcomes = withContext(Dispatchers.IO) {
                pending.map { entry ->
                    val result = HostApi(connection.hostUrl, currentToken)
                        .postRaw(entry.path, entry.body, entry.idempotencyKey)
                    entry to result
                }
            }
            var dropped = 0
            var rejected = ""
            outcomes.forEach { (entry, result) ->
                when (result) {
                    is ApiResult.Success -> {
                        store.markWriteSent(entry.id)
                        store.audit("outbox_sent", entry.path, traceId = result.traceId.orEmpty())
                    }

                    is ApiResult.Failure -> {
                        if (result.code == "NETWORK") {
                            store.rescheduleWrite(entry.id, result.message.take(200), entry.attempts + 1)
                        } else {
                            store.markWriteSent(entry.id)
                            store.audit(
                                "outbox_rejected",
                                "${entry.path} · ${result.code}",
                                traceId = result.traceId.orEmpty()
                            )
                            dropped += 1
                            rejected = result.code
                        }
                    }
                }
            }
            refreshOutboxCount()
            if (dropped > 0) {
                _state.update {
                    it.copy(write = it.write.copy(error = "待发队列有 $dropped 条被宿主拒绝（$rejected），请重新操作"))
                }
            }
            if (outcomes.any { (_, r) -> r is ApiResult.Success }) {
                if (_state.value.tab == 0) {
                    loadInbox()
                    loadApprovals()
                } else if (_state.value.tab == 1) {
                    loadTasks()
                }
            }
        }
    }

    private fun newIdempotencyKey(kind: String): String {
        val time = System.currentTimeMillis().toString(36)
        val random = (1..8).map { (('a'..'z') + ('0'..'9')).random() }.joinToString("")
        return "app-$kind-$time-$random"
    }

    /**
     * 前台探活（G-21）：按 [HealthProbe] 的节奏调 `/health`。
     * 成功刷新健康与时间；失败指数退避，达阈值后把 connection 标为 offline（能力表仍保留）。
     * 不做后台周期轮询——离开工作台/断开连接即停止（A19 / ADR 0004）。
     */
    private fun startHealthLoop() {
        healthJob?.cancel()
        healthProbe.reset()
        healthJob = viewModelScope.launch {
            while (isActive) {
                delay(healthProbe.nextDelayMs())
                val current = _state.value.connection as? Connection.Connected ?: break
                val result = withContext(Dispatchers.IO) {
                    HostApi(current.hostUrl, currentToken).fetchHealth()
                }
                val latest = _state.value.connection as? Connection.Connected ?: break
                if (result is ApiResult.Success) {
                    val outcome = healthProbe.onSuccess()
                    _state.update {
                        it.copy(
                            connection = latest.copy(
                                health = result.value,
                                checkedAt = System.currentTimeMillis(),
                                offline = false,
                                probeFailures = 0
                            )
                        )
                    }
                    pullEvents()
                    store.markSeen("reachable")
                    if (outcome.becameOnline) {
                        store.audit("health_recovered", traceId = result.traceId.orEmpty())
                        if (_state.value.tab == 0) {
                            loadInbox()
                            loadApprovals()
                        } else if (_state.value.tab == 1) {
                            loadTasks()
                        }
                        flushOutbox()
                    }
                } else {
                    val outcome = healthProbe.onFailure()
                    store.markSeen("unreachable")
                    if (outcome.becameOffline) {
                        store.audit(
                            "health_offline",
                            "连续 ${healthProbe.consecutiveFailures} 次探活失败",
                            traceId = (result as? ApiResult.Failure)?.traceId.orEmpty()
                        )
                    }
                    _state.update {
                        it.copy(
                            connection = latest.copy(
                                offline = outcome.offline,
                                probeFailures = healthProbe.consecutiveFailures
                            )
                        )
                    }
                }
            }
        }
    }

    // ---------- v0.11 记忆 / 人格 / 情绪只读投影 ----------

    /** 记忆只读投影（GET /memory）；能力 memory 非 ready 时直接显示原因，不发请求。 */
    fun loadMemory() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "memory", "记忆")
        if (gate != null) {
            _state.update { it.copy(memory = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(memory = LoadState.Loading) }
        memoryJob?.cancel()
        memoryJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).fetchMemory()
            }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            when (result) {
                is ApiResult.Success -> _state.update { it.copy(memory = LoadState.Ready(result.value)) }
                is ApiResult.Failure -> _state.update { it.copy(memory = LoadState.Failed(result.displayMessage())) }
            }
        }
    }

    /** v1.2 记忆编辑（写）：幂等键 + expectedVersion；成功回执写 memorySaveMessage 并重读。 */
    fun updateMemory(id: String, content: String, expectedVersion: Int) {
        val text = content.trim()
        if (text.isEmpty()) { _state.update { it.copy(memorySaveMessage = "内容不能为空") }; return }
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "memory-write", "记忆写入")
        if (gate != null) { _state.update { it.copy(memorySaveMessage = gate) }; return }
        val key = newIdempotencyKey("memory")
        _state.update { it.copy(memorySaveMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).updateMemory(id, text, expectedVersion, key) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            when (result) {
                is ApiResult.Success -> {
                    _state.update { it.copy(memorySaveMessage = "已保存（v" + (result.value.version?.toString() ?: "?") + "）") }
                    loadMemory()
                }
                is ApiResult.Failure -> _state.update { it.copy(memorySaveMessage = result.displayMessage()) }
            }
        }
    }

    /** v1.2 记忆导入（写）：按行拆分内容，幂等键；成功后重读记忆。 */
    fun importMemories(text: String) {
        val contents = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (contents.isEmpty()) { _state.update { it.copy(memoryImportMessage = "导入内容不能为空") }; return }
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "memory-write", "记忆写入")
        if (gate != null) { _state.update { it.copy(memoryImportMessage = gate) }; return }
        val key = newIdempotencyKey("memimport")
        _state.update { it.copy(memoryImportMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).importMemories(contents, null, key) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            when (result) {
                is ApiResult.Success -> {
                    _state.update { it.copy(memoryImportMessage = "已导入 " + result.value.written + " 条") }
                    loadMemory()
                }
                is ApiResult.Failure -> _state.update { it.copy(memoryImportMessage = result.displayMessage()) }
            }
        }
    }

    /** v1.2 记忆策略读（能力 memory-write）。 */
    fun loadMemoryPolicies() {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "memory-write", "记忆写入")
        if (gate != null) { _state.update { it.copy(memoryPoliciesView = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(memoryPoliciesView = LoadState.Loading) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchMemoryPolicies() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(memoryPoliciesView = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v1.2 记忆策略写：key=value 每行一条，幂等键 + expectedVersion。 */
    fun saveMemoryPolicies(text: String) {
        val policies = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { line ->
            val k = line.substringBefore("=").trim()
            if (k.isEmpty()) null else MemoryPolicySetting(key = k, value = line.substringAfter("=", "").trim().takeIf { it.isNotEmpty() })
        }
        if (policies.isEmpty()) { _state.update { it.copy(memoryPolicySaveMessage = "策略内容不能为空") }; return }
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "memory-write", "记忆写入")
        if (gate != null) { _state.update { it.copy(memoryPolicySaveMessage = gate) }; return }
        val expected = (_state.value.memoryPoliciesView as? LoadState.Ready)?.value?.version ?: 0
        val idemKey = newIdempotencyKey("mempolicy")
        _state.update { it.copy(memoryPolicySaveMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).saveMemoryPolicies(policies, expected, idemKey) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            when (result) {
                is ApiResult.Success -> _state.update { it.copy(memoryPoliciesView = LoadState.Ready(result.value), memoryPolicySaveMessage = "已保存（v" + (result.value.version?.toString() ?: "?") + "）") }
                is ApiResult.Failure -> _state.update { it.copy(memoryPolicySaveMessage = result.displayMessage()) }
            }
        }
    }

    /** v1.2 记忆合并（写）：保留 targetId，吸收 absorbIds；幂等键 + expectedVersion。 */
    fun mergeMemory(targetId: String, targetVersion: Int, absorbIds: List<String>) {
        if (absorbIds.isEmpty()) { _state.update { it.copy(memorySaveMessage = "请选择至少两条记忆") }; return }
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "memory-write", "记忆写入")
        if (gate != null) { _state.update { it.copy(memorySaveMessage = gate) }; return }
        val idemKey = newIdempotencyKey("memmerge")
        _state.update { it.copy(memorySaveMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).mergeMemory(targetId, absorbIds, targetVersion, idemKey) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            when (result) {
                is ApiResult.Success -> { _state.update { it.copy(memorySaveMessage = "已合并，吸收 " + result.value.absorbed.size + " 条") }; loadMemory() }
                is ApiResult.Failure -> _state.update { it.copy(memorySaveMessage = result.displayMessage()) }
            }
        }
    }

    /** v1.4 dsh-api 转发：namespace/method/args(JSON 文本,可空) → 结果四态；无 provider 时 503 原因透出。 */
    /** v1.4 dsh-api 列命名空间（只读；插件未加载时 503 原因透出）。 */
    fun loadDshApiNamespaces() {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        _state.update { it.copy(dshNamespaces = LoadState.Loading) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).listDshApiNamespaces() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(dshNamespaces = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    fun callDshApi(namespace: String, method: String, argsJson: String?) {
        val ns = namespace.trim()
        val m = method.trim()
        if (ns.isEmpty() || m.isEmpty()) { _state.update { it.copy(dshApiResult = LoadState.Failed("namespace/method 必填")) }; return }
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val args = runCatching { org.json.JSONObject(argsJson?.takeIf { it.isNotBlank() } ?: "{}") }.getOrElse {
            _state.update { st -> st.copy(dshApiResult = LoadState.Failed("args 不是合法 JSON")) }
            return
        }
        _state.update { it.copy(dshApiResult = LoadState.Loading) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).callDshApi(ns, m, args) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(dshApiResult = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** 人格只读投影（GET /persona）；宠物名称/设定只来自宿主。 */
    fun loadPersona() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "persona", "人格")
        if (gate != null) {
            _state.update { it.copy(persona = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(persona = LoadState.Loading) }
        personaJob?.cancel()
        personaJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).fetchPersona()
            }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            when (result) {
                is ApiResult.Success -> _state.update { it.copy(persona = LoadState.Ready(result.value)) }
                is ApiResult.Failure -> _state.update { it.copy(persona = LoadState.Failed(result.displayMessage())) }
            }
        }
    }

    /** 情绪只读投影（GET /emotion）；情绪不在 App 侧推算/伪造。 */
    fun loadEmotion() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "emotion", "情绪")
        if (gate != null) {
            _state.update { it.copy(emotion = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(emotion = LoadState.Loading) }
        emotionJob?.cancel()
        emotionJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).fetchEmotion()
            }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            when (result) {
                is ApiResult.Success -> _state.update { it.copy(emotion = LoadState.Ready(result.value)) }
                is ApiResult.Failure -> _state.update { it.copy(emotion = LoadState.Failed(result.displayMessage())) }
            }
        }
    }

    /** v0.11.2 模型与用量只读投影：能力未就绪即显示原因，不发请求；任一端点失败则整体失败（不混入半截数据）。 */
    fun loadModels() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "models", "模型")
            ?: capabilityFailure(connection, "providers", "线路")
            ?: capabilityFailure(connection, "usage", "用量")
        if (gate != null) {
            _state.update { it.copy(modelsView = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(modelsView = LoadState.Loading) }
        modelsJob?.cancel()
        modelsJob = viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val api = HostApi(connection.hostUrl, currentToken)
                val providers = api.fetchProviders()
                val models = api.fetchModels()
                val usage = api.fetchUsage()
                when {
                    providers is ApiResult.Failure -> providers.displayMessage()
                    models is ApiResult.Failure -> models.displayMessage()
                    usage is ApiResult.Failure -> usage.displayMessage()
                    else -> ModelsOverview(
                        providers = (providers as ApiResult.Success).value,
                        models = (models as ApiResult.Success).value,
                        usage = (usage as ApiResult.Success).value
                    )
                }
            }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                it.copy(
                    modelsView = if (outcome is String) LoadState.Failed(outcome) else LoadState.Ready(outcome as ModelsOverview)
                )
            }
        }
    }

    /** v0.13 智能体只读投影：能力未就绪即显示原因，不发请求。 */
    fun loadAgents() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "agents", "智能体")
        if (gate != null) {
            _state.update { it.copy(agentsView = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(agentsView = LoadState.Loading) }
        agentsJob?.cancel()
        agentsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchAgents() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                it.copy(
                    agentsView = when (result) {
                        is ApiResult.Success -> LoadState.Ready(result.value)
                        is ApiResult.Failure -> LoadState.Failed(result.displayMessage())
                    }
                )
            }
        }
    }

    /** v0.13 项目只读投影：能力未就绪即显示原因，不发请求。 */
    fun loadProjects() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "projects", "项目")
        if (gate != null) {
            _state.update { it.copy(projectsView = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(projectsView = LoadState.Loading) }
        projectsJob?.cancel()
        projectsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchProjects() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                it.copy(
                    projectsView = when (result) {
                        is ApiResult.Success -> LoadState.Ready(result.value)
                        is ApiResult.Failure -> LoadState.Failed(result.displayMessage())
                    }
                )
            }
        }
    }

    /** v0.24 AGENT-002 智能体详情只读：能力未就绪即显示原因，不发请求。 */
    fun loadAgentDetail(id: String) {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "agents", "智能体")
        if (gate != null) { _state.update { it.copy(agentDetail = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(agentDetail = LoadState.Loading) }
        agentDetailJob?.cancel()
        agentDetailJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchAgentDetail(id) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(agentDetail = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v0.24 PROJ-002 项目详情只读：能力未就绪即显示原因，不发请求。 */
    fun loadProjectDetail(id: String) {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "projects", "项目")
        if (gate != null) { _state.update { it.copy(projectDetail = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(projectDetail = LoadState.Loading) }
        projectDetailJob?.cancel()
        projectDetailJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchProjectDetail(id) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(projectDetail = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v0.13 只读运维投影：能力未就绪即显示原因，不发请求。 */
    fun loadMaintenance() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "maintenance", "运维")
        if (gate != null) {
            _state.update { it.copy(maintenanceView = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(maintenanceView = LoadState.Loading) }
        maintenanceJob?.cancel()
        maintenanceJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchMaintenance() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                it.copy(
                    maintenanceView = when (result) {
                        is ApiResult.Success -> LoadState.Ready(result.value)
                        is ApiResult.Failure -> LoadState.Failed(result.displayMessage())
                    }
                )
            }
        }
    }

    /** v0.17 FB-002 新建反馈（写；VM 内生成/复用幂等键，成功后作废并重载列表）。 */
    fun submitFeedback(type: String, title: String, description: String) {
        val t = type.trim()
        val ti = title.trim()
        if (t.isEmpty() || ti.isEmpty()) {
            _state.update { it.copy(feedbackMessage = "类型和标题必填") }
            return
        }
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "feedback", "反馈")
        if (gate != null) {
            _state.update { it.copy(feedbackMessage = gate) }
            return
        }
        val key = feedbackComposeKey ?: newIdempotencyKey("feedback").also { feedbackComposeKey = it }
        _state.update { it.copy(feedbackSubmitBusy = true, feedbackMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).submitFeedback(t, ti, description.trim(), null, key)
            }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            when (result) {
                is ApiResult.Success -> {
                    feedbackComposeKey = null
                    _state.update { it.copy(feedbackSubmitBusy = false, feedbackMessage = "已提交：" + result.value.id) }
                    loadFeedback()
                }
                is ApiResult.Failure -> _state.update { it.copy(feedbackSubmitBusy = false, feedbackMessage = result.displayMessage()) }
            }
        }
    }

    /** v0.17 反馈/工单只读投影：能力未就绪即显示原因，不发请求。 */
    fun loadFeedback() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "feedback", "反馈")
        if (gate != null) {
            _state.update { it.copy(feedbackView = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(feedbackView = LoadState.Loading) }
        feedbackJob?.cancel()
        feedbackJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchFeedbackTickets() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                it.copy(
                    feedbackView = when (result) {
                        is ApiResult.Success -> LoadState.Ready(result.value)
                        is ApiResult.Failure -> LoadState.Failed(result.displayMessage())
                    }
                )
            }
        }
    }

    /** v0.17 FB-003 反馈详情：能力未就绪即显示原因，不发请求；成功写四态投影。 */
    fun loadFeedbackDetail(id: String) {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "feedback", "反馈")
        if (gate != null) {
            _state.update { it.copy(feedbackDetail = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(feedbackDetail = LoadState.Loading) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).fetchFeedbackDetail(id)
            }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                it.copy(
                    feedbackDetail = when (result) {
                        is ApiResult.Success -> LoadState.Ready(result.value)
                        is ApiResult.Failure -> LoadState.Failed(result.displayMessage())
                    }
                )
            }
        }
    }

    /** v0.17 FB-007 附件上传（写；VM 内生成幂等键，回执/错误写 feedbackAttachMessage）。 */
    fun uploadAttachment(ticketId: String, fileName: String, size: Long, sha256: String) {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "feedback", "反馈")
        if (gate != null) {
            _state.update { it.copy(feedbackAttachMessage = gate) }
            return
        }
        val key = newIdempotencyKey("attach")
        _state.update { it.copy(feedbackAttachMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken)
                    .uploadFeedbackAttachment(ticketId, fileName, size, sha256, key)
            }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                it.copy(
                    feedbackAttachMessage = when (result) {
                        is ApiResult.Success -> "已上传：" + result.value.attachmentId
                        is ApiResult.Failure -> result.displayMessage()
                    }
                )
            }
        }
    }

    /** v0.17 诊断包导出（写；VM 内生成幂等键，回执/错误写 diagnosticsExportMessage）。 */
    fun exportDiagnostics(scope: String) {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "feedback", "反馈")
        if (gate != null) {
            _state.update { it.copy(diagnosticsExportMessage = gate) }
            return
        }
        val key = newIdempotencyKey("diag")
        _state.update { it.copy(diagnosticsExportMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                HostApi(connection.hostUrl, currentToken).exportDiagnostics(scope, key)
            }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                it.copy(
                    diagnosticsExportMessage = when (result) {
                        is ApiResult.Success -> "已导出：" + result.value.exportId
                        is ApiResult.Failure -> result.displayMessage()
                    }
                )
            }
        }
    }

    /** v0.17 FB-009 追加评论（写；VM 幂等键）。 */
    fun addFeedbackComment(ticketId: String, text: String) {
        val t = text.trim()
        if (t.isEmpty()) { _state.update { it.copy(feedbackMessage = "评论不能为空") }; return }
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "feedback", "反馈")
        if (gate != null) { _state.update { it.copy(feedbackMessage = gate) }; return }
        val key = newIdempotencyKey("comment")
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).postFeedbackComment(ticketId, t, key) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            when (result) {
                is ApiResult.Success -> _state.update { it.copy(feedbackMessage = "已评论：" + result.value.commentId) }
                is ApiResult.Failure -> _state.update { it.copy(feedbackMessage = result.displayMessage()) }
            }
        }
    }

    /** v0.27 资料库只读投影：能力未就绪即显示原因，不发请求。 */
    fun loadLibrary() {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "library", "资料库")
        if (gate != null) { _state.update { it.copy(libraryView = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(libraryView = LoadState.Loading) }
        libraryJob?.cancel()
        libraryJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchLibraryItems() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(libraryView = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v1.2 通知设置读：能力未就绪即显示原因，不发请求。 */
    fun loadNotificationSettings() {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "notification-settings", "通知设置")
        if (gate != null) { _state.update { it.copy(notifSettingsView = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(notifSettingsView = LoadState.Loading) }
        notifSettingsJob?.cancel()
        notifSettingsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchNotificationSettings() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(notifSettingsView = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v1.2 通知设置写：幂等键 + expectedVersion；成功回填宿主返回值。 */
    fun saveNotificationSettings(settings: NotificationSettings) {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "notification-settings", "通知设置")
        if (gate != null) { _state.update { it.copy(notifSaveMessage = gate) }; return }
        val expected = settings.version ?: 0
        val key = newIdempotencyKey("notif")
        _state.update { it.copy(notifSaveMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).saveNotificationSettings(settings, expected, key) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                when (result) {
                    is ApiResult.Success -> it.copy(notifSettingsView = LoadState.Ready(result.value), notifSaveMessage = "已保存")
                    is ApiResult.Failure -> it.copy(notifSaveMessage = result.displayMessage())
                }
            }
        }
    }

    /** v0.22 安全总览只读：能力未就绪即显示原因，不发请求。 */
    fun loadSecurity() {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "security", "安全")
        if (gate != null) { _state.update { it.copy(securityView = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(securityView = LoadState.Loading) }
        securityJob?.cancel()
        securityJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchSecuritySummary() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(securityView = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v0.21 备份只读投影：能力未就绪即显示原因，不发请求。 */
    fun loadBackups() {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "backup", "备份")
        if (gate != null) { _state.update { it.copy(backupsView = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(backupsView = LoadState.Loading) }
        backupsJob?.cancel()
        backupsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchBackups() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(backupsView = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v0.20 插件只读投影：能力未就绪即显示原因，不发请求。 */
    fun loadPlugins() {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "plugins", "插件")
        if (gate != null) { _state.update { it.copy(pluginsView = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(pluginsView = LoadState.Loading) }
        pluginsJob?.cancel()
        pluginsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchPlugins() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(pluginsView = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v0.19 知识库详情只读：能力未就绪即显示原因，不发请求。 */
    fun loadKnowledgeDetail(id: String) {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "knowledge", "知识库")
        if (gate != null) { _state.update { it.copy(kbDetail = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(kbDetail = LoadState.Loading) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchKnowledgeBaseDetail(id) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(kbDetail = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v0.24 KB-003 知识库文档列表只读：能力未就绪即显示原因，不发请求。 */
    fun loadKnowledgeDocuments(kbId: String) {
        val connection = (_state.value.connection as? Connection.Connected) ?: return
        val gate = capabilityFailure(connection, "knowledge", "知识库")
        if (gate != null) { _state.update { it.copy(kbDocsView = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(kbDocsView = LoadState.Loading) }
        kbDocsJob?.cancel()
        kbDocsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchKnowledgeDocuments(kbId) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(kbDocsView = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v0.19 知识库只读投影：能力未就绪即显示原因，不发请求。 */
    fun loadKnowledge() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "knowledge", "知识库")
        if (gate != null) { _state.update { it.copy(knowledgeView = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(knowledgeView = LoadState.Loading) }
        knowledgeJob?.cancel()
        knowledgeJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchKnowledgeBases() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(knowledgeView = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v0.18 通知只读投影：能力未就绪即显示原因，不发请求。 */
    fun loadNotifications() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "notifications", "通知")
        if (gate != null) {
            _state.update { it.copy(notificationsView = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(notificationsView = LoadState.Loading) }
        notificationsJob?.cancel()
        notificationsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchNotifications() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                it.copy(
                    notificationsView = when (result) {
                        is ApiResult.Success -> LoadState.Ready(result.value)
                        is ApiResult.Failure -> LoadState.Failed(result.displayMessage())
                    }
                )
            }
        }
    }

    /** v0.15 对话列表只读投影：能力未就绪即显示原因，不发请求。 */
    fun loadChats() {
        val snapshot = _state.value
        val connection = snapshot.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "chats", "对话")
        if (gate != null) {
            _state.update { it.copy(chatsView = LoadState.Failed(gate)) }
            return
        }
        _state.update { it.copy(chatsView = LoadState.Loading) }
        chatsJob?.cancel()
        chatsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchChats() }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update {
                it.copy(
                    chatsView = when (result) {
                        is ApiResult.Success -> LoadState.Ready(result.value)
                        is ApiResult.Failure -> LoadState.Failed(result.displayMessage())
                    }
                )
            }
        }
    }

    /** v0.25 文件列表只读：能力 files 未就绪即显示原因，不发请求。 */
    fun loadFiles(root: String, path: String = "") {
        val connection = _state.value.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "files", "文件")
        if (gate != null) { _state.update { it.copy(filesView = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(filesView = LoadState.Loading) }
        filesJob?.cancel()
        filesJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchFiles(root, path) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(filesView = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v0.25 文件内容只读预览：能力 files 未就绪即显示原因，不发请求。 */
    fun loadFileContent(root: String, path: String) {
        val connection = _state.value.connection as? Connection.Connected ?: return
        val gate = capabilityFailure(connection, "files", "文件")
        if (gate != null) { _state.update { it.copy(fileContent = LoadState.Failed(gate)) }; return }
        _state.update { it.copy(fileContent = LoadState.Loading) }
        fileContentJob?.cancel()
        fileContentJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { HostApi(connection.hostUrl, currentToken).fetchFileContent(root, path) }
            if ((_state.value.connection as? Connection.Connected)?.hostUrl != connection.hostUrl) return@launch
            _state.update { it.copy(fileContent = when (result) { is ApiResult.Success -> LoadState.Ready(result.value); is ApiResult.Failure -> LoadState.Failed(result.displayMessage()) }) }
        }
    }

    /** v0.23 切换功能预设档；CUSTOM 进入时以全量做初始自定义集合（可再逐项关）。 */
    fun setFeaturePreset(preset: FeaturePreset) {
        val custom = if (preset == FeaturePreset.CUSTOM) {
            _state.value.featureCustom.ifEmpty { FeatureCatalog.ALL_IDS }
        } else _state.value.featureCustom
        uiPrefs.setFeaturePreset(preset)
        if (preset == FeaturePreset.CUSTOM) uiPrefs.setFeatureCustom(custom)
        _state.update { it.copy(featurePreset = preset, featureCustom = custom) }
    }

    /** v0.23 自定义逐项开关（仅 CUSTOM 生效；持久化）。 */
    fun toggleFeature(id: String, enabled: Boolean) {
        val cur = _state.value.featureCustom.toMutableSet()
        if (enabled) cur.add(id) else cur.remove(id)
        uiPrefs.setFeaturePreset(FeaturePreset.CUSTOM)
        uiPrefs.setFeatureCustom(cur)
        _state.update { it.copy(featurePreset = FeaturePreset.CUSTOM, featureCustom = cur) }
    }

    /** v0.23 当前档位可见项集合。 */
    fun featureVisibleIds(): Set<String> = FeatureCatalog.resolve(_state.value.featurePreset, _state.value.featureCustom)

    /** v0.14 SET-002 外观：切换主题（持久化 + 立即生效）。 */
    fun setThemeMode(mode: ThemeMode) {
        uiPrefs.setThemeMode(mode)
        _state.update { it.copy(themeMode = mode) }
    }

    /** v0.14 本地存储占用：cache/files/databases 合计（IO 计算，不阻塞主线程）。 */
    fun loadLocalStorage() {
        storageJob?.cancel()
        storageJob = viewModelScope.launch {
            val app = getApplication<Application>()
            val total = withContext(Dispatchers.IO) {
                val cache = java.io.File(app.cacheDir?.path ?: "")
                val files = java.io.File(app.filesDir?.path ?: "")
                val db = java.io.File(app.applicationInfo.dataDir ?: "", "databases")
                listOf(cache, files, db).sumOf { dirSizeBytes(it) }
            }
            _state.update { it.copy(localStorageBytes = total) }
        }
    }

    private fun dirSizeBytes(dir: java.io.File?): Long {
        if (dir == null || !dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    // ---------- v0.11.3 外部应用入口：状态探测 / 安装 / 打开 / 卸载 ----------

    /** 实测目标应用状态（进入页面 / 返回时调用；不缓存旧值）。 */
    fun refreshParkState() {
        val context = getApplication<Application>()
        val state = runCatching { parkInstaller.stateOf(context) }
            .getOrElse { ParkState.Error(ParkFailure.Unknown.code, it.message) }
        val hasManifest = runCatching { parkInstaller.hasManifest(context) }.getOrDefault(false)
        _state.update {
            if (it.parkBusy) it.copy(parkHasManifest = hasManifest)
            else it.copy(parkState = state, parkHasManifest = hasManifest)
        }
    }

    /**
     * 安装：下载 → 校验 → 交系统安装器。清单缺失 / 未授权未知来源 / 空间不足均在开始前拦下。
     * 单飞（busy 期间忽略重复点击）。
     */
    fun installPark() {
        val snapshot = _state.value
        if (snapshot.parkBusy) return
        val context = getApplication<Application>()

        if (!parkInstaller.hasManifest(context)) {
            _state.update {
                it.copy(
                    parkState = ParkState.Error(ParkFailure.ManifestMissing.code, "未配置发布清单"),
                    parkMessage = "assets/" + ParkApps.ASSET_NAME + " 不存在，无法下载安装"
                )
            }
            return
        }
        if (!parkInstaller.canRequestPackageInstalls(context)) {
            _state.update {
                it.copy(
                    parkState = ParkState.Error(ParkFailure.NeedPermissionCode, "需要先允许安装未知来源应用"),
                    parkMessage = "已打开系统设置，请允许「安装未知应用」后返回重试"
                )
            }
            runCatching {
                context.startActivity(
                    parkInstaller.requestInstallPermissionIntent(context)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return
        }

        _state.update { it.copy(parkBusy = true, parkMessage = null, parkState = ParkState.Downloading(0)) }
        parkJob?.cancel()
        parkJob = viewModelScope.launch {
            try {
                val release = withContext(Dispatchers.IO) { parkInstaller.readManifest(context) }
                val abi = chooseAbi(Build.SUPPORTED_ABIS.toList(), release).getOrElse { throw it }
                val apk = withContext(Dispatchers.IO) {
                    parkInstaller.download(context, abi) { percent ->
                        _state.update { state ->
                            if (state.parkBusy) state.copy(parkState = ParkState.Downloading(percent)) else state
                        }
                    }
                }
                _state.update { it.copy(parkState = ParkState.Installing) }
                withContext(Dispatchers.Main) {
                    parkInstaller.install(context, apk) { ok, message ->
                        _state.update { state ->
                            state.copy(
                                parkBusy = false,
                                parkMessage = if (ok) (message ?: "已交给系统安装器") else message,
                                parkState = if (ok) state.parkState
                                else ParkState.Error(ParkFailure.InstallFailed.code, message)
                            )
                        }
                        // 安装确认返回后不乐观标记已安装，交给真实探测。
                        refreshParkState()
                        if (ok) startParkEnvironment(context)
                    }
                }
            } catch (error: ParkFailure) {
                _state.update {
                    it.copy(
                        parkBusy = false,
                        parkState = ParkState.Error(error.code, error.message),
                        parkMessage = error.message
                    )
                }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        parkBusy = false,
                        parkState = ParkState.Error(ParkFailure.Unknown.code, error.message),
                        parkMessage = error.message ?: "安装失败"
                    )
                }
            }
        }
    }

    /** v1.3 二选一：单值互斥，切换只改当前值（原生不隐含完整版）。 */
    fun chooseParkRoot(choice: ParkRootChoice) {
        _state.update { it.copy(parkRootChoice = choice) }
    }

    /** 壳装完后自动下载环境；缺 environment 或失败均显式降级，不跳过。 */
    private fun startParkEnvironment(context: android.content.Context) {
        val release = runCatching { parkInstaller.readManifest(context) }.getOrNull()
        val env = release?.environment
        if (env == null) {
            _state.update { it.copy(parkStage = ParkBootstrapStage.ENVIRONMENT, parkEnvReady = false, parkMessage = "宿主未提供环境包（environment），环境下载显式降级") }
            return
        }
        _state.update { it.copy(parkStage = ParkBootstrapStage.ENVIRONMENT, parkEnvProgress = 0, parkMessage = "壳已安装，开始下载环境…") }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val zip = parkInstaller.downloadEnvironment(context, env) { percent ->
                        _state.update { s -> if (s.parkStage == ParkBootstrapStage.ENVIRONMENT) s.copy(parkEnvProgress = percent) else s }
                    }
                    // v1.3 落位：下载后解包；失败抛 ParkFailure，整体清理由解包器负责
                    dev.auralink.data.EnvironmentUnpack.unpack(zip, java.io.File(context.cacheDir, "park/env"))
                }
                _state.update { it.copy(parkEnvReady = true, parkStage = ParkBootstrapStage.DONE, parkEnvProgress = 100, parkMessage = "环境已就绪") }
            } catch (error: ParkFailure) {
                _state.update { it.copy(parkStage = ParkBootstrapStage.ENVIRONMENT, parkMessage = "环境下载失败：" + (error.message ?: error.code)) }
            } catch (error: Exception) {
                _state.update { it.copy(parkStage = ParkBootstrapStage.ENVIRONMENT, parkMessage = "环境下载失败：" + (error.message ?: "未知")) }
            }
        }
    }

    /** 打开目标应用（未安装返回提示，不抛）。 */
    fun openPark() {
        val context = getApplication<Application>()
        val ok = runCatching { parkInstaller.launch(context) }.getOrDefault(false)
        if (!ok) {
            _state.update { it.copy(parkMessage = "未能启动：可能尚未安装") }
        }
    }

    /** 卸载：只发系统卸载 intent，不走静默删除。 */
    fun uninstallPark() {
        val context = getApplication<Application>()
        runCatching {
            context.startActivity(
                parkInstaller.uninstallIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { error ->
            _state.update { it.copy(parkMessage = error.message ?: "无法打开系统卸载器") }
        }
    }

    /** 宠物页刷新：重取人格与情绪（只读投影）。 */
    fun refreshPetData() {
        loadPersona()
        loadEmotion()
    }

    /** 保存宠物本机名称（仅 UI 偏好，不写宿主；宿主名称以 persona 投影为准）。 */
    fun setPetName(value: String) {
        petPrefs.setName(value)
        _state.update { it.copy(pet = it.pet.copy(name = petPrefs.name())) }
    }

    /** 切换本机皮肤；不可选素材（大肥鱼皮肤待确认打包方式）一律拒绝，不伪造已安装。 */
    fun setPetSkin(id: String) {
        val skin = PetSkinCatalog.byIdOrNull(id) ?: return
        if (!skin.selectable) return
        petPrefs.setSkinId(skin.id)
        _state.update { it.copy(pet = it.pet.copy(skinId = skin.id)) }
    }

    private fun ensureTabLoaded() {
        val snapshot = _state.value
        if (snapshot.connection !is Connection.Connected) return
        when (snapshot.tab) {
            0 -> {
                if (snapshot.inbox is LoadState.Idle) loadInbox()
                if (snapshot.approvals is LoadState.Idle) loadApprovals()
                if (snapshot.chatsView is LoadState.Idle) loadChats()
            }
            1 -> if (snapshot.tasks is LoadState.Idle) loadTasks()
            // 「我的」上有宠物小屋卡片 / 记忆摘要，进入时懒加载只读投影（各请求一次）。
            2 -> {
                if (snapshot.persona is LoadState.Idle) loadPersona()
                if (snapshot.emotion is LoadState.Idle) loadEmotion()
                if (snapshot.memory is LoadState.Idle) loadMemory()
                if (snapshot.modelsView is LoadState.Idle) loadModels()
                if (snapshot.agentsView is LoadState.Idle) loadAgents()
                if (snapshot.projectsView is LoadState.Idle) loadProjects()
                if (snapshot.maintenanceView is LoadState.Idle) loadMaintenance()
                if (snapshot.localStorageBytes == null) loadLocalStorage()
                if (snapshot.feedbackView is LoadState.Idle) loadFeedback()
                if (snapshot.notificationsView is LoadState.Idle) loadNotifications()
                if (snapshot.knowledgeView is LoadState.Idle) loadKnowledge()
                if (snapshot.pluginsView is LoadState.Idle) loadPlugins()
                if (snapshot.backupsView is LoadState.Idle) loadBackups()
                if (snapshot.securityView is LoadState.Idle) loadSecurity()
                if (snapshot.libraryView is LoadState.Idle) loadLibrary()
                if (snapshot.notifSettingsView is LoadState.Idle) loadNotificationSettings()
            }
        }
    }

    private fun capabilityFailure(connection: Connection.Connected, key: String, label: String): String? {
        val capability = connection.meta.capabilities.firstOrNull { it.key == key }
            ?: return "$label 能力未在 /meta 中声明"
        if (capability.status == "ready") return null
        val reason = capability.reasons.joinToString("、").ifBlank { capability.status }
        return "$label 能力不可用（$reason）"
    }

    /**
     * 连接主机（v0.11.1 起支持多线路候选，SPEC-v0.11.1 FR-6）：
     * - 输入地址属于当前已保存主机的线路 → 按线路优先级逐条探测，第一条可用的即为当前线路；
     * - 否则只探测这一个手动地址（成功后由 save() 落成该主机的首选线路）。
     * 两阶段探测：/meta 先判「是不是适配层 + 主机身份是否相符」，再取 /health 判可用。
     * 探测结果只写真实状态（last_status / last_ok_at），不做乐观标记。
     */
    private fun connect(restoring: Boolean, preferredUrl: String? = null) {
        val snapshot = _state.value

        val urlCheck = HostUrl.check(snapshot.urlInput)
        if (urlCheck is HostUrl.Check.Rejected) {
            if (restoring) {
                _state.update { it.copy(connection = Connection.Unreachable(snapshot.urlInput.trim(), urlCheck.reason)) }
            } else {
                _state.update { it.copy(formError = urlCheck.reason) }
            }
            return
        }
        val baseUrl = (urlCheck as HostUrl.Check.Ok).baseUrl

        val token = snapshot.tokenInput.trim()
        if (token.isEmpty()) {
            if (restoring) {
                _state.update { it.copy(connection = Connection.Unreachable(baseUrl, "缺少设备 token")) }
            } else {
                _state.update { it.copy(formError = "请输入设备 token") }
            }
            return
        }

        // 候选集合：同一主机内按线路排序；手输地址不在线路里时只连这一条（不跨主机回退）。
        val savedHost = runCatching { store.active() }.getOrNull()
        val savedLines = savedHost?.let { host ->
            runCatching { store.lines(host.id) }.getOrDefault(emptyList())
        }.orEmpty()
        val candidates: List<HostLine> = if (savedHost != null && savedLines.any { it.url == baseUrl }) {
            val ordered = HostLines.orderForProbe(savedLines)
            val preferred = preferredUrl?.let { url -> ordered.firstOrNull { it.url == url } }
            if (preferred == null) ordered else listOf(preferred) + ordered.filterNot { it.id == preferred.id }
        } else {
            listOf(
                HostLine(
                    id = "",
                    hostId = savedHost?.id.orEmpty(),
                    url = baseUrl,
                    kind = HostLines.inferKind(baseUrl)
                )
            )
        }

        connectJob?.cancel()
        memoryJob?.cancel()
        personaJob?.cancel()
        emotionJob?.cancel()
        _state.update { it.copy(connection = Connection.Connecting, formError = null, lineNotice = null) }
        connectJob = viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                probeCandidates(candidates, savedHost?.serverHostId.orEmpty(), token)
            }

            when (outcome) {
                is Outcome.Loaded -> {
                    val meta = outcome.meta
                    val saved = withContext(Dispatchers.IO) {
                        // 已知主机按 id 更新：多线路下当前线路地址可能与 base_url 快照不同，
                        // 若仍按地址做自然键就会凭空多出一台主机。
                        val profile = store.save(
                            url = outcome.line.url,
                            token = token,
                            hostId = meta.hostId,
                            hostName = meta.hostName,
                            savedHostId = savedHost?.id
                        )
                        // 手动单地址没有线路行：保存后补一条首选线路并标 ok。
                        val lineId = outcome.line.id.ifBlank {
                            store.lines(profile.id).firstOrNull { it.url == outcome.line.url }?.id.orEmpty()
                        }
                        if (lineId.isNotBlank()) {
                            if (outcome.line.id.isBlank()) store.recordProbe(lineId, HostLines.STATUS_OK)
                            store.activateLine(profile.id, lineId)
                        }
                        store.markSeen("reachable")
                        store.audit(
                            "connect",
                            buildString {
                                append(meta.hostName).append(" · ").append(meta.dshVersion)
                                if (outcome.attempts.isNotEmpty()) {
                                    append(" · 已换线路（共试 ").append(outcome.attempts.size + 1).append(" 条）")
                                }
                            },
                            traceId = outcome.traceId
                        )
                        profile
                    }
                    currentToken = token
                    val notice = HostProbe.switchedNotice(outcome.attempts, outcome.line.url, outcome.line.label)
                    _state.update {
                        it.copy(
                            screen = Screen.Home,
                            urlInput = outcome.line.url,
                            connection = Connection.Connected(
                                hostUrl = outcome.line.url,
                                meta = meta,
                                health = outcome.health,
                                checkedAt = System.currentTimeMillis(),
                                lineId = outcome.line.id,
                                lineLabel = outcome.line.label,
                                lineKind = outcome.line.kind
                            ),
                            formError = null,
                            inbox = LoadState.Idle,
                            approvals = LoadState.Idle,
                            approvalUi = ApprovalUi(),
                            audit = LoadState.Idle,
                            tokenVaultDegraded = store.tokenStorageDegraded,
                            tasks = LoadState.Idle,
                            loadingMoreTasks = false,
                            loadMoreError = null,
                            taskDetail = LoadState.Idle,
                            chat = ChatUi(),
                            nav = NavState(route = preservedCoreRoute(it.nav)),
                            events = EventFeed(),
                            memory = LoadState.Idle,
                            modelsView = LoadState.Idle,
                            persona = LoadState.Idle,
                            emotion = LoadState.Idle,
                            hosts = store.hosts(),
                            activeHostId = saved.id,
                            lines = store.lines(saved.id),
                            lineNotice = notice
                        )
                    }
                    ensureTabLoaded()
                    startHealthLoop()
                    pullEvents()
                    refreshOutboxCount()
                    flushOutbox()
                }

                is Outcome.Failed -> {
                    // 逐条列出已尝试线路与原因，不用一句「未知错误」掩盖探测过程。
                    val summary = HostProbe.attemptsSummary(outcome.attempts).ifBlank { "未找到可用线路" }
                    val refreshedLines = withContext(Dispatchers.IO) {
                        store.markSeen("unreachable")
                        store.audit("connect_failed", summary.take(400))
                        savedHost?.let { store.lines(it.id) }.orEmpty()
                    }
                    if (restoring || _state.value.screen == Screen.Home) {
                        _state.update {
                            it.copy(
                                screen = Screen.Home,
                                connection = Connection.Unreachable(baseUrl, summary, outcome.attempts),
                                lines = refreshedLines
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(connection = Connection.Idle, formError = summary, lines = refreshedLines)
                        }
                    }
                }
            }
        }
    }

    /**
     * 按候选顺序逐条探测：/meta（是否适配层 + hostId 相符）→ /health。
     * 成功的线路写 last_ok_at 并切为当前线路；失败的写 last_status/last_reason 后试下一条。
     */
    private fun probeCandidates(
        candidates: List<HostLine>,
        expectedHostId: String,
        token: String
    ): Outcome {
        val attempts = mutableListOf<LineProbe>()
        for (line in candidates) {
            if (line.lastStatus == HostLines.STATUS_INVALID) {
                attempts += LineProbe(line.id, line.url, HostLines.STATUS_INVALID, line.lastReason)
                continue
            }
            val api = HostApi(line.url, token)
            val meta = api.fetchMeta()
            if (meta is ApiResult.Failure) {
                val verdict = HostProbe.classify(meta)
                attempts += LineProbe(line.id, line.url, verdict.status, verdict.reason)
                recordProbe(line, verdict.status, verdict.reason)
                continue
            }
            @Suppress("UNCHECKED_CAST")
            val metaSuccess = meta as ApiResult.Success<HostMeta>
            if (HostProbe.hostMismatch(expectedHostId, metaSuccess.value.hostId)) {
                val reason = "主机身份不符（期望 $expectedHostId，实际 ${metaSuccess.value.hostId}），已拒绝该线路"
                attempts += LineProbe(line.id, line.url, HostLines.STATUS_HOST_MISMATCH, reason)
                recordProbe(line, HostLines.STATUS_HOST_MISMATCH, reason)
                continue
            }
            val health = api.fetchHealth()
            if (health is ApiResult.Failure) {
                val verdict = HostProbe.classify(health)
                attempts += LineProbe(line.id, line.url, verdict.status, verdict.reason)
                recordProbe(line, verdict.status, verdict.reason)
                continue
            }
            @Suppress("UNCHECKED_CAST")
            val healthSuccess = health as ApiResult.Success<HostHealth>
            if (line.id.isNotBlank()) {
                recordProbe(line, HostLines.STATUS_OK, "")
                runCatching { store.activateLine(line.hostId, line.id) }
            }
            return Outcome.Loaded(
                meta = metaSuccess.value,
                health = healthSuccess.value,
                traceId = metaSuccess.traceId.orEmpty(),
                line = line,
                attempts = attempts
            )
        }
        return Outcome.Failed(attempts)
    }

    /** 只记录真实探测结果；手输地址没有线路行时跳过（由 save() 补行后再标 ok）。 */
    private fun recordProbe(line: HostLine, status: String, reason: String) {
        if (line.id.isBlank()) return
        runCatching { store.recordProbe(line.id, status, reason) }
    }

    private sealed interface Outcome {
        data class Loaded(
            val meta: HostMeta,
            val health: HostHealth,
            val traceId: String,
            val line: HostLine,
            val attempts: List<LineProbe>
        ) : Outcome

        data class Failed(val attempts: List<LineProbe>) : Outcome
    }
}
