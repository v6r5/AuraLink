package dev.auralink.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import dev.auralink.data.FrontMode
import dev.auralink.data.HostProfile
import dev.auralink.data.instanceBadge
import androidx.compose.ui.unit.dp
import dev.auralink.data.Capability
import dev.auralink.data.CapabilityLabels
import dev.auralink.data.InboxCategory
import dev.auralink.data.InboxItem
import dev.auralink.data.InboxPage
import dev.auralink.data.TaskBlock
import dev.auralink.data.TaskDetail
import dev.auralink.data.TaskPage
import dev.auralink.data.TaskSummary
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

@OptIn(ExperimentalMaterial3Api::class)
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
    onRequestDispatchConfirm: () -> Unit,
    onCancelDispatchConfirm: () -> Unit,
    onConfirmDispatch: () -> Unit,
    onDismissDispatchReceipt: () -> Unit,
    onRequestTaskAction: (String, String) -> Unit,
    onRequestApprovalDecision: (String, String, String, Int) -> Unit,
    onCancelWrite: () -> Unit,
    onConfirmWrite: () -> Unit,
    onDismissWrite: () -> Unit
) {
    val connection = state.connection
    val selectedTaskId = state.selectedTaskId

    Scaffold(
        floatingActionButton = {
            if (connection is Connection.Connected && selectedTaskId == null && state.tab == 1) {
                ExtendedFloatingActionButton(
                    onClick = onOpenDispatch,
                    icon = { Text("＋", style = MaterialTheme.typography.titleLarge) },
                    text = { Text("派活") }
                )
            }
        },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (selectedTaskId != null) {
                        TextButton(onClick = onCloseTask) { Text("返回") }
                    }
                },
                title = { Text(if (selectedTaskId != null) "任务详情" else "AuraLink") },
                actions = {
                    if (connection is Connection.Connected && selectedTaskId == null) {
                        TextButton(onClick = onRefresh) { Text("刷新") }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (connection) {
                is Connection.Connecting -> CenteredStatus("正在连接主机…")
                is Connection.Unreachable -> UnreachableView(connection, onRefresh, onEditConnection)
                is Connection.Connected -> {
                    if (selectedTaskId != null) {
                        TaskDetailView(
                            detail = state.taskDetail,
                            taskId = selectedTaskId,
                            onRetry = { onOpenTask(selectedTaskId) },
                            write = state.write,
                            chat = state.chat,
                            onRequestTaskAction = onRequestTaskAction,
                            onChatTextChange = onChatTextChange,
                            onSendChat = onSendChat
                        )
                    } else {
                        ConnectedContent(
                            state = state,
                            connection = connection,
                            onSwitchHost = onSwitchHost,
                            onSwitchFrontMode = onSwitchFrontMode,
                            onChatTextChange = onChatTextChange,
                            onSendChat = onSendChat,
                            onFlushOutbox = onFlushOutbox,
                            onSelectTab = onSelectTab,
                            onRetryInbox = onRetryInbox,
                            onRetryTasks = onRetryTasks,
                            onLoadMoreTasks = onLoadMoreTasks,
                            onOpenTask = onOpenTask,
                            onEditConnection = onEditConnection,
                            onDisconnect = onDisconnect
                        )
                    }
                }

                Connection.Idle -> CenteredStatus("未连接")
            }
        }
    }

    DispatchDialogs(
        dispatch = state.dispatch,
        onGoalChange = onDispatchGoalChange,
        onRequestConfirm = onRequestDispatchConfirm,
        onCancelConfirm = onCancelDispatchConfirm,
        onConfirm = onConfirmDispatch,
        onClose = onCloseDispatch,
        onDismissReceipt = onDismissDispatchReceipt
    )

    WriteDialogs(
        write = state.write,
        onCancel = onCancelWrite,
        onConfirm = onConfirmWrite,
        onDismiss = onDismissWrite
    )
}

@Composable
private fun ConnectedContent(
    state: UiState,
    connection: Connection.Connected,
    onSwitchHost: (String) -> Unit,
    onSwitchFrontMode: (FrontMode) -> Unit,
    onChatTextChange: (String) -> Unit,
    onSendChat: () -> Unit,
    onFlushOutbox: () -> Unit,
    onSelectTab: (Int) -> Unit,
    onRetryInbox: () -> Unit,
    onRetryTasks: () -> Unit,
    onLoadMoreTasks: () -> Unit,
    onOpenTask: (String) -> Unit,
    onEditConnection: () -> Unit,
    onDisconnect: () -> Unit
) {
    val meta = connection.meta
    val health = connection.health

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
        val unavailable = meta.capabilities.filter { it.status != "ready" }
        if (unavailable.isNotEmpty()) {
            add(
                "不可用能力：" + unavailable.joinToString("、") {
                    "${CapabilityLabels.label(it.key)}（${it.reasons.firstOrNull() ?: it.status}）"
                }
            )
        }
        val badDependencies = health.dependencies.filter { it.status != "ok" }
        if (badDependencies.isNotEmpty()) {
            add("依赖异常：" + badDependencies.joinToString("、") { "${it.name}（${it.status}）" })
        }
    }

    if (warnings.isNotEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.errorContainer
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                warnings.forEach { warning ->
                    Text(
                        text = "• $warning",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }

    TabRow(selectedTabIndex = state.tab) {
        listOf("收件箱", "任务", "我的").forEachIndexed { index, title ->
            Tab(
                selected = state.tab == index,
                onClick = { onSelectTab(index) },
                text = { Text(title) }
            )
        }
    }

    when (state.tab) {
        0 -> InboxTab(state.inbox, onRetryInbox, onOpenTask)
        1 -> TasksTab(state, onRetryTasks, onLoadMoreTasks, onOpenTask)
        else -> MineTab(
            connection = connection,
            hosts = state.hosts,
            frontMode = state.frontMode,
            outboxPending = state.outboxPending,
            onFlushOutbox = onFlushOutbox,
            onSwitchHost = onSwitchHost,
            onSwitchFrontMode = onSwitchFrontMode,
            onEditConnection = onEditConnection,
            onDisconnect = onDisconnect
        )
    }
}

// ---------- 收件箱 ----------

@Composable
private fun InboxTab(
    inbox: LoadState<InboxPage>,
    onRetry: () -> Unit,
    onOpenTask: (String) -> Unit
) {
    when (inbox) {
        LoadState.Idle, LoadState.Loading -> CenteredStatus("加载收件箱…")
        is LoadState.Failed -> ErrorRetryView(inbox.message, onRetry)
        is LoadState.Ready -> {
            val page = inbox.value
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (page.availability.status != "ready") {
                    item {
                        NoticeBanner("收件箱状态：${page.availability.status}${reasonSuffix(page.availability.reasons)}")
                    }
                }
                if (page.categories.isEmpty()) {
                    item {
                        SectionCard("条目（${page.items.size}）") {
                            if (page.items.isEmpty()) {
                                Text(
                                    text = if (page.availability.status == "ready") "没有条目" else "没有可显示的条目（状态：${page.availability.status}）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                page.items.forEach { item -> InboxItemRow(item, onOpenTask) }
                            }
                        }
                    }
                } else {
                    page.categories.forEach { category ->
                        item(key = "category-${category.key}") {
                            InboxCategoryCard(category, onOpenTask)
                        }
                    }
                }
            }
        }
    }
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
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenTask: (String) -> Unit
) {
    when (val tasks = state.tasks) {
        LoadState.Idle, LoadState.Loading -> CenteredStatus("加载任务…")
        is LoadState.Failed -> ErrorRetryView(tasks.message, onRetry)
        is LoadState.Ready -> {
            val page: TaskPage = tasks.value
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
                if (page.items.isEmpty()) {
                    item {
                        Text(
                            text = if (page.availability.status == "ready") "没有任务" else "没有可显示的任务（状态：${page.availability.status}）",
                            modifier = Modifier.padding(vertical = 24.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(page.items, key = { it.id.ifBlank { it.title + it.status } }) { task ->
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
    onSendChat: () -> Unit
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

private val TERMINAL_TASK_STATUSES = setOf(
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
    frontMode: FrontMode,
    outboxPending: Int,
    onFlushOutbox: () -> Unit,
    onSwitchHost: (String) -> Unit,
    onSwitchFrontMode: (FrontMode) -> Unit,
    onEditConnection: () -> Unit,
    onDisconnect: () -> Unit
) {
    val meta = connection.meta
    val health = connection.health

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
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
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
private fun NoticeBanner(text: String) {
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
private fun ErrorRetryView(message: String, onRetry: () -> Unit) {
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
private fun InfoRow(label: String, value: String) {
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
private fun statusColor(status: String) = when (status) {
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
        Text(
            text = connection.message,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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
private fun CenteredStatus(message: String) {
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

private fun reasonSuffix(reasons: List<String>): String =
    if (reasons.isEmpty()) "" else "（${reasons.joinToString("、")}）"

private fun formatTime(millis: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(millis))
