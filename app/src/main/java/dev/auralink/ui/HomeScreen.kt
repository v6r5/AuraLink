package dev.auralink.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import dev.auralink.data.DshApiNamespace
import dev.auralink.data.FrontMode
import dev.auralink.data.HostLine
import dev.auralink.data.HostLines
import dev.auralink.data.HostProfile
import dev.auralink.data.ParkApps
import dev.auralink.data.ParkBootstrapStage
import dev.auralink.data.ParkRootChoice
import dev.auralink.data.ParkTiers
import dev.auralink.data.MemoryItem
import dev.auralink.data.ParkState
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
import dev.auralink.data.FeaturePreset
import dev.auralink.data.FeatureCatalog
import dev.auralink.data.FeatureItem
import dev.auralink.data.FileListPage
import dev.auralink.data.FileContent
import dev.auralink.data.LibraryItem
import dev.auralink.data.NotificationSettings
import dev.auralink.data.DndWindow
import dev.auralink.data.FeedbackDetail
import dev.auralink.data.instanceBadge
import androidx.compose.ui.unit.dp
import dev.auralink.data.Capability
import dev.auralink.data.CapabilityLabels
import dev.auralink.data.EventLabels
import dev.auralink.data.ApprovalItem
import dev.auralink.data.ApprovalPage
import dev.auralink.data.AuditEntry
import dev.auralink.data.BackendCheck
import dev.auralink.data.BackendHealth
import dev.auralink.data.InboxCategory
import dev.auralink.data.InboxItem
import dev.auralink.data.Emotion
import dev.auralink.data.InboxPage
import dev.auralink.data.MemoryPage
import dev.auralink.data.Persona
import dev.auralink.data.TaskBlock
import dev.auralink.data.TaskDetail
import dev.auralink.data.TaskPage
import dev.auralink.data.TaskSummary
import dev.auralink.ui.shell.AppShell
import dev.auralink.ui.shell.FeatureRegistry
import dev.auralink.ui.shell.Route
import dev.auralink.ui.shell.RouteResolution
import dev.auralink.ui.shell.ShellSummary
import dev.auralink.ui.shell.TaskFilters
import dev.auralink.ui.shell.ToolSlot
import dev.auralink.ui.shell.WorkbenchSlot
import dev.auralink.ui.shell.routeTitle
import dev.auralink.ui.zhiyao.ZhiyaoScreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val INBOX_CATEGORY_LABELS = mapOf(
    "gate" to "等你看",
    "approval" to "待审批",
    "blocked" to "阻塞",
    "failed" to "失败",
    "pending" to "待定"
)

@Composable
fun HomeScreen(
    state: UiState,
    onRefresh: () -> Unit,
    onSwitchHost: (String) -> Unit,
    onSwitchFrontMode: (FrontMode) -> Unit,
    onChatTextChange: (String) -> Unit,
    onSendChat: () -> Unit,
    onFlushOutbox: () -> Unit,
    onEditConnection: () -> Unit,
    onDisconnect: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onRetryInbox: () -> Unit,
    onRetryTasks: () -> Unit,
    onLoadMoreTasks: () -> Unit,
    onOpenTask: (String) -> Unit,
    onCloseTask: () -> Unit,
    onOpenDispatch: () -> Unit,
    onCloseDispatch: () -> Unit,
    onDispatchGoalChange: (String) -> Unit,
    onSetDispatchMode: (DispatchMode) -> Unit,
    onDispatchFieldChange: (String, String) -> Unit,
    onRequestDispatchConfirm: () -> Unit,
    onCancelDispatchConfirm: () -> Unit,
    onConfirmDispatch: () -> Unit,
    onDismissDispatchReceipt: () -> Unit,
    onRequestTaskAction: (String, String) -> Unit,
    onRequestApprovalDecision: (String, String, String, Int) -> Unit,
    onRetryApprovals: () -> Unit,
    onToggleApproval: (String) -> Unit,
    onApprovalReasonChange: (String) -> Unit,
    onOpenAudit: () -> Unit,
    onCloseAudit: () -> Unit,
    onRetryAudit: () -> Unit,
    onBackendUrlChange: (String) -> Unit,
    onCheckBackendHealth: () -> Unit,
    onCancelWrite: () -> Unit,
    onConfirmWrite: () -> Unit,
    onDismissWrite: () -> Unit,
    // v0.10.1 工具优先壳：路由/返回/侧栏折叠（默认空实现，便于旧调用方/预览）
    onNavigateBack: () -> Unit = {},
    onOpenRoute: (Route) -> Unit = {},
    onOpenBackendHealth: () -> Unit = {},
    onToggleLeftSidebar: () -> Unit = {},
    onToggleMediumLeftSidebar: () -> Unit = {},
    onToggleRightSidebar: () -> Unit = {},
    registry: FeatureRegistry = FeatureRegistry.EMPTY,
    onPetNameChange: (String) -> Unit = {},
    onPetSkinChange: (String) -> Unit = {},
    onRefreshPet: () -> Unit = {},
    onRefreshMemory: () -> Unit = {},
    onDismissLineNotice: () -> Unit = {},
    onParkInstall: () -> Unit = {},
    onParkOpen: () -> Unit = {},
    onParkUninstall: () -> Unit = {},
    onParkRefresh: () -> Unit = {},
    onRefreshAgents: () -> Unit = {},
    onRefreshProjects: () -> Unit = {},
    onRefreshMaintenance: () -> Unit = {},
    onSetThemeMode: (ThemeMode) -> Unit = {},
    onRefreshChats: () -> Unit = {},
    onRefreshFeedback: () -> Unit = {},
    onSubmitFeedback: (String, String, String) -> Unit = { _, _, _ -> },
    onOpenFeedbackDetail: (String) -> Unit = {},
    onExportDiagnostics: (String) -> Unit = {},
    onRefreshNotifications: () -> Unit = {},
    onAddComment: (String, String) -> Unit = { _, _ -> },
    onRefreshKnowledge: () -> Unit = {},
    onOpenKnowledgeDetail: (String) -> Unit = {},
    onOpenKnowledgeDocs: (String) -> Unit = {},
    onOpenProjectDetail: (String) -> Unit = {},
    onOpenAgentDetail: (String) -> Unit = {},
    onRefreshPlugins: () -> Unit = {},
    onRefreshBackups: () -> Unit = {},
    onRefreshSecurity: () -> Unit = {},
    onSetFeaturePreset: (FeaturePreset) -> Unit = {},
    onToggleFeature: (String, Boolean) -> Unit = { _, _ -> },
    onLoadFiles: (String, String) -> Unit = { _, _ -> },
    onLoadFileContent: (String, String) -> Unit = { _, _ -> },
    onRefreshLibrary: () -> Unit = {},
    onChooseParkRoot: (ParkRootChoice) -> Unit = {},
    onUpdateMemory: (MemoryItem, String) -> Unit = { _, _ -> },
    onImportMemories: (String) -> Unit = {},
    onLoadMemoryPolicies: () -> Unit = {},
    onSaveMemoryPolicies: (String) -> Unit = {},
    onMergeMemories: (String, Int, List<String>) -> Unit = { _, _, _ -> },
    onCallDshApi: (String, String, String?) -> Unit = { _, _, _ -> },
    onUploadAttachment: (String, String, Long, String) -> Unit = { _, _, _, _ -> },
    onLoadDshNamespaces: () -> Unit = {},
    dshNamespaces: LoadState<List<dev.auralink.data.DshApiNamespace>> = LoadState.Idle,
    notifSettingsView: LoadState<NotificationSettings> = LoadState.Idle,
    notifSaveMessage: String? = null,
    onLoadNotifSettings: () -> Unit = {},
    onSaveNotifSettings: (NotificationSettings) -> Unit = {}
) {
    val connection = state.connection
    val connected = connection as? Connection.Connected
    val route = state.route
    val coreTab = registry.coreTabFor(route)
    val title = routeTitle(route, registry)
    // 角标只用真实 ready 数据的计数；不可用/加载中/失败时不显示数字。
    val pendingApprovals = readyApprovalCount(state) ?: 0
    val runningTasks = readyRunningTaskCount(state) ?: 0
    val statusBadge = (pendingApprovals + state.outboxPending).takeIf { it > 0 }
    // 抽屉自动关闭键：路由、当前主机、派活对话框任一变化都收起模态抽屉。
    val routeKey = buildString {
        append(route.path)
        append('|').append(connected?.hostUrl ?: "")
        append('|').append(state.dispatch.open)
    }
    // 刷新按当前路由分派：详情重取详情、后端健康重查后端、核心列表重取各自数据，
    // 只有「我的」才走连接刷新（重连不再无条件把路由重置到 /inbox）。
    val refreshAction: () -> Unit = {
        when (route) {
            Route.Audit -> onRetryAudit()
            Route.BackendHealth -> onCheckBackendHealth()
            is Route.TaskDetail -> onOpenTask(route.taskId)
            is Route.Inbox -> {
                onRetryInbox()
                onRetryApprovals()
            }
            is Route.Tasks -> onRetryTasks()
            is Route.Extension -> when (route.moduleId) {
                AppFeatures.PET_MODULE_ID -> onRefreshPet()
                AppFeatures.MEMORY_MODULE_ID -> onRefreshMemory()
                else -> onRefresh()
            }
            else -> onRefresh()
        }
    }
    val widthDp = LocalConfiguration.current.screenWidthDp
    val mediumWidth = widthDp in 600..839
    val toggleLeft: () -> Unit = {
        if (mediumWidth) onToggleMediumLeftSidebar() else onToggleLeftSidebar()
    }
    val shell = ShellSummary(
        title = title,
        routeKey = routeKey,
        coreTab = coreTab,
        canGoBack = state.nav.canGoBack,
        refreshEnabled = connected != null,
        inboxBadge = pendingApprovals.takeIf { it > 0 },
        tasksBadge = runningTasks.takeIf { it > 0 },
        statusBadge = statusBadge,
        offline = connected?.offline == true,
        hostLabel = connected?.let { "${it.meta.hostName} · ${instanceBadge(it.hostUrl)}" },
        leftCollapsed = state.sidebars.leftCollapsed,
        rightCollapsed = state.sidebars.rightCollapsed,
        mediumLeftExpanded = state.sidebars.mediumLeftExpanded
    )

    AppShell(
        shell = shell,
        onBack = onNavigateBack,
        onRefresh = refreshAction,
        onSelectTab = { tab -> onSelectTab(tab.index) },
        onToggleLeft = toggleLeft,
        onToggleRight = onToggleRightSidebar,
        leftSidebar = { collapsed, onCollapse, onDismiss ->
            LeftSidebarContent(
                state = state,
                connection = connected,
                hosts = state.hosts,
                registry = registry,
                collapsed = collapsed,
                onSwitchHost = onSwitchHost,
                onOpenDispatch = onOpenDispatch,
                onRefresh = refreshAction,
                onOpenRoute = onOpenRoute,
                onCollapse = onCollapse,
                onDismiss = onDismiss
            )
        },
        rightSidebar = { collapsed, onCollapse, onDismiss ->
            RightSidebarContent(
                state = state,
                connection = connected,
                registry = registry,
                collapsed = collapsed,
                onRefresh = refreshAction,
                onOpenRoute = onOpenRoute,
                onFlushOutbox = onFlushOutbox,
                onSwitchFrontMode = onSwitchFrontMode,
                onRequestTaskAction = onRequestTaskAction,
                onBack = onNavigateBack,
                onCollapse = onCollapse,
                onDismiss = onDismiss
            )
        },
        floatingActionButton = {
            if (connected != null && route is Route.Tasks) {
                ExtendedFloatingActionButton(
                    onClick = onOpenDispatch,
                    icon = { Text("＋", style = MaterialTheme.typography.titleLarge) },
                    text = { Text("派活") }
                )
            }
        }
    ) {
        when (connection) {
            is Connection.Connecting -> CenteredStatus("正在连接主机…")
            is Connection.Unreachable -> UnreachableView(connection, onRefresh, onEditConnection)
            is Connection.Connected -> ConnectedContent(
                state = state,
                connection = connection,
                registry = registry,
                onSwitchHost = onSwitchHost,
                onSwitchFrontMode = onSwitchFrontMode,
                onChatTextChange = onChatTextChange,
                onSendChat = onSendChat,
                onFlushOutbox = onFlushOutbox,
                onRetryInbox = onRetryInbox,
                onRetryTasks = onRetryTasks,
                onLoadMoreTasks = onLoadMoreTasks,
                onOpenTask = onOpenTask,
                onRetryApprovals = onRetryApprovals,
                onToggleApproval = onToggleApproval,
                onApprovalReasonChange = onApprovalReasonChange,
                onRequestApprovalDecision = onRequestApprovalDecision,
                onRequestTaskAction = onRequestTaskAction,
                onRetryAudit = onRetryAudit,
                onOpenRoute = onOpenRoute,
                onBackendUrlChange = onBackendUrlChange,
                onCheckBackendHealth = onCheckBackendHealth,
                onEditConnection = onEditConnection,
                onDisconnect = onDisconnect,
                onPetNameChange = onPetNameChange,
                onPetSkinChange = onPetSkinChange,
                onRefreshMemory = onRefreshMemory,
                onDismissLineNotice = onDismissLineNotice,
                onParkInstall = onParkInstall,
                onParkOpen = onParkOpen,
                onParkUninstall = onParkUninstall,
                onParkRefresh = onParkRefresh,
                onRefreshAgents = onRefreshAgents,
                onRefreshProjects = onRefreshProjects,
                onRefreshMaintenance = onRefreshMaintenance,
                onSetThemeMode = onSetThemeMode,
                onRefreshChats = onRefreshChats,
                onRefreshFeedback = onRefreshFeedback,
                onSubmitFeedback = onSubmitFeedback,
                onOpenFeedbackDetail = onOpenFeedbackDetail,
                onExportDiagnostics = onExportDiagnostics,
                onRefreshNotifications = onRefreshNotifications,
                onAddComment = onAddComment,
                onRefreshKnowledge = onRefreshKnowledge,
                onOpenKnowledgeDetail = onOpenKnowledgeDetail,
                onOpenKnowledgeDocs = onOpenKnowledgeDocs,
                onOpenProjectDetail = onOpenProjectDetail,
                onOpenAgentDetail = onOpenAgentDetail,
                onRefreshPlugins = onRefreshPlugins,
                onRefreshBackups = onRefreshBackups,
                onRefreshSecurity = onRefreshSecurity,
                notifSettingsView = state.notifSettingsView,
                notifSaveMessage = state.notifSaveMessage,
                onLoadNotifSettings = onLoadNotifSettings,
                onSaveNotifSettings = onSaveNotifSettings,
                onSetFeaturePreset = onSetFeaturePreset,
                onToggleFeature = onToggleFeature,
                onLoadFiles = onLoadFiles,
                onLoadFileContent = onLoadFileContent,
                onRefreshLibrary = onRefreshLibrary,
                onChooseParkRoot = onChooseParkRoot,
                onUpdateMemory = onUpdateMemory,
                onImportMemories = onImportMemories,
                onLoadMemoryPolicies = onLoadMemoryPolicies,
                onSaveMemoryPolicies = onSaveMemoryPolicies,
                onMergeMemories = onMergeMemories,
                onCallDshApi = onCallDshApi,
                onUploadAttachment = onUploadAttachment,
                onLoadDshNamespaces = onLoadDshNamespaces,
                dshNamespaces = dshNamespaces
            )

            Connection.Idle -> CenteredStatus("未连接")
        }
    }

    DispatchDialogs(
        dispatch = state.dispatch,
        onGoalChange = onDispatchGoalChange,
        onRequestConfirm = onRequestDispatchConfirm,
        onCancelConfirm = onCancelDispatchConfirm,
        onConfirm = onConfirmDispatch,
        onClose = onCloseDispatch,
        onDismissReceipt = onDismissDispatchReceipt,
        target = writeTarget(connection),
        onSetMode = onSetDispatchMode,
        onFieldChange = onDispatchFieldChange
    )

    WriteDialogs(
        write = state.write,
        onCancel = onCancelWrite,
        onConfirm = onConfirmWrite,
        onDismiss = onDismissWrite,
        target = writeTarget(connection)
    )
}

@Composable
private fun ConnectedContent(
    state: UiState,
    connection: Connection.Connected,
    registry: FeatureRegistry,
    onSwitchHost: (String) -> Unit,
    onSwitchFrontMode: (FrontMode) -> Unit,
    onChatTextChange: (String) -> Unit,
    onSendChat: () -> Unit,
    onFlushOutbox: () -> Unit,
    onRetryInbox: () -> Unit,
    onRetryTasks: () -> Unit,
    onLoadMoreTasks: () -> Unit,
    onOpenTask: (String) -> Unit,
    onRetryApprovals: () -> Unit,
    onToggleApproval: (String) -> Unit,
    onApprovalReasonChange: (String) -> Unit,
    onRequestApprovalDecision: (String, String, String, Int) -> Unit,
    onRequestTaskAction: (String, String) -> Unit,
    onRetryAudit: () -> Unit,
    onOpenRoute: (Route) -> Unit,
    onBackendUrlChange: (String) -> Unit,
    onCheckBackendHealth: () -> Unit,
    onEditConnection: () -> Unit,
    onDisconnect: () -> Unit,
    onPetNameChange: (String) -> Unit,
    onPetSkinChange: (String) -> Unit,
    onRefreshMemory: () -> Unit,
    onDismissLineNotice: () -> Unit,
    onParkInstall: () -> Unit,
    onParkOpen: () -> Unit,
    onParkUninstall: () -> Unit,
    onParkRefresh: () -> Unit,
    onRefreshAgents: () -> Unit,
    onRefreshProjects: () -> Unit,
    onRefreshMaintenance: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onRefreshChats: () -> Unit,
    onRefreshFeedback: () -> Unit,
    onSubmitFeedback: (String, String, String) -> Unit,
    onOpenFeedbackDetail: (String) -> Unit,
    onExportDiagnostics: (String) -> Unit,
    onRefreshNotifications: () -> Unit,
    onAddComment: (String, String) -> Unit,
    onRefreshKnowledge: () -> Unit,
    onOpenKnowledgeDetail: (String) -> Unit,
    onOpenKnowledgeDocs: (String) -> Unit,
    onOpenProjectDetail: (String) -> Unit,
    onOpenAgentDetail: (String) -> Unit,
    onRefreshPlugins: () -> Unit,
    onRefreshBackups: () -> Unit,
    onRefreshSecurity: () -> Unit,
    onSetFeaturePreset: (FeaturePreset) -> Unit,
    onToggleFeature: (String, Boolean) -> Unit,
    onLoadFiles: (String, String) -> Unit,
    onLoadFileContent: (String, String) -> Unit,
    onRefreshLibrary: () -> Unit,
    onChooseParkRoot: (ParkRootChoice) -> Unit,
    onUpdateMemory: (MemoryItem, String) -> Unit,
    onImportMemories: (String) -> Unit,
    onLoadMemoryPolicies: () -> Unit,
    onSaveMemoryPolicies: (String) -> Unit,
    onMergeMemories: (String, Int, List<String>) -> Unit,
    onCallDshApi: (String, String, String?) -> Unit,
    onUploadAttachment: (String, String, Long, String) -> Unit,
    onLoadDshNamespaces: () -> Unit,
    dshNamespaces: LoadState<List<DshApiNamespace>>,
    notifSettingsView: LoadState<NotificationSettings>,
    notifSaveMessage: String?,
    onLoadNotifSettings: () -> Unit,
    onSaveNotifSettings: (NotificationSettings) -> Unit
) {
    val meta = connection.meta
    val health = connection.health
    val route = state.route

    Column(modifier = Modifier.fillMaxSize()) {
        val unavailableCapabilities = meta.capabilities.filter { it.status != "ready" }
        val warnings = buildList {
            if (meta.availability.status != "ready") {
                add("能力表状态：${meta.availability.status}${reasonSuffix(meta.availability.reasons)}")
            }
            if (health.availability.status != "ready" || health.status != "ok") {
                add("健康状态：${health.status}${reasonSuffix(health.availability.reasons)}")
            }
            if (connection.offline) {
                add("主机离线：连续 ${connection.probeFailures} 次探活失败，页面数据可能已过期")
            }
            if (state.tokenVaultDegraded) {
                add("token 安全存储不可用：token 仅保存在内存中，重启 App 后需要重新输入")
            }
            if (unavailableCapabilities.isNotEmpty()) {
                // 能力缺失动辄 30 条，横幅默认只报数量与前 3 项，明细按需展开；数据本身不缩水。
                val labels = unavailableCapabilities.map { CapabilityLabels.label(it.key) }
                val head = labels.take(3).joinToString("、")
                val rest = if (labels.size > 3) " 等 ${labels.size} 项" else ""
                add("不可用能力：$head$rest")
            }
            val badDependencies = health.dependencies.filter { it.status != "ok" }
            if (badDependencies.isNotEmpty()) {
                add("依赖异常：" + badDependencies.joinToString("、") { "${it.name}（${it.status}）" })
            }
        }

        val capabilityDetail = if (unavailableCapabilities.size > 3) {
            unavailableCapabilities.joinToString("、") {
                "${CapabilityLabels.label(it.key)}（${it.reasons.firstOrNull() ?: it.status}）"
            }
        } else {
            null
        }

        if (warnings.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    var showCapabilityDetail by remember { mutableStateOf(false) }
                    warnings.forEach { warning ->
                        Text(
                            text = "• $warning",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (capabilityDetail != null) {
                        TextButton(onClick = { showCapabilityDetail = !showCapabilityDetail }) {
                            Text(
                                text = if (showCapabilityDetail) "收起能力明细" else "展开能力明细",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (showCapabilityDetail) {
                            Text(
                                text = capabilityDetail,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        if (state.lineNotice != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.lineNotice,
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = onDismissLineNotice) { Text("知道了") }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (route) {
                is Route.Inbox -> InboxTab(
                    inbox = state.inbox,
                    approvals = state.approvals,
                    chatsView = state.chatsView,
                    approvalUi = state.approvalUi,
                    filter = route.filter,
                    registry = registry,
                    connection = connection,
                    onRetryInbox = onRetryInbox,
                    onRetryApprovals = onRetryApprovals,
                    onRefreshChats = onRefreshChats,
                    onToggleApproval = onToggleApproval,
                    onApprovalReasonChange = onApprovalReasonChange,
                    onRequestApprovalDecision = onRequestApprovalDecision,
                    onOpenTask = onOpenTask,
                    onOpenRoute = onOpenRoute
                )

                is Route.Tasks -> TasksTab(
                    state = state,
                    registry = registry,
                    connection = connection,
                    onRetry = onRetryTasks,
                    onLoadMore = onLoadMoreTasks,
                    onOpenTask = onOpenTask,
                    onOpenRoute = onOpenRoute
                )

                Route.Me -> MineTab(
                    connection = connection,
                    hosts = state.hosts,
                    lines = state.lines,
                    modelsView = state.modelsView,
                    parkState = state.parkState,
                    parkBusy = state.parkBusy,
                    parkMessage = state.parkMessage,
                    parkHasManifest = state.parkHasManifest,
                    onParkInstall = onParkInstall,
                    onParkOpen = onParkOpen,
                    onParkUninstall = onParkUninstall,
                    onParkRefresh = onParkRefresh,
                    agentsView = state.agentsView,
                    projectsView = state.projectsView,
                    onRefreshAgents = onRefreshAgents,
                    onRefreshProjects = onRefreshProjects,
                    maintenanceView = state.maintenanceView,
                    feedbackView = state.feedbackView,
                    onRefreshFeedback = onRefreshFeedback,
                    feedbackSubmitBusy = state.feedbackSubmitBusy,
                    feedbackMessage = state.feedbackMessage,
                    onSubmitFeedback = onSubmitFeedback,
                    feedbackDetail = state.feedbackDetail,
                    feedbackAttachMessage = state.feedbackAttachMessage,
                    onUploadAttachment = onUploadAttachment,
                    onLoadDshNamespaces = onLoadDshNamespaces,
                    dshNamespaces = dshNamespaces,
                    diagnosticsExportMessage = state.diagnosticsExportMessage,
                    onOpenFeedbackDetail = onOpenFeedbackDetail,
                    onExportDiagnostics = onExportDiagnostics,
                    notificationsView = state.notificationsView,
                    onRefreshNotifications = onRefreshNotifications,
                    onAddComment = onAddComment,
                    knowledgeView = state.knowledgeView,
                    kbDetail = state.kbDetail,
                    kbDocsView = state.kbDocsView,
                    onRefreshKnowledge = onRefreshKnowledge,
                    onOpenKnowledgeDetail = onOpenKnowledgeDetail,
                    onOpenKnowledgeDocs = onOpenKnowledgeDocs,
                    projectDetail = state.projectDetail,
                    agentDetail = state.agentDetail,
                    onOpenProjectDetail = onOpenProjectDetail,
                    onOpenAgentDetail = onOpenAgentDetail,
                    pluginsView = state.pluginsView,
                    onRefreshPlugins = onRefreshPlugins,
                    backupsView = state.backupsView,
                    onRefreshBackups = onRefreshBackups,
                    securityView = state.securityView,
                    onRefreshSecurity = onRefreshSecurity,
                    notifSettingsView = state.notifSettingsView,
                    notifSaveMessage = state.notifSaveMessage,
                    onLoadNotifSettings = onLoadNotifSettings,
                    onSaveNotifSettings = onSaveNotifSettings,
                    featurePreset = state.featurePreset,
                    featureCustom = state.featureCustom,
                    onSetFeaturePreset = onSetFeaturePreset,
                    onToggleFeature = onToggleFeature,
                    filesView = state.filesView,
                    fileContent = state.fileContent,
                    onLoadFiles = onLoadFiles,
                    onLoadFileContent = onLoadFileContent,
                    libraryView = state.libraryView,
                    dshApiResult = state.dshApiResult,
                    onCallDshApi = onCallDshApi,
                    onRefreshLibrary = onRefreshLibrary,
                    parkStage = state.parkStage,
                    parkEnvReady = state.parkEnvReady,
                    parkEnvProgress = state.parkEnvProgress,
                    parkRootChoice = state.parkRootChoice,
                    onChooseParkRoot = onChooseParkRoot,
                    onRefreshMaintenance = onRefreshMaintenance,
                    onSetThemeMode = onSetThemeMode,
                    frontMode = state.frontMode,
                    localStorageBytes = state.localStorageBytes,
                    outboxPending = state.outboxPending,
                    onFlushOutbox = onFlushOutbox,
                    backendUrl = state.backendUrl,
                    backendHealth = state.backendHealth,
                    onSwitchHost = onSwitchHost,
                    onSwitchFrontMode = onSwitchFrontMode,
                    onOpenAudit = { onOpenRoute(Route.Audit) },
                    onOpenBackendHealth = { onOpenRoute(Route.BackendHealth) },
                    onBackendUrlChange = onBackendUrlChange,
                    onCheckBackendHealth = onCheckBackendHealth,
                    onEditConnection = onEditConnection,
                    onDisconnect = onDisconnect,
                    registry = registry,
                    persona = state.persona,
                    emotion = state.emotion,
                    memory = state.memory,
                    onOpenRoute = onOpenRoute
                )

                is Route.TaskDetail -> TaskDetailView(
                    detail = state.taskDetail,
                    taskId = route.taskId,
                    onRetry = { onOpenTask(route.taskId) },
                    write = state.write,
                    chat = state.chat,
                    onRequestTaskAction = onRequestTaskAction,
                    onChatTextChange = onChatTextChange,
                    onSendChat = onSendChat,
                    registry = registry,
                    connection = connection,
                    onOpenRoute = onOpenRoute
                )

                Route.Audit -> AuditScreen(audit = state.audit, onRetry = onRetryAudit)

                Route.BackendHealth -> BackendHealthPage(
                    backendUrl = state.backendUrl,
                    backendHealth = state.backendHealth,
                    onBackendUrlChange = onBackendUrlChange,
                    onCheckBackendHealth = onCheckBackendHealth
                )

                is Route.Extension -> ExtensionRouteView(
                    route = route,
                    registry = registry,
                    connection = connection,
                    state = state,
                    onOpenRoute = onOpenRoute,
                    onPetNameChange = onPetNameChange,
                    onPetSkinChange = onPetSkinChange,
                    onRefreshMemory = onRefreshMemory
                )

                is Route.NotFound -> NotFoundView(rawPath = route.rawPath, onOpenRoute = onOpenRoute)
            }
        }
    }
}

@Composable
private fun BackendHealthPage(
    backendUrl: String,
    backendHealth: LoadState<BackendHealth>,
    onBackendUrlChange: (String) -> Unit,
    onCheckBackendHealth: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("后端健康（PR Agent）") {
            BackendHealthBody(
                backendUrl = backendUrl,
                backendHealth = backendHealth,
                onBackendUrlChange = onBackendUrlChange,
                onCheckBackendHealth = onCheckBackendHealth
            )
        }
        Text(
            text = "只读检查后端 /health；地址与检查结果仅保存在本机界面偏好/内存，不写日志。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BackendHealthBody(
    backendUrl: String,
    backendHealth: LoadState<BackendHealth>,
    onBackendUrlChange: (String) -> Unit,
    onCheckBackendHealth: () -> Unit
) {
    OutlinedTextField(
        value = backendUrl,
        onValueChange = onBackendUrlChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("后端地址（默认 http://127.0.0.1:8787）") },
        singleLine = true
    )
    Spacer(Modifier.height(8.dp))
    Button(
        onClick = onCheckBackendHealth,
        enabled = backendHealth !is LoadState.Loading,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (backendHealth is LoadState.Loading) "检查中…" else "检查后端健康")
    }
    Spacer(Modifier.height(6.dp))
    when (backendHealth) {
        LoadState.Idle -> Text(
            text = "尚未检查",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        LoadState.Loading -> Text(
            text = "正在读取后端 /health…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        is LoadState.Failed -> Text(
            text = backendHealth.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )

        is LoadState.Ready -> {
            val healthValue = backendHealth.value
            Text(
                text = "状态 ${healthValue.status}" +
                    (if (healthValue.version.isNotBlank()) " · 版本 ${healthValue.version}" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = statusColor(
                    when (healthValue.status) {
                        "ok" -> "ready"
                        "degraded" -> "partial"
                        else -> "unavailable"
                    }
                )
            )
            if (healthValue.checks.isEmpty()) {
                Text(
                    text = "后端响应没有 checks 分项",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                healthValue.checks.forEach { check -> BackendCheckRow(check) }
            }
        }
    }
}

@Composable
private fun NotFoundView(rawPath: String, onOpenRoute: (Route) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "页面不存在",
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = rawPath,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onOpenRoute(Route.Inbox()) }) { Text("返回收件箱") }
    }
}

@Composable
private fun ExtensionRouteView(
    route: Route.Extension,
    registry: FeatureRegistry,
    connection: Connection.Connected,
    state: UiState,
    onOpenRoute: (Route) -> Unit,
    onPetNameChange: (String) -> Unit,
    onPetSkinChange: (String) -> Unit,
    onRefreshMemory: () -> Unit,
    onUpdateMemory: (MemoryItem, String) -> Unit = { _, _ -> },
    onImportMemories: (String) -> Unit = {},
    onLoadMemoryPolicies: () -> Unit = {},
    onSaveMemoryPolicies: (String) -> Unit = {},
    onMergeMemories: (String, Int, List<String>) -> Unit = { _, _, _ -> }
) {
    when (val resolution = registry.resolve(route, capabilityStatusMap(connection))) {
        is RouteResolution.Extension -> when (resolution.module.id) {
            AppFeatures.PET_MODULE_ID -> PetRouteView(
                page = resolution.subPath.ifBlank {
                    resolution.module.route.defaultSubPath ?: "house"
                },
                state = state,
                onOpenRoute = onOpenRoute,
                onPetNameChange = onPetNameChange,
                onPetSkinChange = onPetSkinChange
            )

            AppFeatures.MEMORY_MODULE_ID -> MemoryRouteView(
                memory = state.memory,
                onRetry = onRefreshMemory,
                onUpdateMemory = onUpdateMemory,
                saveMessage = state.memorySaveMessage,
                onImportMemories = onImportMemories,
                importMessage = state.memoryImportMessage,
                policiesView = state.memoryPoliciesView,
                onLoadPolicies = onLoadMemoryPolicies,
                onSavePolicies = onSaveMemoryPolicies,
                policySaveMessage = state.memoryPolicySaveMessage,
                onMergeMemories = onMergeMemories
            )

            AppFeatures.ZHIYAO_MODULE_ID -> ZhiyaoScreen(
                tasks = state.tasks,
                approvals = state.approvals,
                projects = state.projectsView
            )

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "模块「${resolution.module.title}」",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "扩展模块已注册（/ext/${resolution.module.id}）；该模块业务页面尚未接入。",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = { onOpenRoute(Route.Me) }) { Text("返回我的") }
            }
        }

        is RouteResolution.Unavailable -> Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "模块「${resolution.module.title}」不可用",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "原因码：${resolution.reason}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = { onOpenRoute(Route.Me) }) { Text("返回我的") }
        }

        is RouteResolution.NotFound -> NotFoundView(resolution.path, onOpenRoute)
        is RouteResolution.Core -> NotFoundView(route.path, onOpenRoute)
    }
}

// ---------- 收件箱 ----------



@Composable
private fun InboxTab(
    inbox: LoadState<InboxPage>,
    approvals: LoadState<ApprovalPage>,
    chatsView: LoadState<List<ChatInfo>>,
    approvalUi: ApprovalUi,
    filter: String?,
    registry: FeatureRegistry,
    connection: Connection.Connected?,
    onRetryInbox: () -> Unit,
    onRetryApprovals: () -> Unit,
    onRefreshChats: () -> Unit,
    onToggleApproval: (String) -> Unit,
    onApprovalReasonChange: (String) -> Unit,
    onRequestApprovalDecision: (String, String, String, Int) -> Unit,
    onOpenTask: (String) -> Unit,
    onOpenRoute: (Route) -> Unit
) {
    // 路由约定 all 与缺省等价；防御直接构造 Route.Inbox("all") 的情况。
    val activeFilter = filter?.takeIf { it != "all" }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // v0.14 HOME-001 简化：工作台总览（待审批 / 收件箱计数，来自既有只读投影，不新增端点）
        if (activeFilter == null) {
            item(key = "overview") {
                SectionCard("工作台总览") {
                    val approvalCount = (approvals as? LoadState.Ready)?.value?.items?.size
                    val inboxCount = (inbox as? LoadState.Ready)?.value?.items?.size
                    Text(
                        text = "待审批：" + (approvalCount?.toString() ?: "—") + " · 收件箱：" + (inboxCount?.toString() ?: "—"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
        // v0.15 CHAT-001 简化：对话列表只读（来自 /chats，适配层先行）
        if (activeFilter == null) {
            item(key = "chats") {
                SectionCard("对话（只读）") {
                    when (val v = chatsView) {
                        LoadState.Idle, LoadState.Loading -> Text("加载对话…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        is LoadState.Failed -> {
                            Text(v.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = onRefreshChats) { Text("重试") }
                        }
                        is LoadState.Ready -> if (v.value.isEmpty()) {
                            Text("暂无对话", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            v.value.forEach { c ->
                                Text(
                                    "· " + (c.title ?: c.id) + (c.unread?.takeIf { it > 0 }?.let { "（未读 " + it + "）" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }
        // v0.8：收件箱 Tab 顶部固定「待审批」区，独立于收件箱自身可用性；
        // v0.10.1：侧栏筛选为其它分类时隐藏待审批区，只筛「待审批」时只显示待审批区。
        if (activeFilter == null || activeFilter == "approval") {
            item(key = "approvals-section") {
                ApprovalsCard(
                    approvals = approvals,
                    approvalUi = approvalUi,
                    onRetry = onRetryApprovals,
                    onToggle = onToggleApproval,
                    onReasonChange = onApprovalReasonChange,
                    onRequestDecision = onRequestApprovalDecision
                )
            }
        }
        if (activeFilter == "approval") return@LazyColumn
        if (activeFilter == null) {
            item(key = "workbench-inbox") {
                WorkbenchSlotHost(
                    slot = WorkbenchSlot.INBOX_AFTER_APPROVALS,
                    registry = registry,
                    connection = connection,
                    onOpenRoute = onOpenRoute
                )
            }
        }
        when (inbox) {
            LoadState.Idle, LoadState.Loading -> item(key = "inbox-loading") {
                Text(
                    text = "加载收件箱…",
                    modifier = Modifier.padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            is LoadState.Failed -> item(key = "inbox-failed") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = inbox.message,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onRetryInbox,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("重试")
                    }
                }
            }

            is LoadState.Ready -> {
                val page = inbox.value
                val filteredItems = if (activeFilter == null) {
                    page.items
                } else {
                    page.items.filter { it.category == activeFilter }
                }
                val filteredCategories = if (activeFilter == null) {
                    page.categories
                } else {
                    page.categories.filter { it.key == activeFilter }
                }
                val unavailable = page.availability.status != "ready"
                if (page.availability.status != "ready") {
                    item(key = "inbox-banner") {
                        NoticeBanner("收件箱状态：${page.availability.status}${reasonSuffix(page.availability.reasons)}")
                    }
                }
                if (activeFilter != null && filteredCategories.isEmpty() && filteredItems.isEmpty()) {
                    item(key = "inbox-filter-empty") {
                        SectionCard("筛选：${INBOX_CATEGORY_LABELS[activeFilter] ?: activeFilter}") {
                            if (unavailable) {
                                // 不可用与空数据严格区分：不把「不可用」显示成「没有条目」。
                                Text(
                                    text = "不可用：${page.availability.status}${reasonSuffix(page.availability.reasons)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else {
                                Text(
                                    text = "该筛选下没有条目",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            TextButton(onClick = { onOpenRoute(Route.Inbox()) }) { Text("查看全部") }
                        }
                    }
                }
                if (filteredCategories.isEmpty() && filteredItems.isNotEmpty()) {
                    item(key = "inbox-items") {
                        SectionCard("条目（${filteredItems.size}）") {
                            filteredItems.forEach { item -> InboxItemRow(item, onOpenTask) }
                        }
                    }
                } else if (filteredCategories.isNotEmpty()) {
                    filteredCategories.forEach { category ->
                        item(key = "category-${category.key}") {
                            InboxCategoryCard(category, onOpenTask)
                        }
                    }
                } else if (activeFilter == null) {
                    item(key = "inbox-items") {
                        SectionCard("条目（0）") {
                            Text(
                                text = if (unavailable) "没有可显示的条目（状态：${page.availability.status}）" else "没有条目",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApprovalsCard(
    approvals: LoadState<ApprovalPage>,
    approvalUi: ApprovalUi,
    onRetry: () -> Unit,
    onToggle: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    onRequestDecision: (String, String, String, Int) -> Unit
) {
    SectionCard("待审批") {
        when (approvals) {
            LoadState.Idle, LoadState.Loading -> Text(
                text = "加载审批队列…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            is LoadState.Failed -> {
                Text(
                    text = approvals.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onRetry) { Text("重试") }
            }

            is LoadState.Ready -> {
                val page = approvals.value
                if (page.availability.status != "ready") {
                    Text(
                        text = "审批队列状态：${page.availability.status}${reasonSuffix(page.availability.reasons)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor(page.availability.status)
                    )
                    Spacer(Modifier.height(4.dp))
                }
                if (page.items.isEmpty()) {
                    Text(
                        text = if (page.availability.status == "ready") "没有待审批" else "没有可显示的审批（状态：${page.availability.status}）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    page.items.forEach { item ->
                        ApprovalRow(
                            item = item,
                            approvalUi = approvalUi,
                            expanded = approvalUi.expandedId == item.id,
                            onToggle = onToggle,
                            onReasonChange = onReasonChange,
                            onRequestDecision = onRequestDecision
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ApprovalRow(
    item: ApprovalItem,
    approvalUi: ApprovalUi,
    expanded: Boolean,
    onToggle: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    onRequestDecision: (String, String, String, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(item.id) }
            .padding(vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = item.title.ifBlank { "（无标题审批）" },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = approvalStatusLabel(item.status),
                style = MaterialTheme.typography.labelSmall,
                color = if (item.status == "pending") {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        val meta = buildList {
            item.taskId?.let { add("task $it") }
            add("v${item.version}")
            item.requestedBy?.let { add(it) }
            item.createdAt?.let { add(it) }
        }.joinToString(" · ")
        Text(
            text = meta,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        item.summary?.let { summary ->
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            if (item.status != "pending") {
                Text(
                    text = "该审批已结束（${item.status}），不能再操作",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                OutlinedTextField(
                    value = approvalUi.reason,
                    onValueChange = onReasonChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("拒绝理由（拒绝时必填，≤1000 字）") },
                    minLines = 1,
                    maxLines = 4
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onRequestDecision(item.id, "approve", "", item.version) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("同意")
                    }
                    OutlinedButton(
                        onClick = { onRequestDecision(item.id, "reject", approvalUi.reason, item.version) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("拒绝")
                    }
                }
            }
        }
    }
}

private fun approvalStatusLabel(status: String): String = when (status) {
    "pending" -> "待审批"
    "approved" -> "已同意"
    "rejected" -> "已拒绝"
    "cancelled", "canceled" -> "已取消"
    "expired" -> "已过期"
    else -> status
}

@Composable
private fun InboxCategoryCard(category: InboxCategory, onOpenTask: (String) -> Unit) {
    val label = INBOX_CATEGORY_LABELS[category.key] ?: category.key
    SectionCard(label) {
        Text(
            text = "${category.availability.status}${reasonSuffix(category.availability.reasons)}",
            style = MaterialTheme.typography.labelSmall,
            color = statusColor(category.availability.status)
        )
        Spacer(Modifier.height(4.dp))
        val items = category.items
        when {
            items == null -> Text(
                text = "不可用：" + category.availability.reasons.joinToString("、").ifBlank { category.availability.status },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            items.isEmpty() -> Text(
                text = "没有条目",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            else -> items.forEach { item -> InboxItemRow(item, onOpenTask) }
        }
    }
}

@Composable
private fun InboxItemRow(item: InboxItem, onOpenTask: (String) -> Unit) {
    val taskId = item.taskId
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (taskId != null) Modifier.clickable { onOpenTask(taskId) } else Modifier)
            .padding(vertical = 6.dp)
    ) {
        Text(
            text = item.title.ifBlank { "（无标题）" },
            style = MaterialTheme.typography.bodyMedium
        )
        val meta = buildList {
            if (item.source.isNotBlank()) add(item.source)
            if (item.at.isNotBlank()) add(item.at)
            if (taskId != null) add("task $taskId")
        }.joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ---------- 任务 ----------

@Composable
private fun TasksTab(
    state: UiState,
    registry: FeatureRegistry,
    connection: Connection.Connected?,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenTask: (String) -> Unit,
    onOpenRoute: (Route) -> Unit
) {
    val statusFilter = (state.route as? Route.Tasks)?.status?.takeIf { it != "all" }
    when (val tasks = state.tasks) {
        LoadState.Idle, LoadState.Loading -> CenteredStatus("加载任务…")
        is LoadState.Failed -> ErrorRetryView(tasks.message, onRetry)
        is LoadState.Ready -> {
            val page: TaskPage = tasks.value
            val visible = if (statusFilter == null) {
                page.items
            } else {
                page.items.filter { TaskFilters.matches(it.status, statusFilter) }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (page.availability.status != "ready") {
                    item {
                        NoticeBanner("任务状态：${page.availability.status}${reasonSuffix(page.availability.reasons)}")
                    }
                }
                val feed = state.events
                if (feed.gap) {
                    item(key = "events-gap") {
                        NoticeBanner("事件流游标断档，正在重新拉取任务列表")
                    }
                }
                if (feed.recent.isNotEmpty()) {
                    item(key = "events-recent") {
                        SectionCard("最近活动（${feed.recent.size}）") {
                            feed.recent.take(5).forEach { event ->
                                Text(
                                    text = buildList {
                                        add(EventLabels.label(event.type))
                                        event.taskId?.let { add(it) }
                                        event.status?.let { add("状态 $it") }
                                        add(event.at)
                                    }.joinToString(" · "),
                                    modifier = Modifier.padding(vertical = 2.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                val eventsError = feed.lastError
                if (eventsError != null) {
                    item(key = "events-error") {
                        Text(
                            text = "事件流：$eventsError（下次刷新重试）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                item(key = "workbench-tasks") {
                    WorkbenchSlotHost(
                        slot = WorkbenchSlot.TASKS_BEFORE_LIST,
                        registry = registry,
                        connection = connection,
                        onOpenRoute = onOpenRoute
                    )
                }
                if (visible.isEmpty()) {
                    item(key = "tasks-empty") {
                        if (statusFilter != null) {
                            SectionCard("筛选：${TaskFilters.label(statusFilter)}") {
                                // 不可用与空数据严格区分：只有 availability ready 时才说「没有匹配」。
                                Text(
                                    text = if (page.availability.status == "ready") {
                                        "没有匹配的任务"
                                    } else {
                                        "不可用：${page.availability.status}${reasonSuffix(page.availability.reasons)}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (page.availability.status == "ready") {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    }
                                )
                                Spacer(Modifier.height(4.dp))
                                TextButton(onClick = { onOpenRoute(Route.Tasks()) }) { Text("查看全部") }
                            }
                        } else {
                            Text(
                                text = if (page.availability.status == "ready") "没有任务" else "没有可显示的任务（状态：${page.availability.status}）",
                                modifier = Modifier.padding(vertical = 24.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                items(visible, key = { it.id.ifBlank { it.title + it.status } }) { task ->
                    TaskRow(task, onOpenTask)
                }
                if (page.nextCursor != null) {
                    item {
                        OutlinedButton(
                            onClick = onLoadMore,
                            enabled = !state.loadingMoreTasks,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(if (state.loadingMoreTasks) "加载中…" else "加载更多")
                        }
                    }
                }
                val loadMoreError = state.loadMoreError
                if (loadMoreError != null) {
                    item {
                        Text(
                            text = "加载更多失败：$loadMoreError",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskRow(task: TaskSummary, onOpenTask: (String) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenTask(task.id) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = task.title.ifBlank { "（无标题任务）" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            val meta = buildList {
                if (task.status.isNotBlank()) add(task.status)
                if (task.id.isNotBlank()) add(task.id)
                task.projectId?.let { add("项目 $it") }
                task.agentId?.let { add("Agent $it") }
                task.updatedAt?.let { add(it) }
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TaskDetailView(
    detail: LoadState<TaskDetail>,
    taskId: String,
    onRetry: () -> Unit,
    write: WriteUi,
    chat: ChatUi,
    onRequestTaskAction: (String, String) -> Unit,
    onChatTextChange: (String) -> Unit,
    onSendChat: () -> Unit,
    registry: FeatureRegistry,
    connection: Connection.Connected?,
    onOpenRoute: (Route) -> Unit
) {
    when (detail) {
        LoadState.Idle, LoadState.Loading -> CenteredStatus("加载任务详情…")
        is LoadState.Failed -> ErrorRetryView(detail.message, onRetry)
        is LoadState.Ready -> {
            val value = detail.value
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (value.availability.status != "ready") {
                    NoticeBanner("任务详情状态：${value.availability.status}${reasonSuffix(value.availability.reasons)}")
                }
                SectionCard("概览") {
                    val overviewAvailability = value.overviewAvailability
                    when {
                        overviewAvailability == null -> Text(
                            text = "响应缺少 overview.availability",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        overviewAvailability.status == "unavailable" -> Text(
                            text = "不可用：" + overviewAvailability.reasons.joinToString("、").ifBlank { overviewAvailability.status },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        else -> {
                            InfoRow("标题", value.title)
                            InfoRow("状态", value.status)
                            InfoRow("任务", taskId)
                            InfoRow("可用性", "${overviewAvailability.status}${reasonSuffix(overviewAvailability.reasons)}")
                        }
                    }
                }
                WorkbenchSlotHost(
                    slot = WorkbenchSlot.TASK_DETAIL_AFTER_OVERVIEW,
                    registry = registry,
                    connection = connection,
                    onOpenRoute = onOpenRoute
                )
                TaskBlockCard("消息", value.messages)
                TaskBlockCard("子任务", value.subtasks)
                TaskBlockCard("产物", value.outputs)
                SectionCard("对话（自研面板）") {
                    Text(
                        text = "对当前任务追加一条消息。宿主未实现该扩展端点时会显示原因码，不伪造成功。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = chat.text,
                        onValueChange = onChatTextChange,
                        label = { Text("输入消息") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    chat.error?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    chat.receipt?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = onSendChat,
                            enabled = !chat.sending && chat.text.isNotBlank()
                        ) { Text(if (chat.sending) "发送中…" else "发送") }
                    }
                }
                TaskActions(
                    status = value.status,
                    taskId = taskId,
                    submitting = write.submitting,
                    onRequestTaskAction = onRequestTaskAction
                )
            }
        }
    }
}

/**
 * 任务详情底部动作（SPEC-v0.3 FR-3/FR-4）。
 * 只负责发起二次确认，真正的请求由 ViewModel 发；能力门禁也在 ViewModel 里。
 */
@Composable
private fun TaskActions(
    status: String,
    taskId: String,
    submitting: Boolean,
    onRequestTaskAction: (String, String) -> Unit
) {
    val terminal = status in TERMINAL_TASK_STATUSES
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(
            onClick = { onRequestTaskAction(taskId, "pause") },
            enabled = !terminal && !submitting && status != "paused"
        ) { Text("暂停") }
        TextButton(
            onClick = { onRequestTaskAction(taskId, "resume") },
            enabled = !terminal && !submitting && status == "paused"
        ) { Text("继续") }
        TextButton(
            onClick = { onRequestTaskAction(taskId, "stop") },
            enabled = !terminal && !submitting,
            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            )
        ) { Text("停止") }
    }
    if (terminal) {
        Text(
            text = "任务已结束，动作不可用",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal val TERMINAL_TASK_STATUSES = setOf(
    "completed",
    "failed",
    "cancelled",
    "canceled",
    "stopped",
    "done"
)

@Composable
private fun TaskBlockCard(title: String, block: TaskBlock) {
    SectionCard(title) {
        val availability = block.availability
        when {
            availability == null -> Text(
                text = "响应缺少 availability",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            availability.status == "unavailable" -> Text(
                text = "不可用：" + availability.reasons.joinToString("、").ifBlank { availability.status },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            block.items == null -> Text(
                text = "没有可显示的条目（${availability.status}）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            block.items.isEmpty() -> Text(
                text = "没有条目",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            else -> block.items.forEach { item ->
                Column(Modifier.padding(vertical = 4.dp)) {
                    Text(
                        text = item.title.ifBlank { item.id.ifBlank { "（无标题）" } },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

// ---------- 我的 ----------

@Composable
private fun MineTab(
    connection: Connection.Connected,
    hosts: List<HostProfile>,
    lines: List<HostLine>,
    modelsView: LoadState<ModelsOverview>,
    parkState: ParkState,
    parkBusy: Boolean,
    parkMessage: String?,
    parkHasManifest: Boolean,
    onParkInstall: () -> Unit,
    onParkOpen: () -> Unit,
    onParkUninstall: () -> Unit,
    onParkRefresh: () -> Unit,
    agentsView: LoadState<List<AgentInfo>>,
    projectsView: LoadState<List<ProjectInfo>>,
    projectDetail: LoadState<ProjectDetail?>,
    agentDetail: LoadState<AgentDetail?>,
    onRefreshAgents: () -> Unit,
    onRefreshProjects: () -> Unit,
    onOpenProjectDetail: (String) -> Unit,
    onOpenAgentDetail: (String) -> Unit,
    maintenanceView: LoadState<MaintenanceInfo>,
    feedbackView: LoadState<List<FeedbackTicket>>,
    onRefreshFeedback: () -> Unit,
    feedbackSubmitBusy: Boolean,
    feedbackMessage: String?,
    onSubmitFeedback: (String, String, String) -> Unit,
    onAddComment: (String, String) -> Unit,
    knowledgeView: LoadState<List<KnowledgeBase>>,
    kbDetail: LoadState<KnowledgeBaseDetail?>,
    kbDocsView: LoadState<List<KnowledgeDocument>>,
    onRefreshKnowledge: () -> Unit,
    onOpenKnowledgeDetail: (String) -> Unit,
    onOpenKnowledgeDocs: (String) -> Unit,
    pluginsView: LoadState<List<PluginInfo>>,
    onRefreshPlugins: () -> Unit,
    backupsView: LoadState<List<BackupInfo>>,
    onRefreshBackups: () -> Unit,
    securityView: LoadState<List<SecurityItem>>,
    onRefreshSecurity: () -> Unit,
    featurePreset: FeaturePreset,
    featureCustom: Set<String>,
    onSetFeaturePreset: (FeaturePreset) -> Unit,
    onToggleFeature: (String, Boolean) -> Unit,
    filesView: LoadState<FileListPage>,
    fileContent: LoadState<FileContent?>,
    onLoadFiles: (String, String) -> Unit,
    onLoadFileContent: (String, String) -> Unit,
    libraryView: LoadState<List<LibraryItem>>,
    dshApiResult: LoadState<String?>,
    onCallDshApi: (String, String, String?) -> Unit,
    onRefreshLibrary: () -> Unit,
    parkStage: ParkBootstrapStage,
    parkEnvReady: Boolean,
    parkEnvProgress: Int,
    parkRootChoice: ParkRootChoice,
    onChooseParkRoot: (ParkRootChoice) -> Unit,
    notifSettingsView: LoadState<NotificationSettings>,
    notifSaveMessage: String?,
    onLoadNotifSettings: () -> Unit,
    onSaveNotifSettings: (NotificationSettings) -> Unit,
    feedbackDetail: LoadState<FeedbackDetail?>,
    feedbackAttachMessage: String?,
    onUploadAttachment: (String, String, Long, String) -> Unit,
    onLoadDshNamespaces: () -> Unit,
    dshNamespaces: LoadState<List<DshApiNamespace>>,
    diagnosticsExportMessage: String?,
    onOpenFeedbackDetail: (String) -> Unit,
    onExportDiagnostics: (String) -> Unit,
    notificationsView: LoadState<List<NotificationItem>>,
    onRefreshNotifications: () -> Unit,
    onRefreshMaintenance: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    frontMode: FrontMode,
    localStorageBytes: Long?,
    outboxPending: Int,
    onFlushOutbox: () -> Unit,
    onOpenAudit: () -> Unit,
    onOpenBackendHealth: () -> Unit,
    backendUrl: String,
    backendHealth: LoadState<BackendHealth>,
    onBackendUrlChange: (String) -> Unit,
    onCheckBackendHealth: () -> Unit,
    onSwitchHost: (String) -> Unit,
    onSwitchFrontMode: (FrontMode) -> Unit,
    onEditConnection: () -> Unit,
    onDisconnect: () -> Unit,
    registry: FeatureRegistry,
    persona: LoadState<Persona>,
    emotion: LoadState<Emotion>,
    memory: LoadState<MemoryPage>,
    onOpenRoute: (Route) -> Unit
) {
    val meta = connection.meta
    val health = connection.health
    val featVisible = FeatureCatalog.resolve(featurePreset, featureCustom)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("主机") {
            InfoRow("实例", instanceBadge(connection.hostUrl))
            InfoRow("名称", meta.hostName)
            InfoRow("类型", meta.hostKind)
            InfoRow("hostId", meta.hostId)
            InfoRow("DSH", meta.dshVersion)
            InfoRow("适配层", meta.adapterVersion)
            InfoRow(
                "契约",
                if (meta.contractMajor >= 0) "${meta.contractMajor}.${meta.contractMinor}" else ""
            )
            InfoRow("地址", connection.hostUrl)
            InfoRow("健康", health.status)
            InfoRow("最近检查", formatTime(connection.checkedAt))
        }

        SectionCard("线路（${lines.size}）") {
            if (lines.isEmpty()) {
                Text(
                    text = "这台主机还没有线路记录；成功连接一次后会自动补上。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                lines.forEach { line ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text(
                            text = line.label.ifBlank { kindLabel(line.kind) },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = line.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "优先级 ${line.priority} · ${statusText(line)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = onEditConnection, modifier = Modifier.fillMaxWidth()) {
                    Text("管理线路")
                }
            }
        }

        SectionCard("已保存的主机（${hosts.size}）") {
            if (hosts.isEmpty()) {
                Text(
                    text = "本机还没有保存的主机",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                hosts.forEach { host ->
                    val isCurrent = host.baseUrl == connection.hostUrl
                    HostRow(host = host, isCurrent = isCurrent, onSwitch = { onSwitchHost(host.id) })
                }
            }
        }

        SectionCard("离线队列") {
            Text("待发送操作：" + outboxPending + " 条", style = MaterialTheme.typography.bodySmall)
            if (outboxPending > 0) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onFlushOutbox) { Text("立即重发") }
            } else {
                Text("无待发送操作", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        SectionCard("资料库（只读）") {
            ReadOnlyRows("资料库", libraryView, onRefreshLibrary, label = { li -> (li.title ?: li.id) + (li.type?.let { " · " + it } ?: "") })
        }

        if ("security" in featVisible) SectionCard("安全（只读）") {
            ReadOnlyRows("安全检查", securityView, onRefreshSecurity, label = { s ->
                (s.title ?: s.id) + (s.status?.let { " · " + it } ?: "") + (s.severity?.let { " · " + it } ?: "")
            })
        }

        if ("backups" in featVisible) SectionCard("备份（只读）") {
            ReadOnlyRows("备份", backupsView, onRefreshBackups, label = { b ->
                (b.createdAt ?: b.id) + (b.size?.let { " · " + it + "B" } ?: "") + (b.status?.let { " · " + it } ?: "")
            })
        }

        SectionCard("文件（只读）") {
            var curRoot by remember { mutableStateOf(connection.meta.filesRoots.firstOrNull() ?: "") }
            var contentOpen by remember { mutableStateOf(false) }
            if (connection.meta.filesRoots.isEmpty()) {
                Text("宿主未声明允许根（meta.files.roots 为空），文件浏览置灰", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    connection.meta.filesRoots.forEach { root ->
                        OutlinedButton(onClick = { curRoot = root; onLoadFiles(root, "") }) { Text(if (curRoot == root) "• " + root else root) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                when (val v = filesView) {
                    LoadState.Idle -> Text("选择根后加载", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LoadState.Loading -> Text("加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    is LoadState.Failed -> { Text(v.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error); TextButton(onClick = { if (curRoot.isNotBlank()) onLoadFiles(curRoot, "") }) { Text("重试") } }
                    is LoadState.Ready -> {
                        if (v.value.entries.isEmpty()) Text("空目录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else v.value.entries.forEach { e ->
                            TextButton(onClick = { onLoadFileContent(curRoot, e.path ?: e.name); contentOpen = true }) {
                                Text("· " + e.name + (e.type?.let { " · " + it } ?: ""))
                            }
                        }
                    }
                }
                if (contentOpen) {
                    AlertDialog(
                        onDismissRequest = { contentOpen = false },
                        confirmButton = { TextButton(onClick = { contentOpen = false }) { Text("关闭") } },
                        title = { Text("文件内容") },
                        text = {
                            when (val c = fileContent) {
                                LoadState.Idle, LoadState.Loading -> Text("加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                is LoadState.Failed -> Text(c.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                is LoadState.Ready -> {
                                    val fc = c.value
                                    if (fc == null) Text("未找到", style = MaterialTheme.typography.bodySmall) else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(fc.content.ifBlank { "（空文件）" }, style = MaterialTheme.typography.bodySmall)
                                        if (fc.truncated == true) Text("（内容已截断，仅显示部分）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }

        if ("plugins" in featVisible) SectionCard("插件（只读）") {
            ReadOnlyRows("插件", pluginsView, onRefreshPlugins, label = { p ->
                (p.name ?: p.id) + (p.version?.let { " v" + it } ?: "") + (p.status?.let { " · " + it } ?: "")
            })
        }

        if ("knowledge" in featVisible) SectionCard("知识库（只读）") {
            var kbDetailId by remember { mutableStateOf<String?>(null) }
            // kbDocsView 是单一共享字段；记录已加载的 KB，避免换 KB 时把上一份文档错挂到新标题下。
            var kbDocsFor by remember { mutableStateOf<String?>(null) }
            (knowledgeView as? LoadState.Ready)?.value?.let { list ->
                if (list.isNotEmpty()) {
                    val docs = list.sumOf { it.documents ?: 0 }
                    val chunks = list.sumOf { it.chunks ?: 0 }
                    Text("共 " + list.size + " 个知识库 · 文档 " + docs + " · 切片 " + chunks, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ReadOnlyRows("知识库", knowledgeView, onRefreshKnowledge, label = { k ->
                (k.name ?: k.id) + (k.documents?.let { " · 文档 " + it } ?: "")
            }, onItemClick = { k -> onOpenKnowledgeDetail(k.id); kbDetailId = k.id })
            if (kbDetailId != null) {
                AlertDialog(
                    onDismissRequest = { kbDetailId = null },
                    confirmButton = { TextButton(onClick = { kbDetailId = null }) { Text("关闭") } },
                    title = { Text("知识库详情") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            when (kbDetail) {
                                LoadState.Idle, LoadState.Loading -> Text("加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                is LoadState.Failed -> Text(kbDetail.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                is LoadState.Ready -> {
                                    val d = kbDetail.value
                                    if (d == null) Text("未找到", style = MaterialTheme.typography.bodySmall) else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("名称：" + (d.name ?: d.id), style = MaterialTheme.typography.bodyMedium)
                                        Text("描述：" + (d.description ?: "—"), style = MaterialTheme.typography.bodySmall)
                                        Text("文档：" + (d.documents?.toString() ?: "—") + " · 切片：" + (d.chunks?.toString() ?: "—"), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { kbDetailId?.let { id -> kbDocsFor = id; onOpenKnowledgeDocs(id) } }, modifier = Modifier.fillMaxWidth()) { Text("加载文档") }
                            if (kbDocsFor != kbDetailId) {
                                Text("点「加载文档」获取文档列表", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else when (kbDocsView) {
                                LoadState.Idle -> Text("点「加载文档」获取文档列表", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                LoadState.Loading -> Text("加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                is LoadState.Failed -> Text(kbDocsView.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                is LoadState.Ready -> {
                                    val docs = kbDocsView.value
                                    if (docs.isEmpty()) Text("无文档", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) else Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        docs.forEach { doc ->
                                            Text("· " + (doc.name ?: doc.id) + (doc.size?.let { " · " + it } ?: "") + (doc.status?.let { " · " + it } ?: ""), style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                )
            }
        }

        SectionCard("通知设置") {
            when (val v = notifSettingsView) {
                LoadState.Idle, LoadState.Loading -> Text("加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                is LoadState.Failed -> {
                    Text(v.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onLoadNotifSettings) { Text("重试") }
                }
                is LoadState.Ready -> {
                    val draft = remember(v.value) { mutableStateOf(v.value) }
                    val s = draft.value
                    s.categories.forEachIndexed { index, category ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(category.label ?: category.key, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = category.enabled, onCheckedChange = { on ->
                                val next = s.categories.toMutableList()
                                next[index] = category.copy(enabled = on)
                                draft.value = s.copy(categories = next)
                            })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("免打扰", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = s.dnd?.enabled == true, onCheckedChange = { on ->
                            draft.value = s.copy(dnd = (s.dnd ?: DndWindow(enabled = on)).copy(enabled = on))
                        })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("声音", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = s.sound == true, onCheckedChange = { on -> draft.value = s.copy(sound = on) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("振动", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = s.vibration == true, onCheckedChange = { on -> draft.value = s.copy(vibration = on) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("锁屏显示", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = s.lockscreen == true, onCheckedChange = { on -> draft.value = s.copy(lockscreen = on) })
                    }
                    Row {
                        TextButton(onClick = { onSaveNotifSettings(draft.value) }) { Text("保存") }
                        TextButton(onClick = onLoadNotifSettings) { Text("重新加载") }
                    }
                    notifSaveMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }

        if ("notifications" in featVisible) SectionCard("通知（只读）") {
            var notifDetail by remember { mutableStateOf<NotificationItem?>(null) }
            (notificationsView as? LoadState.Ready)?.value?.let { list ->
                val unread = list.count { it.unread == true }
                if (list.isNotEmpty()) Text("未读 " + unread + " / 共 " + list.size, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ReadOnlyRows("通知", notificationsView, onRefreshNotifications, label = { n ->
                (n.title ?: n.id) + (if (n.unread == true) " •" else "")
            }, onItemClick = { n -> notifDetail = n })
            notifDetail?.let { n ->
                AlertDialog(
                    onDismissRequest = { notifDetail = null },
                    confirmButton = { TextButton(onClick = { notifDetail = null }) { Text("关闭") } },
                    title = { Text("通知详情") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("标题：" + (n.title ?: n.id), style = MaterialTheme.typography.bodyMedium)
                            Text("正文：" + (n.body ?: "—"), style = MaterialTheme.typography.bodySmall)
                            Text("时间：" + (n.createdAt ?: "—"), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                )
            }
        }

        SectionCard("语言与地区") {
            val locale = java.util.Locale.getDefault()
            Text("语言：" + locale.displayLanguage + "（" + locale.toLanguageTag() + "）", style = MaterialTheme.typography.bodySmall)
            Text("时区：" + java.util.TimeZone.getDefault().id, style = MaterialTheme.typography.bodySmall)
            Text("跟随系统；应用内切换待后续（契约/系统 API 支持后接入）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if ("feedback" in featVisible) SectionCard("反馈") {
            var composing by remember { mutableStateOf(false) }
            var fType by remember { mutableStateOf("Bug") }
            var fTitle by remember { mutableStateOf("") }
            var fDesc by remember { mutableStateOf("") }
            var detailDialogOpen by remember { mutableStateOf(false) }
            var fFilter by remember { mutableStateOf("全部") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("全部", "Bug", "异常", "建议").forEach { tp ->
                    OutlinedButton(onClick = { fFilter = tp }) { Text(if (fFilter == tp) "• " + tp else tp) }
                }
            }
            (feedbackView as? LoadState.Ready)?.value?.let { list ->
                if (list.isNotEmpty()) {
                    val bug = list.count { it.type == "Bug" }
                    val ex = list.count { it.type == "异常" }
                    val sug = list.count { it.type == "建议" }
                    Text("统计：共 " + list.size + " 条 · Bug " + bug + " / 异常 " + ex + " / 建议 " + sug, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val filteredView = when (val v = feedbackView) {
                is LoadState.Ready -> LoadState.Ready(if (fFilter == "全部") v.value else v.value.filter { it.type == fFilter })
                else -> feedbackView
            }
            ReadOnlyRows(
                "我的反馈",
                filteredView,
                onRefreshFeedback,
                label = { t -> (t.title ?: t.id) + (t.status?.let { " · " + it } ?: "") },
                onItemClick = { t ->
                    onOpenFeedbackDetail(t.id)
                    detailDialogOpen = true
                }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onExportDiagnostics("feedback") }) { Text("导出诊断") }
                val safCtx = androidx.compose.ui.platform.LocalContext.current
                val safLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
                ) { pickedUri ->
                    if (pickedUri != null) {
                        when (val picked = dev.auralink.data.SafAttachment.read(safCtx, pickedUri)) {
                            is dev.auralink.data.SafAttachment.Result.Ok -> {
                                val tid = (feedbackDetail as? LoadState.Ready)?.value?.id
                                if (tid == null) {
                                    android.widget.Toast.makeText(safCtx, "请先打开一条反馈再选附件", android.widget.Toast.LENGTH_SHORT).show()
                                } else {
                                    onUploadAttachment(tid, picked.name, picked.size, picked.sha256)
                                }
                            }
                            is dev.auralink.data.SafAttachment.Result.Err -> android.widget.Toast.makeText(safCtx, (picked.code + " " + (picked.message ?: "")).trim(), android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
                Button(onClick = { safLauncher.launch(arrayOf("*/*")) }) { Text("附件上传") }
            }
            diagnosticsExportMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            feedbackAttachMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (detailDialogOpen) {
                FeedbackDetailDialog(feedbackDetail, { detailDialogOpen = false }, onAddComment)
            }
            Spacer(Modifier.height(8.dp))
            if (!composing) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { fType = "Bug"; composing = true }) { Text("Bug 上报") }
                    OutlinedButton(onClick = { fType = "异常"; composing = true }) { Text("异常上报") }
                    OutlinedButton(onClick = { fType = "建议"; composing = true }) { Text("需求建议") }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Bug", "异常", "建议").forEach { tp ->
                        OutlinedButton(onClick = { fType = tp }) { Text(if (fType == tp) "• " + tp else tp) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = fTitle, onValueChange = { fTitle = it }, label = { Text("标题") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = fDesc, onValueChange = { fDesc = it }, label = { Text("描述") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onSubmitFeedback(fType, fTitle, fDesc) }, enabled = !feedbackSubmitBusy) { Text(if (feedbackSubmitBusy) "提交中…" else "提交") }
                    TextButton(onClick = { composing = false }) { Text("取消") }
                }
            }
            feedbackMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }

        SectionCard("功能预设") {
            Text("当前档位：" + featurePreset.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FeaturePreset.entries.forEach { p ->
                    OutlinedButton(onClick = { onSetFeaturePreset(p) }) { Text(if (featurePreset == p) "• " + p.label else p.label) }
                }
            }
            Text("档位仅控制 App 侧功能卡可见性；宿主能力缺失的项仍会置灰并注明原因，不伪造可用。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (featurePreset == FeaturePreset.CUSTOM) {
                Spacer(Modifier.height(6.dp))
                FeatureCatalog.ITEMS.forEach { item ->
                    val capStatus = item.capability?.let { key -> meta.capabilities.firstOrNull { it.key == key }?.status }
                    val available = item.capability == null || capStatus == "ready"
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { onToggleFeature(item.id, !(item.id in featureCustom)) }, enabled = available) {
                            Text((if (item.id in featureCustom) "✓ " else "○ ") + item.label)
                        }
                        if (!available) Text("  （不可用：" + (capStatus ?: "能力缺失") + "）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        SectionCard("外观") {
            Text("主题", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    OutlinedButton(onClick = { onSetThemeMode(mode) }) { Text(mode.label) }
                }
            }
        }

        SectionCard("关于 / 自检") {
            val ctx = LocalContext.current
            val appVer = remember {
                runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "—"
            }
            Text("应用版本：" + appVer, style = MaterialTheme.typography.bodySmall)
            Text("宿主：" + meta.hostName + " · DSH " + meta.dshVersion, style = MaterialTheme.typography.bodySmall)
            Text("适配层 " + meta.adapterVersion + " · 契约 v" + meta.contractMajor + "." + meta.contractMinor, style = MaterialTheme.typography.bodySmall)
            Text("本地主机 " + hosts.size + " 个 · 待发队列 " + outboxPending + " 条", style = MaterialTheme.typography.bodySmall)
            Text(
                "本地存储：" + (localStorageBytes?.let { b -> String.format("%.1f MB", b / (1024.0 * 1024.0)) } ?: "采集中…"),
                style = MaterialTheme.typography.bodySmall
            )
            val clipboard = LocalClipboardManager.current
            val diag = buildString {
                appendLine("AuraLink " + appVer)
                appendLine("host=" + meta.hostId + " name=" + meta.hostName)
                appendLine("dsh=" + meta.dshVersion + " adapter=" + meta.adapterVersion + " contract=v" + meta.contractMajor + "." + meta.contractMinor)
                appendLine("capabilities=" + meta.capabilities.size)
                appendLine("hosts=" + hosts.size + " outbox=" + outboxPending)
                appendLine("storage=" + (localStorageBytes?.toString() ?: "—") + "B")
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { clipboard.setText(AnnotatedString(diag)) }) { Text("复制诊断信息") }
        }

        if ("park" in featVisible) SectionCard("外部应用") {
            ParkInline(
                state = parkState,
                busy = parkBusy,
                message = parkMessage,
                hasManifest = parkHasManifest,
                onInstall = onParkInstall,
                onOpen = onParkOpen,
                onUninstall = onParkUninstall,
                onRefresh = onParkRefresh,
                stage = parkStage,
                environmentReady = parkEnvReady,
                environmentProgress = parkEnvProgress,
                rootChoice = parkRootChoice,
                onChooseRoot = onChooseParkRoot
            )
        }

        SectionCard("DSH API（调试）") {
            var dshNs by remember { mutableStateOf("") }
            var dshMethod by remember { mutableStateOf("") }
            var dshArgs by remember { mutableStateOf("{}") }
            androidx.compose.material3.OutlinedTextField(value = dshNs, onValueChange = { dshNs = it }, label = { Text("namespace，如 sessions") }, modifier = Modifier.fillMaxWidth())
            androidx.compose.material3.OutlinedTextField(value = dshMethod, onValueChange = { dshMethod = it }, label = { Text("method，如 list") }, modifier = Modifier.fillMaxWidth())
            androidx.compose.material3.OutlinedTextField(value = dshArgs, onValueChange = { dshArgs = it }, label = { Text("args（JSON）") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onCallDshApi(dshNs, dshMethod, dshArgs) }) { Text("调用") }
                TextButton(onClick = { onLoadDshNamespaces() }) { Text("列出命名空间") }
            }
            when (val ns = dshNamespaces) {
                LoadState.Idle -> {}
                LoadState.Loading -> Text("读取中…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                is LoadState.Failed -> Text("不可用：" + ns.message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                is LoadState.Ready -> if (ns.value.isEmpty()) {
                    Text("清单为空（宿主未反射到 namespace）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(ns.value.joinToString("\n") { it.namespace + " → " + it.methods.joinToString(",") }.take(2000), style = MaterialTheme.typography.labelSmall)
                }
            }
            when (val v = dshApiResult) {
                LoadState.Idle -> Text("未调用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LoadState.Loading -> Text("调用中…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                is LoadState.Failed -> Text("不可用：" + v.message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                is LoadState.Ready -> Text((v.value ?: "null").take(2000), style = MaterialTheme.typography.labelSmall)
            }
            Text("需宿主加载本插件（ctx.remote 可用）或注入 dshApiProvider；未注入时返回 503 NO_PROVIDER（此处如实显示原因，不视为可用）。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if ("agents_projects" in featVisible) SectionCard("智能体 / 项目（只读）") {
            var agentDetailId by remember { mutableStateOf<String?>(null) }
            var projectDetailId by remember { mutableStateOf<String?>(null) }
            ReadOnlyRows("智能体", agentsView, onRefreshAgents, label = { agent ->
                (agent.name ?: agent.id) + (agent.status?.let { " · $it" } ?: "")
            }, onItemClick = { a -> onOpenAgentDetail(a.id); agentDetailId = a.id })
            Spacer(Modifier.height(10.dp))
            ReadOnlyRows("项目", projectsView, onRefreshProjects, label = { project ->
                (project.name ?: project.id) + (project.status?.let { " · $it" } ?: "")
            }, onItemClick = { p -> onOpenProjectDetail(p.id); projectDetailId = p.id })
            agentDetailId?.let {
                AlertDialog(
                    onDismissRequest = { agentDetailId = null },
                    confirmButton = { TextButton(onClick = { agentDetailId = null }) { Text("关闭") } },
                    title = { Text("智能体详情") },
                    text = {
                        when (agentDetail) {
                            LoadState.Idle, LoadState.Loading -> Text("加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            is LoadState.Failed -> Text(agentDetail.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            is LoadState.Ready -> {
                                val d = agentDetail.value
                                if (d == null) Text("未找到", style = MaterialTheme.typography.bodySmall) else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("名称：" + (d.name ?: d.id), style = MaterialTheme.typography.bodyMedium)
                                    Text("状态：" + (d.status ?: "—"), style = MaterialTheme.typography.bodySmall)
                                    Text("模型：" + (d.model ?: "—"), style = MaterialTheme.typography.bodySmall)
                                    Text("当前任务：" + (d.currentTaskId ?: "—"), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                )
            }
            projectDetailId?.let {
                AlertDialog(
                    onDismissRequest = { projectDetailId = null },
                    confirmButton = { TextButton(onClick = { projectDetailId = null }) { Text("关闭") } },
                    title = { Text("项目详情") },
                    text = {
                        when (projectDetail) {
                            LoadState.Idle, LoadState.Loading -> Text("加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            is LoadState.Failed -> Text(projectDetail.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            is LoadState.Ready -> {
                                val d = projectDetail.value
                                if (d == null) Text("未找到", style = MaterialTheme.typography.bodySmall) else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("名称：" + (d.name ?: d.id), style = MaterialTheme.typography.bodyMedium)
                                    Text("状态：" + (d.status ?: "—"), style = MaterialTheme.typography.bodySmall)
                                    Text("描述：" + (d.description ?: "—"), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                )
            }
        }

        if ("maintenance" in featVisible) SectionCard("服务状态（只读）") {
            MaintenanceRows(maintenanceView, onRefreshMaintenance)
        }

        if ("models" in featVisible) SectionCard("模型与用量") {
            when (val view = modelsView) {
                LoadState.Idle -> Text(
                    text = "进入「我的」时自动加载；能力未就绪会显示原因。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LoadState.Loading -> Text(
                    text = "加载中…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                is LoadState.Failed -> Text(
                    text = "不可用：${view.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )

                is LoadState.Ready -> {
                    val value = view.value
                    Text(
                        text = "线路 ${value.providers.size} 条 · 模型 ${value.models.size} 个" +
                            value.models.count { it.free == true }.let { if (it > 0) "（免费 $it）" else "" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    value.providers.take(5).forEach { provider ->
                        Text(
                            text = "· ${provider.name}" + (provider.status?.let { "（$it）" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    value.models.take(5).forEach { model ->
                        Text(
                            text = "模型 " + model.id + (model.name?.let { " · $it" } ?: "") +
                                (if (model.free == true) " · 免费" else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val usage = value.usage
                    if (usage != null) {
                        Text(
                            text = "用量 " + (usage.used?.toString() ?: "未提供") +
                                (usage.quota?.let { " / $it" } ?: "") +
                                (usage.unit?.let { " $it" } ?: "") +
                                (usage.period?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        SectionCard("依赖") {
            if (health.dependencies.isEmpty()) {
                Text(
                    text = "主机未返回依赖列表",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                health.dependencies.forEach { dependency ->
                    InfoRow(dependency.name, dependency.status)
                }
            }
        }

        SectionCard("能力表（${meta.capabilities.size}）") {
            if (meta.capabilities.isEmpty()) {
                Text(
                    text = "主机未返回能力表",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                meta.capabilities.forEach { capability ->
                    CapabilityRow(capability, depth = 0)
                }
            }
        }

        SectionCard("待发队列（$outboxPending）") {
            Text(
                text = "断网时未发出的写操作会排在这里，网络恢复后自动重放（复用幂等键）；被宿主拒绝的会提示你重新操作。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (outboxPending > 0) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onFlushOutbox,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("立即重放") }
            }
        }

        SectionCard("本地审计") {
            Text(
                text = "查看本机记录的操作审计（只读），支持按类型/时间筛选与导出文本；不产生任何写请求。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenAudit,
                modifier = Modifier.fillMaxWidth()
            ) { Text("查看审计日志") }
        }

        SectionCard("权限与隐私") {
            Text(
                text = "• 网络（INTERNET）：仅用于连接你填写的 DSH 宿主与 PR Agent 后端。\n" +
                    "• 设备 token：经 Android Keystore 的 AES-256-GCM 加密后保存在本机私有 SQLite，不写日志；系统备份已关闭（allowBackup=false）。\n" +
                    "• 未申请存储、通讯录、位置、悬浮窗等运行时权限；本地审计文本导出通过剪贴板，由你主动粘贴。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard("后端健康（PR Agent）") {
            Text(
                text = "查看 PR Agent 后端 /health 的总状态与四项检查（agent / config / memory / github）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val summary = when (backendHealth) {
                LoadState.Idle -> "尚未检查"
                LoadState.Loading -> "检查中…"
                is LoadState.Failed -> "最近检查失败"
                is LoadState.Ready -> "最近检查：${backendHealth.value.status}" +
                    (if (backendHealth.value.version.isNotBlank()) " · 版本 ${backendHealth.value.version}" else "")
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.labelSmall,
                color = when (backendHealth) {
                    is LoadState.Failed -> MaterialTheme.colorScheme.error
                    is LoadState.Ready -> statusColor(
                        when (backendHealth.value.status) {
                            "ok" -> "ready"
                            "degraded" -> "partial"
                            else -> "unavailable"
                        }
                    )
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenBackendHealth,
                modifier = Modifier.fillMaxWidth()
            ) { Text("打开后端健康") }
        }

        SectionCard("界面承载") {
            Text(
                text = "原生界面最省电、无认证风险；DSH 原生 Web 用内置浏览器加载，保留插件生态与官方页面。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrontMode.entries.forEach { mode ->
                    if (mode == frontMode) {
                        Button(onClick = {}, enabled = false) { Text(mode.label) }
                    } else {
                        OutlinedButton(onClick = { onSwitchFrontMode(mode) }) { Text(mode.label) }
                    }
                }
            }
            if (frontMode != FrontMode.NATIVE) {
                Text(
                    text = "提示：内置页面不注入 token，认证失败请用宿主新链接；页面空白时先切回原生界面。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }

        // Phase 4 扩展槽位：无注册模块时不占位（生产注册表为空）。
        ToolRowHost(
            slot = ToolSlot.ME_TOOLS,
            registry = registry,
            connection = connection,
            onOpenRoute = onOpenRoute
        )
        WorkbenchSlotHost(
            slot = WorkbenchSlot.ME_AFTER_TOOLS,
            registry = registry,
            connection = connection,
            onOpenRoute = onOpenRoute,
            persona = persona,
            emotion = emotion,
            memory = memory
        )

        Button(
            onClick = onEditConnection,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("更换主机 / 修改 token")
        }
        OutlinedButton(
            onClick = onDisconnect,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("断开并清除连接信息")
        }
    }
}

@Composable
private fun BackendCheckRow(check: BackendCheck) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = backendCheckLabel(check.name),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = check.status,
                style = MaterialTheme.typography.labelSmall,
                color = statusColor(
                    when (check.status) {
                        "ok" -> "ready"
                        "degraded" -> "partial"
                        else -> "unavailable"
                    }
                )
            )
        }
        val detail = listOfNotNull(check.reason, check.detail).joinToString(" · ")
        if (detail.isNotBlank()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun backendCheckLabel(name: String): String = when (name) {
    "agent" -> "Agent 服务"
    "config" -> "配置加载"
    "github" -> "GitHub 连通性"
    "memory" -> "记忆目录读写"
    else -> name
}

// ---------- 本地审计（v0.9，只读） ----------

private val AUDIT_KIND_LABELS = mapOf(
    "connect" to "连接成功",
    "connect_failed" to "连接失败",
    "events_gap" to "事件断档",
    "outbox_sent" to "待发已发送",
    "outbox_rejected" to "待发被拒绝",
    "health_recovered" to "健康恢复",
    "health_offline" to "主机离线"
)

private val AUDIT_WINDOWS = listOf(
    "全部" to null,
    "1 小时" to 60L * 60 * 1000,
    "24 小时" to 24L * 60 * 60 * 1000,
    "7 天" to 7L * 24 * 60 * 60 * 1000
)

@Composable
private fun AuditScreen(audit: LoadState<List<AuditEntry>>, onRetry: () -> Unit) {
    when (audit) {
        LoadState.Idle, LoadState.Loading -> CenteredStatus("加载本地审计…")
        is LoadState.Failed -> ErrorRetryView(audit.message, onRetry)
        is LoadState.Ready -> AuditList(audit.value)
    }
}

@Composable
private fun AuditList(entries: List<AuditEntry>) {
    val context = LocalContext.current
    var selectedKind by remember { mutableStateOf<String?>(null) }
    var selectedWindow by remember { mutableStateOf(0) }
    var exportText by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()
    val kinds = entries.map { it.kind }.distinct().sorted()
    val windowMillis = AUDIT_WINDOWS.getOrNull(selectedWindow)?.second
    val filtered = entries.filter { entry ->
        (selectedKind == null || entry.kind == selectedKind) &&
            (windowMillis == null || entry.at >= now - windowMillis)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "audit-filters") {
            SectionCard("筛选") {
                Text(
                    text = "类型",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChipButton("全部", selectedKind == null) { selectedKind = null }
                    kinds.forEach { kind ->
                        FilterChipButton(
                            label = AUDIT_KIND_LABELS[kind] ?: kind,
                            selected = selectedKind == kind
                        ) { selectedKind = kind }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "时间",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AUDIT_WINDOWS.forEachIndexed { index, window ->
                        FilterChipButton(window.first, selectedWindow == index) {
                            selectedWindow = index
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "显示 ${filtered.size} / 共 ${entries.size} 条",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = { exportText = buildAuditExport(filtered) },
                        enabled = filtered.isNotEmpty()
                    ) { Text("导出文本") }
                }
            }
        }
        if (entries.isEmpty()) {
            item(key = "audit-empty") {
                Text(
                    text = "还没有审计记录",
                    modifier = Modifier.padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (filtered.isEmpty()) {
            item(key = "audit-no-match") {
                Text(
                    text = "没有匹配的审计记录",
                    modifier = Modifier.padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            itemsIndexed(filtered) { _, entry ->
                AuditRow(entry)
            }
        }
    }

    val pendingExport = exportText
    if (pendingExport != null) {
        AlertDialog(
            onDismissRequest = { exportText = null },
            title = { Text("审计文本导出") },
            text = { Text(pendingExport, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("AuraLink audit", pendingExport))
                    Toast.makeText(context, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
                    exportText = null
                }) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = { exportText = null }) { Text("关闭") }
            }
        )
    }
}

@Composable
internal fun FilterChipButton(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        Button(onClick = onClick) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick) { Text(label) }
    }
}

@Composable
private fun AuditRow(entry: AuditEntry) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = AUDIT_KIND_LABELS[entry.kind] ?: entry.kind,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = formatTime(entry.at),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val meta = buildList {
            if (entry.traceId.isNotBlank()) add("trace ${entry.traceId}")
            if (entry.hostId.isNotBlank()) add("host ${entry.hostId}")
        }.joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (entry.detail.isNotBlank()) {
            Text(
                text = entry.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun buildAuditExport(entries: List<AuditEntry>): String {
    val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    return buildString {
        appendLine("AuraLink 本地审计导出")
        appendLine("导出时间：${format.format(Date())}")
        appendLine("条数：${entries.size}")
        entries.forEach { entry ->
            appendLine(
                "${format.format(Date(entry.at))} | ${entry.kind} | " +
                    "host=${entry.hostId} | trace=${entry.traceId.ifBlank { "-" }} | ${entry.detail}"
            )
        }
    }
}

// ---------- 通用组件 ----------

@Composable
private fun HostRow(host: HostProfile, isCurrent: Boolean, onSwitch: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(host.name, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = host.baseUrl,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val statusText = when (host.lastStatus) {
                HostProfile.STATUS_REACHABLE ->
                    "最近可达" + (host.lastSeenAt?.let { " · " + formatTime(it) } ?: "")

                HostProfile.STATUS_UNREACHABLE -> "最近不可达"
                else -> "未连接过"
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isCurrent) {
            Text(
                text = "当前",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            TextButton(onClick = onSwitch) { Text("切换") }
        }
    }
}

@Composable
internal fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
internal fun NoticeBanner(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Text(
            text = "• $text",
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
internal fun ErrorRetryView(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = message,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("重试")
        }
    }
}

@Composable
internal fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = label,
            modifier = Modifier.width(92.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value.ifBlank { "—" },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun CapabilityRow(capability: Capability, depth: Int) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 16).dp, top = 6.dp, bottom = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = CapabilityLabels.label(capability.key),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = if (capability.writable) "${capability.status} · 可写" else capability.status,
                style = MaterialTheme.typography.labelMedium,
                color = statusColor(capability.status)
            )
        }
        if (capability.reasons.isNotEmpty()) {
            Text(
                text = capability.reasons.joinToString("、"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        capability.subcapabilities.forEach { sub ->
            CapabilityRow(sub, depth + 1)
        }
    }
}

@Composable
internal fun statusColor(status: String) = when (status) {
    "ready" -> MaterialTheme.colorScheme.primary
    "partial" -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.error
}

@Composable
private fun UnreachableView(
    connection: Connection.Unreachable,
    onRetry: () -> Unit,
    onEditConnection: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "主机不可达",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(8.dp))
        if (connection.attempts.isEmpty()) {
            Text(
                text = connection.message,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(
                    Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "已尝试 ${connection.attempts.size} 条线路",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    connection.attempts.forEach { probe ->
                        Column {
                            Text(
                                text = probe.url,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = probe.reason.ifBlank { probe.status },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = connection.hostUrl,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onRetry,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("重试")
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onEditConnection,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("更换主机")
        }
    }
}

@Composable
internal fun CenteredStatus(message: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
            Spacer(Modifier.height(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal fun reasonSuffix(reasons: List<String>): String =
    if (reasons.isEmpty()) "" else "（${reasons.joinToString("、")}）"

internal fun formatTime(millis: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(millis))

/**
 * 写操作的目标主机 + 当前线路（SPEC-v0.11.1 FR-8）：确认框里必须能看清发给谁，
 * 多主机/多线路混用时不能只显示「确认」。
 */
internal fun writeTarget(connection: Connection?): String? {
    val connected = connection as? Connection.Connected ?: return null
    val line = connected.lineLabel.ifBlank { connected.lineKind }.ifBlank { "默认线路" }
    return "${connected.meta.hostName} · $line（${instanceBadge(connected.hostUrl)}）"
}

/** v0.11.3 外部应用卡片：状态 + 主按钮，与 ParkScreen 四态一致。 */
@Composable
internal fun ParkInline(
    state: ParkState,
    busy: Boolean,
    message: String?,
    hasManifest: Boolean,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
    onUninstall: () -> Unit,
    onRefresh: () -> Unit,
    stage: ParkBootstrapStage = ParkBootstrapStage.SHELL,
    environmentReady: Boolean = false,
    environmentProgress: Int = 0,
    rootChoice: ParkRootChoice = ParkRootChoice.DEFAULT,
    onChooseRoot: (ParkRootChoice) -> Unit = {}
) {
    Text(
        text = state.describe(),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold
    )
    if (!hasManifest) {
        Text(
            text = "未配置发布清单（assets/" + ParkApps.ASSET_NAME + "），无法下载安装",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    if (message != null) {
        Text(
            text = message,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    // v1.3 使用流程分段：装壳 → 自动下载环境 → 确认使用方式
    Text(
        text = (if (state is ParkState.Installed || state is ParkState.Installing) "✓ " else "○ ") + "1 安装壳（仅空壳）",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(
        text = (if (environmentReady) "✓ " else "○ ") + "2 自动下载环境" + (if (stage == ParkBootstrapStage.ENVIRONMENT && environmentProgress in 1..99) " " + environmentProgress + "%" else ""),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (stage == ParkBootstrapStage.ENVIRONMENT && !environmentReady && state is ParkState.Installed) {
        Text("环境未就绪：宿主未提供 environment 或下载失败，已显式降级", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
    }
    ParkRootChoice.entries.forEach { choice ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = rootChoice == choice, onClick = { onChooseRoot(choice) })
            Text(choice.label, style = MaterialTheme.typography.bodyMedium)
        }
    }
    Text(
        text = "二选一互斥：「原生」不含完整版内容，默认「原生」。",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    // 档位安装计划：原生不装附加包；完整版需发布清单，缺清单则如实不可用。
    val tierPlan = ParkTiers.plan(rootChoice, emptyList())
    Text(
        text = if (tierPlan.installable) {
            if (tierPlan.installs.isEmpty()) "该档不安装任何附加包（仅壳 + 环境）"
            else "将安装 " + tierPlan.installs.size + " 项附加包"
        } else {
            "该档暂不可用：" + tierPlan.unavailableReason
        },
        style = MaterialTheme.typography.labelSmall,
        color = if (tierPlan.installable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
    )
    Spacer(Modifier.height(8.dp))
    when (state) {
        is ParkState.Installed -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onOpen, enabled = !busy, modifier = Modifier.weight(1f)) { Text("打开") }
            OutlinedButton(onClick = onUninstall, enabled = !busy, modifier = Modifier.weight(1f)) { Text("卸载") }
        }

        is ParkState.Downloading, ParkState.Installing -> Button(
            onClick = {},
            enabled = false,
            modifier = Modifier.fillMaxWidth()
        ) { Text(state.describe()) }

        is ParkState.Error -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRefresh, enabled = !busy, modifier = Modifier.weight(1f)) { Text("重试") }
            if (hasManifest) {
                OutlinedButton(onClick = onInstall, enabled = !busy, modifier = Modifier.weight(1f)) { Text("安装") }
            }
        }

        ParkState.NotInstalled -> Button(
            onClick = onInstall,
            enabled = !busy && hasManifest,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (hasManifest) "安装" else "未配置清单") }
    }
}

/** v0.13 只读列表投影卡片：四态（懒加载/加载中/失败可重试/空）。 */
@Composable
private fun <T> ReadOnlyRows(
    title: String,
    view: LoadState<List<T>>,
    onRetry: () -> Unit,
    label: (T) -> String,
    onItemClick: ((T) -> Unit)? = null
) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    when (view) {
        LoadState.Idle -> Text("进入「我的」后加载", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LoadState.Loading -> Text("加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        is LoadState.Failed -> {
            Text(view.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRetry) { Text("重试") }
        }
        is LoadState.Ready -> {
            if (view.value.isEmpty()) {
                Text("无数据", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                view.value.forEach { item ->
                    val text = "· " + label(item)
                    if (onItemClick != null) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onItemClick(item) }
                        )
                    } else {
                        Text(text, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/** v0.17 反馈详情对话框：四态（加载中/失败/未找到/已加载）。 */
@Composable
private fun FeedbackDetailDialog(detail: LoadState<FeedbackDetail?>, onDismiss: () -> Unit, onAddComment: (String, String) -> Unit = { _, _ -> }) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        title = { Text("反馈详情") },
        text = {
            when (detail) {
                LoadState.Idle, LoadState.Loading -> Text(
                    "加载中…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                is LoadState.Failed -> Text(
                    detail.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                is LoadState.Ready -> {
                    val d = detail.value
                    if (d == null) {
                        Text("未找到该反馈", style = MaterialTheme.typography.bodySmall)
                    } else {
                        var comment by remember { mutableStateOf("") }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("标题：" + (d.title ?: d.id), style = MaterialTheme.typography.bodyMedium)
                            Text("类型：" + (d.type ?: "—"), style = MaterialTheme.typography.bodySmall)
                            Text("状态：" + (d.status ?: "—"), style = MaterialTheme.typography.bodySmall)
                            Text("严重度：" + (d.severity ?: "—"), style = MaterialTheme.typography.bodySmall)
                            Text("描述：" + (d.description ?: "—"), style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(value = comment, onValueChange = { comment = it }, label = { Text("补充评论") }, modifier = Modifier.fillMaxWidth())
                            Button(onClick = { onAddComment(d.id, comment) }, enabled = comment.isNotBlank()) { Text("发送评论") }
                        }
                    }
                }
            }
        }
    )
}

/** v0.13 只读运维投影：health + services + backups，四态。 */
@Composable
private fun MaintenanceRows(view: LoadState<MaintenanceInfo>, onRetry: () -> Unit) {
    when (view) {
        LoadState.Idle -> Text("进入「我的」后加载", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LoadState.Loading -> Text("加载中…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        is LoadState.Failed -> {
            Text(view.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRetry) { Text("重试") }
        }
        is LoadState.Ready -> {
            val info = view.value
            if (info.health == null && info.services.isEmpty() && info.backups == null) {
                Text("无数据", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                info.health?.let { Text("健康：" + it, style = MaterialTheme.typography.bodySmall) }
                info.services.forEach { svc ->
                    Text("· " + svc.name + (svc.status?.let { " · " + it } ?: "") + (svc.detail?.let { " · " + it } ?: ""), style = MaterialTheme.typography.bodySmall)
                }
                info.backups?.let { Text("备份：" + it + " 份", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
