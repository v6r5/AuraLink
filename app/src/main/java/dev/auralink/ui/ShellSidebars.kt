package dev.auralink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.auralink.data.EventLabels
import dev.auralink.data.FrontMode
import dev.auralink.data.HostProfile
import dev.auralink.data.instanceBadge
import dev.auralink.ui.shell.Availability
import dev.auralink.ui.shell.CoreTab
import dev.auralink.ui.shell.FeatureRegistry
import dev.auralink.ui.shell.Route
import dev.auralink.ui.shell.SidebarSlot
import dev.auralink.ui.shell.TaskFilters

/** 侧栏视图筛选：收件箱分类（value=null 表示全部）。 */
private val INBOX_FILTERS: List<Pair<String?, String>> = listOf(
    null to "全部",
    "approval" to "待审批",
    "gate" to "等你看",
    "blocked" to "阻塞",
    "failed" to "失败",
    "pending" to "待定"
)

internal fun capabilityStatusMap(connection: Connection.Connected?): Map<String, String> =
    connection?.meta?.capabilities?.associate { it.key to it.status } ?: emptyMap()

/** 筛选行状态：count 仅来自 ready 数据的真实条目；reason 非空时置灰并显示原因码。 */
private data class FilterUiState(val count: Int? = null, val reason: String? = null)

private fun inboxFilterState(state: UiState, filter: String?): FilterUiState {
    if (filter == null) {
        val inbox = state.inbox
        return if (inbox is LoadState.Ready && inbox.value.availability.status == "ready") {
            FilterUiState(count = inbox.value.items.size)
        } else {
            FilterUiState()
        }
    }
    if (filter == "approval") {
        return when (val approvals = state.approvals) {
            LoadState.Idle, LoadState.Loading -> FilterUiState(reason = "加载中")
            is LoadState.Failed -> FilterUiState(reason = "读取失败")
            is LoadState.Ready -> {
                val page = approvals.value
                if (page.availability.status != "ready") {
                    FilterUiState(reason = page.availability.reasons.firstOrNull() ?: page.availability.status)
                } else {
                    FilterUiState(count = page.items.size)
                }
            }
        }
    }
    return when (val inbox = state.inbox) {
        LoadState.Idle, LoadState.Loading -> FilterUiState(reason = "加载中")
        is LoadState.Failed -> FilterUiState(reason = "读取失败")
        is LoadState.Ready -> {
            val page = inbox.value
            val category = page.categories.firstOrNull { it.key == filter }
            if (category != null) {
                if (category.availability.status != "ready") {
                    FilterUiState(reason = category.availability.reasons.firstOrNull() ?: category.availability.status)
                } else {
                    FilterUiState(count = category.items?.size)
                }
            } else if (page.availability.status != "ready") {
                FilterUiState(reason = page.availability.reasons.firstOrNull() ?: page.availability.status)
            } else {
                FilterUiState(count = page.items.count { it.category == filter })
            }
        }
    }
}

private fun taskFilterState(state: UiState, filter: String?): FilterUiState {
    if (filter == null) {
        val tasks = state.tasks
        return if (tasks is LoadState.Ready && tasks.value.availability.status == "ready") {
            FilterUiState(count = tasks.value.items.size)
        } else {
            FilterUiState()
        }
    }
    return when (val tasks = state.tasks) {
        LoadState.Idle, LoadState.Loading -> FilterUiState(reason = "加载中")
        is LoadState.Failed -> FilterUiState(reason = "读取失败")
        is LoadState.Ready -> {
            val page = tasks.value
            if (page.availability.status != "ready") {
                FilterUiState(reason = page.availability.reasons.firstOrNull() ?: page.availability.status)
            } else {
                FilterUiState(count = page.items.count { TaskFilters.matches(it.status, filter) })
            }
        }
    }
}

/** 底栏/状态角标用：仅当审批队列已就绪且 availability ready 时返回真实待审批数。 */
internal fun readyApprovalCount(state: UiState): Int? {
    val approvals = state.approvals as? LoadState.Ready ?: return null
    return if (approvals.value.availability.status == "ready") approvals.value.items.size else null
}

/** 底栏/状态角标用：仅当任务列表已就绪且 availability ready 时返回真实运行中任务数。 */
internal fun readyRunningTaskCount(state: UiState): Int? {
    val tasks = state.tasks as? LoadState.Ready ?: return null
    if (tasks.value.availability.status != "ready") return null
    return tasks.value.items.count { TaskFilters.matches(it.status, "running") }
}

/** 左侧栏｜导航与筛选（Where to go）。宽屏常驻，窄屏作为模态抽屉内容。 */
@Composable
internal fun LeftSidebarContent(
    state: UiState,
    connection: Connection.Connected?,
    hosts: List<HostProfile>,
    registry: FeatureRegistry,
    collapsed: Boolean,
    onSwitchHost: (String) -> Unit,
    onOpenDispatch: () -> Unit,
    onRefresh: () -> Unit,
    onOpenRoute: (Route) -> Unit,
    onCollapse: () -> Unit,
    onDismiss: () -> Unit
) {
    if (collapsed) {
        LeftCollapsedRail(
            state = state,
            connection = connection,
            registry = registry,
            onOpenRoute = { route ->
                onOpenRoute(route)
                onDismiss()
            },
            onCollapse = onCollapse
        )
        return
    }
    val route = state.route
    val statuses = capabilityStatusMap(connection)
    val extensionEntries = registry.sidebarEntries(
        slot = SidebarSlot.LEFT_NAV,
        capabilityStatus = statuses,
        writeScope = connection != null
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SidebarHeader(title = "导航", actionLabel = "收起", onAction = onCollapse)

        SectionCard("当前主机") {
            if (connection == null) {
                Text(
                    text = "未连接主机",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = connection.meta.hostName,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = instanceBadge(connection.hostUrl),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = connection.hostUrl,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (connection.lineId.isNotBlank()) {
                    Text(
                        text = "线路：" + connection.lineLabel.ifBlank { kindLabel(connection.lineKind) },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val statusText = when {
                    connection.offline -> "离线"
                    connection.health.status != "ok" -> "降级（${connection.health.status}）"
                    else -> "在线"
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (connection.offline) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
                // 已保存主机列表：只显示可切换的其它主机（当前主机已在上面展示）。
                hosts.filter { it.baseUrl != connection.hostUrl }.forEach { profile ->
                    Spacer(Modifier.height(2.dp))
                    SidebarRow(
                        label = "切换到 ${profile.name.ifBlank { profile.baseUrl }}",
                        onClick = {
                            onSwitchHost(profile.id)
                            onDismiss()
                        }
                    )
                }
            }
        }

        SectionCard("快捷操作") {
            Button(
                onClick = {
                    onOpenDispatch()
                    onDismiss()
                },
                enabled = connection != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) { Text("派活") }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = onRefresh,
                enabled = connection != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) { Text("刷新当前页") }
        }

        SectionCard("视图筛选") {
            Text(
                text = "收件箱",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            INBOX_FILTERS.forEach { (value, label) ->
                val filterState = inboxFilterState(state, value)
                SidebarRow(
                    label = label,
                    hint = filterState.reason ?: filterState.count?.toString(),
                    enabled = filterState.reason == null,
                    selected = route is Route.Inbox && route.filter == value,
                    onClick = {
                        onOpenRoute(Route.Inbox(value))
                        onDismiss()
                    }
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "任务",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TaskFilters.options.forEach { (value, label) ->
                val filterState = taskFilterState(state, value)
                SidebarRow(
                    label = label,
                    hint = filterState.reason ?: filterState.count?.toString(),
                    enabled = filterState.reason == null,
                    selected = route is Route.Tasks && route.status == value,
                    onClick = {
                        onOpenRoute(Route.Tasks(value))
                        onDismiss()
                    }
                )
            }
        }

        SectionCard("工具") {
            SidebarRow(
                label = "本地审计",
                selected = route is Route.Audit,
                onClick = {
                    onOpenRoute(Route.Audit)
                    onDismiss()
                }
            )
            SidebarRow(
                label = "后端健康",
                selected = route is Route.BackendHealth,
                onClick = {
                    onOpenRoute(Route.BackendHealth)
                    onDismiss()
                }
            )
        }

        SectionCard("扩展") {
            if (extensionEntries.isEmpty()) {
                Text(
                    text = "暂无扩展",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                // 同一模块有多个入口时（如宠物域的小屋/世界/…/设置）聚成一组并显示模块名；
                // 单个入口保持原来的平铺样式。
                extensionEntries.groupBy { it.module.id }.values.forEach { group ->
                    val module = group.first().module
                    if (group.size > 1) {
                        Text(
                            text = module.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                        )
                    }
                    group.forEach { registered ->
                        val unavailable = registered.availability as? Availability.Unavailable
                        val extension = route as? Route.Extension
                        val selected = extension?.moduleId == registered.module.id &&
                            (registered.entry.subPath.isEmpty() ||
                                extension.subPath == registered.entry.subPath)
                        SidebarRow(
                            label = registered.entry.label,
                            hint = unavailable?.reason,
                            enabled = unavailable == null,
                            selected = selected,
                            onClick = {
                                onOpenRoute(
                                    Route.Extension(registered.module.id, registered.entry.subPath)
                                )
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun LeftCollapsedRail(
    state: UiState,
    connection: Connection.Connected?,
    registry: FeatureRegistry,
    onOpenRoute: (Route) -> Unit,
    onCollapse: () -> Unit
) {
    val route = state.route
    val extensionEntries = registry.sidebarEntries(
        slot = SidebarSlot.LEFT_NAV,
        capabilityStatus = capabilityStatusMap(connection),
        writeScope = connection != null
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        RailButton(label = "☰", selected = false, onClick = onCollapse)
        Text(
            text = connection?.let { instanceBadge(it.hostUrl) } ?: "未连",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        RailButton(
            label = CoreTab.INBOX.iconGlyph,
            selected = route.coreTab == CoreTab.INBOX,
            onClick = { onOpenRoute(Route.Inbox()) }
        )
        RailButton(
            label = CoreTab.TASKS.iconGlyph,
            selected = route.coreTab == CoreTab.TASKS,
            onClick = { onOpenRoute(Route.Tasks()) }
        )
        RailButton(
            label = CoreTab.ME.iconGlyph,
            selected = route.coreTab == CoreTab.ME,
            onClick = { onOpenRoute(Route.Me) }
        )
        Spacer(Modifier.height(4.dp))
        RailButton(
            label = "审",
            selected = route is Route.Audit,
            onClick = { onOpenRoute(Route.Audit) }
        )
        RailButton(
            label = "健",
            selected = route is Route.BackendHealth,
            onClick = { onOpenRoute(Route.BackendHealth) }
        )
        extensionEntries.distinctBy { it.module.id }.forEach { registered ->
            RailButton(
                label = registered.module.icon ?: registered.module.title.take(1),
                selected = (route as? Route.Extension)?.moduleId == registered.module.id,
                enabled = registered.availability is Availability.Available,
                onClick = {
                    onOpenRoute(
                        Route.Extension(
                            registered.module.id,
                            registered.module.route.defaultSubPath ?: ""
                        )
                    )
                }
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** 右侧栏｜状态与上下文（What's happening）。只读 + 快捷入口，不承载长表单。 */
@Composable
internal fun RightSidebarContent(
    state: UiState,
    connection: Connection.Connected?,
    registry: FeatureRegistry,
    collapsed: Boolean,
    onRefresh: () -> Unit,
    onOpenRoute: (Route) -> Unit,
    onFlushOutbox: () -> Unit,
    onSwitchFrontMode: (FrontMode) -> Unit,
    onRequestTaskAction: (String, String) -> Unit,
    onBack: () -> Unit,
    onCollapse: () -> Unit,
    onDismiss: () -> Unit
) {
    if (collapsed) {
        RightCollapsedRail(
            state = state,
            connection = connection,
            onOpenRoute = { route ->
                onOpenRoute(route)
                onDismiss()
            },
            onCollapse = onCollapse
        )
        return
    }
    val route = state.route
    val statuses = capabilityStatusMap(connection)
    val rightBlocks = registry.sidebarEntries(
        slot = SidebarSlot.RIGHT_BLOCK,
        capabilityStatus = statuses,
        writeScope = connection != null
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SidebarHeader(title = "状态", actionLabel = "收起", onAction = onCollapse)

        SectionCard("主机状态") {
            if (connection == null) {
                Text(
                    text = "未连接主机",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                InfoRow("连接", if (connection.offline) "离线" else "在线")
                InfoRow("健康", connection.health.status)
                InfoRow("最近检查", formatTime(connection.checkedAt))
                if (connection.offline) {
                    Text(
                        text = "连续 ${connection.probeFailures} 次探活失败，页面数据可能已过期",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) { Text("刷新") }
            }
        }

        SectionCard("待办与队列") {
            val approvals = state.approvals
            val approvalsText = when (approvals) {
                LoadState.Idle, LoadState.Loading -> "加载中…"
                is LoadState.Failed -> "读取失败"
                is LoadState.Ready -> {
                    if (approvals.value.availability.status != "ready") {
                        "不可用（${approvals.value.availability.status}）"
                    } else {
                        "${approvals.value.items.size} 项"
                    }
                }
            }
            SidebarRow(
                label = "待审批",
                hint = approvalsText,
                onClick = {
                    onOpenRoute(Route.Inbox("approval"))
                    onDismiss()
                }
            )
            SidebarRow(
                label = "待发队列",
                hint = "${state.outboxPending} 条",
                onClick = {
                    if (state.outboxPending > 0) onFlushOutbox() else onOpenRoute(Route.Me)
                    onDismiss()
                }
            )
            if (state.events.gap) {
                Spacer(Modifier.height(4.dp))
                NoticeBanner("事件流游标断档，已触发全量重取")
            }
        }

        if (route is Route.TaskDetail) {
            val detail = (state.taskDetail as? LoadState.Ready)?.value
            val summary = (state.tasks as? LoadState.Ready)?.value?.items
                ?.firstOrNull { it.id == route.taskId }
            val status = detail?.status ?: summary?.status ?: "—"
            val terminal = detail == null || status in TERMINAL_TASK_STATUSES || state.write.submitting
            SectionCard("当前任务") {
                InfoRow("任务", route.taskId)
                InfoRow("状态", status)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(
                        onClick = { onRequestTaskAction(route.taskId, "pause") },
                        enabled = !terminal && status != "paused"
                    ) { Text("暂停") }
                    TextButton(
                        onClick = { onRequestTaskAction(route.taskId, "resume") },
                        enabled = !terminal && status == "paused"
                    ) { Text("继续") }
                    TextButton(
                        onClick = { onRequestTaskAction(route.taskId, "stop") },
                        enabled = !terminal,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) { Text("停止") }
                }
                SidebarRow(
                    label = "返回任务列表",
                    onClick = {
                        onBack()
                        onDismiss()
                    }
                )
            }
        }

        SectionCard("最近活动") {
            val recent = state.events.recent.take(5)
            if (recent.isEmpty()) {
                Text(
                    text = "暂无活动",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                recent.forEach { event ->
                    Text(
                        text = buildList {
                            add(EventLabels.label(event.type))
                            event.taskId?.let { add(it) }
                            event.status?.let { add("状态 $it") }
                            add(event.at)
                        }.joinToString(" · "),
                        modifier = Modifier.padding(vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        SectionCard("快捷运维") {
            SidebarRow(
                label = "本地审计",
                selected = route is Route.Audit,
                onClick = {
                    onOpenRoute(Route.Audit)
                    onDismiss()
                }
            )
            SidebarRow(
                label = "后端健康",
                selected = route is Route.BackendHealth,
                onClick = {
                    onOpenRoute(Route.BackendHealth)
                    onDismiss()
                }
            )
            val targetMode = if (state.frontMode == FrontMode.NATIVE) FrontMode.HOST_WEB else FrontMode.NATIVE
            SidebarRow(
                label = "切到${targetMode.label}",
                onClick = {
                    onSwitchFrontMode(targetMode)
                    onDismiss()
                }
            )
        }

        SectionCard("扩展") {
            if (rightBlocks.isEmpty()) {
                Text(
                    text = "暂无扩展",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                rightBlocks.forEach { registered ->
                    when (registered.module.id) {
                        AppFeatures.PET_MODULE_ID -> PetStatusSummary(
                            persona = state.persona,
                            emotion = state.emotion,
                            availability = registered.availability,
                            onOpenRoute = onOpenRoute,
                            onDismiss = onDismiss
                        )

                        AppFeatures.MEMORY_MODULE_ID -> MemoryStatusSummary(
                            memory = state.memory,
                            availability = registered.availability,
                            onOpenRoute = onOpenRoute,
                            onDismiss = onDismiss
                        )

                        else -> {
                            val unavailable = registered.availability as? Availability.Unavailable
                            SidebarRow(
                                label = registered.entry.label,
                                hint = unavailable?.reason,
                                enabled = unavailable == null,
                                onClick = {
                                    onOpenRoute(
                                        Route.Extension(registered.module.id, registered.entry.subPath)
                                    )
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun RightCollapsedRail(
    state: UiState,
    connection: Connection.Connected?,
    onOpenRoute: (Route) -> Unit,
    onCollapse: () -> Unit
) {
    val pendingApprovals = readyApprovalCount(state) ?: 0
    val runningTasks = readyRunningTaskCount(state) ?: 0
    val offline = connection?.offline == true
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        RailButton(label = "‹", selected = false, onClick = onCollapse)
        Text(
            text = "●",
            color = if (offline || connection == null) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            }
        )
        if (offline) {
            Text(
                text = "离线",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (pendingApprovals > 0) {
            Text(
                text = "待$pendingApprovals",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        if (runningTasks > 0) {
            Text(
                text = "行$runningTasks",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.outboxPending > 0) {
            Text(
                text = "发${state.outboxPending}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RailButton(
            label = CoreTab.INBOX.iconGlyph,
            selected = state.route is Route.Inbox,
            onClick = { onOpenRoute(Route.Inbox()) }
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SidebarHeader(title: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        TextButton(onClick = onAction) { Text(actionLabel) }
    }
}

@Composable
internal fun SidebarRow(
    label: String,
    hint: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val container = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(MaterialTheme.shapes.small)
            .background(container)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!hint.isNullOrBlank()) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RailButton(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(MaterialTheme.shapes.small)
            .background(container)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                selected -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            }
        )
    }
}
