package dev.auralink.ui.zhiyao

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.auralink.data.ApprovalPage
import dev.auralink.data.ProjectInfo
import dev.auralink.data.TaskPage
import dev.auralink.ui.LoadState
import dev.auralink.zhiyao.ZhiyaoCompanion
import dev.auralink.zhiyao.ZhiyaoConversationService
import dev.auralink.zhiyao.ZhiyaoMemory
import dev.auralink.zhiyao.ZhiyaoMemoryCategory
import dev.auralink.zhiyao.ZhiyaoMemoryStatus
import dev.auralink.zhiyao.ZhiyaoMessage
import dev.auralink.zhiyao.ZhiyaoRelationEvent
import dev.auralink.zhiyao.ZhiyaoRelationState
import dev.auralink.zhiyao.ZhiyaoStarMap
import dev.auralink.zhiyao.ZhiyaoStarMapComposer
import dev.auralink.zhiyao.ZhiyaoStarNode
import dev.auralink.zhiyao.ZhiyaoStarProjectFilter
import dev.auralink.zhiyao.ZhiyaoStore
import dev.auralink.zhiyao.ZhiyaoTodayApproval
import dev.auralink.zhiyao.ZhiyaoTodayBrief
import dev.auralink.zhiyao.ZhiyaoTodayBriefComposer
import dev.auralink.zhiyao.ZhiyaoTodaySection
import dev.auralink.zhiyao.ZhiyaoTodayTask
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * 知遥 M1 最小闭环：本地对话、记忆候选/确认/编辑/删除、2D 记忆识海。
 * 不伪造模型能力：标题明确标注本地模式；模型流式对话列为后续项。
 */
@Composable
fun ZhiyaoScreen(
    tasks: LoadState<TaskPage> = LoadState.Idle,
    approvals: LoadState<ApprovalPage> = LoadState.Idle,
    projects: LoadState<List<ProjectInfo>> = LoadState.Idle
) {
    val context = LocalContext.current
    val repository = remember { ZhiyaoStore(context) }
    val service = remember(repository) { ZhiyaoConversationService(repository) }
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf(0) }
    var messages by remember { mutableStateOf<List<ZhiyaoMessage>>(emptyList()) }
    var memories by remember { mutableStateOf<List<ZhiyaoMemory>>(emptyList()) }
    var relation by remember { mutableStateOf<ZhiyaoRelationState?>(null) }
    var relationEvents by remember { mutableStateOf<List<ZhiyaoRelationEvent>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<ZhiyaoMemoryStatus?>(null) }
    var projectQuery by remember { mutableStateOf("") }
    var projectStatus by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ZhiyaoMemory?>(null) }
    var deleting by remember { mutableStateOf<ZhiyaoMemory?>(null) }
    val listState = rememberLazyListState()

    suspend fun reload() {
        messages = repository.messages()
        memories = repository.memories()
        relation = repository.relation()
        relationEvents = repository.relationEvents()
    }

    LaunchedEffect(Unit) { reload() }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex)
    }

    val visible = memories.filter { memory ->
        memory.status != ZhiyaoMemoryStatus.DELETED &&
            (filter == null || memory.status == filter) &&
            (query.isBlank() || memory.content.contains(query, ignoreCase = true))
    }

    val todayBrief = relation?.let { current ->
        ZhiyaoTodayBriefComposer.compose(
            hourOfDay = LocalTime.now().hour,
            memories = memories,
            relation = current,
            events = relationEvents,
            tasks = todayTasksSection(tasks),
            approvals = todayApprovalsSection(approvals)
        )
    }

    var starStatus by remember { mutableStateOf<String?>(null) }
    var starProject by remember { mutableStateOf<ZhiyaoStarProjectFilter>(ZhiyaoStarProjectFilter.All) }
    var starQuery by remember { mutableStateOf("") }
    val starMap = remember(tasks, starStatus, starProject, starQuery) {
        zhiyaoStarMapOf(tasks, starStatus, starProject, starQuery)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("知遥", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "独立 AI 伴侣 · M1 本地模式（未接模型）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AssistChip(onClick = { tab = 1 }, label = { Text("${memories.count { it.status != ZhiyaoMemoryStatus.DELETED }} 条记忆") })
        }
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("对话") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("记忆") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("识海") })
            Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("今日") })
            Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text("星图") })
            Tab(selected = tab == 5, onClick = { tab = 5 }, text = { Text("项目") })
        }

        when (tab) {
            0 -> ChatTab(
                messages = messages,
                input = input,
                busy = busy,
                listState = listState,
                onInput = { input = it },
                onSend = {
                    val text = input.trim()
                    if (text.isNotEmpty() && !busy) {
                        input = ""
                        busy = true
                        scope.launch {
                            try {
                                service.send(text)
                                reload()
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            )

            1 -> MemoryTab(
                memories = visible,
                query = query,
                filter = filter,
                onQuery = { query = it },
                onFilter = { filter = it },
                onConfirm = { memory ->
                    scope.launch {
                        repository.confirmMemory(memory.id)
                        reload()
                    }
                },
                onReject = { memory ->
                    scope.launch {
                        repository.rejectMemory(memory.id)
                        reload()
                    }
                },
                onEdit = { editing = it },
                onDelete = { deleting = it }
            )

            2 -> SeaTab(memories = visible, query = query, onQuery = { query = it })

            3 -> TodayTab(brief = todayBrief, onOpenMemory = { tab = 1 })

            4 -> StarMapTab(
                map = starMap,
                status = starStatus,
                project = starProject,
                query = starQuery,
                onStatus = { starStatus = it },
                onProject = { starProject = it },
                onQuery = { starQuery = it }
        )

        5 -> ProjectsTab(
                projects = zhiyaoProjectsOf(projects, projectStatus, projectQuery),
                status = projectStatus,
                query = projectQuery,
                onStatus = { projectStatus = it },
                onQuery = { projectQuery = it }
            )
        }
    }

    editing?.let { memory ->
        EditMemoryDialog(
            memory = memory,
            onDismiss = { editing = null },
            onSave = { text ->
                scope.launch {
                    repository.updateMemory(memory.id, text)
                    editing = null
                    reload()
                }
            }
        )
    }

    deleting?.let { memory ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除这条记忆？") },
            text = { Text("「${memory.content}」会从知遥的长期记忆中移除；宿主侧数据不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        repository.deleteMemory(memory.id)
                        deleting = null
                        reload()
                    }
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun ChatTab(
    messages: List<ZhiyaoMessage>,
    input: String,
    busy: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onInput: (String) -> Unit,
    onSend: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (messages.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    "先打个招呼，或者说「记住……」让我生成一条候选记忆。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    val user = message.role == "user"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (user) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            color = if (user) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .width(280.dp)
                                // 气泡此前不进无障碍树，读屏与自动化都取不到对话内容（Z-07）。
                                .semantics {
                                    contentDescription = (if (user) "我：" else "知遥：") + message.content
                                }
                        ) {
                            Text(
                                message.content,
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
        Text(
            "本地陪伴回复，不调用模型；需要模型回答时会明确说明。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = onInput,
                modifier = Modifier.weight(1f),
                placeholder = { Text("和知遥说点什么……") },
                maxLines = 3
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = onSend, enabled = !busy && input.isNotBlank()) { Text(if (busy) "…" else "发送") }
        }
    }
}

@Composable
private fun MemoryTab(
    memories: List<ZhiyaoMemory>,
    query: String,
    filter: ZhiyaoMemoryStatus?,
    onQuery: (String) -> Unit,
    onFilter: (ZhiyaoMemoryStatus?) -> Unit,
    onConfirm: (ZhiyaoMemory) -> Unit,
    onReject: (ZhiyaoMemory) -> Unit,
    onEdit: (ZhiyaoMemory) -> Unit,
    onDelete: (ZhiyaoMemory) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            placeholder = { Text("搜索记忆内容") },
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterButton("全部", filter == null) { onFilter(null) }
            FilterButton("候选", filter == ZhiyaoMemoryStatus.CANDIDATE) { onFilter(ZhiyaoMemoryStatus.CANDIDATE) }
            FilterButton("已确认", filter == ZhiyaoMemoryStatus.CONFIRMED) { onFilter(ZhiyaoMemoryStatus.CONFIRMED) }
        }
        if (memories.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("没有匹配的记忆", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(memories, key = { it.id }) { memory ->
                    MemoryCard(memory, onConfirm, onReject, onEdit, onDelete)
                }
            }
        }
    }
}

@Composable
private fun MemoryCard(
    memory: ZhiyaoMemory,
    onConfirm: (ZhiyaoMemory) -> Unit,
    onReject: (ZhiyaoMemory) -> Unit,
    onEdit: (ZhiyaoMemory) -> Unit,
    onDelete: (ZhiyaoMemory) -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(memory.category.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(statusLabel(memory.status), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text("置信度 ${(memory.confidence * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
            Text(memory.content, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Text("来源：${memory.sourceType}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (memory.status) {
                    ZhiyaoMemoryStatus.CANDIDATE -> {
                        Button(onClick = { onConfirm(memory) }) { Text("确认") }
                        OutlinedButton(onClick = { onReject(memory) }) { Text("拒绝") }
                    }
                    ZhiyaoMemoryStatus.CONFIRMED -> {
                        OutlinedButton(onClick = { onEdit(memory) }) { Text("编辑") }
                        TextButton(onClick = { onDelete(memory) }) { Text("删除") }
                    }
                    else -> TextButton(onClick = { onDelete(memory) }) { Text("删除") }
                }
            }
        }
    }
}

@Composable
private fun FilterButton(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        Button(onClick = onClick) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick) { Text(label) }
    }
}

@Composable
private fun SeaTab(memories: List<ZhiyaoMemory>, query: String, onQuery: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            placeholder = { Text("搜索识海节点") },
            singleLine = true
        )
        Text(
            "2D 基础节点图：颜色区分记忆类型，连线表示归属知遥；点击筛选请用搜索框。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        if (memories.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("还没有可展示的记忆节点", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            val nodes = memories.take(12)
            val labelPaint = remember {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.WHITE
                    textSize = 26f
                }
            }
            Canvas(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val radius = min(size.width, size.height) * 0.34f
                drawCircle(
                    color = Color(0xFF5B8DEF),
                    radius = 22.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(cx, cy)
                )
                nodes.forEachIndexed { index, memory ->
                    val angle = (2.0 * Math.PI * index / nodes.size) - Math.PI / 2
                    val x = cx + (radius * cos(angle)).toFloat()
                    val y = cy + (radius * sin(angle)).toFloat()
                    drawLine(
                        color = Color(0x335B8DEF),
                        start = androidx.compose.ui.geometry.Offset(cx, cy),
                        end = androidx.compose.ui.geometry.Offset(x, y),
                        strokeWidth = 2f
                    )
                    val color = categoryColor(memory.category)
                    drawCircle(color = color, radius = 10.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, y))
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawText(
                            memory.content.take(5),
                            x + 8.dp.toPx(),
                            y + 6.dp.toPx(),
                            labelPaint
                        )
                    }
                }
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawText("知遥", cx - 18.dp.toPx(), cy + 8.dp.toPx(), labelPaint)
                }
            }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(memories, key = { it.id }) { memory ->
                    Text(
                        "${memory.category.label} · ${memory.content}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

private fun categoryColor(category: ZhiyaoMemoryCategory): Color = when (category) {
    ZhiyaoMemoryCategory.PREFERENCE -> Color(0xFFE08A5B)
    ZhiyaoMemoryCategory.IDENTITY -> Color(0xFF8E7CF0)
    ZhiyaoMemoryCategory.RELATIONSHIP -> Color(0xFFE07AA3)
    ZhiyaoMemoryCategory.ROUTINE -> Color(0xFF4FB38A)
    ZhiyaoMemoryCategory.FACT -> Color(0xFF4F9BDB)
    ZhiyaoMemoryCategory.OTHER -> Color(0xFF9AA4B2)
}

private fun statusLabel(status: ZhiyaoMemoryStatus): String = when (status) {
    ZhiyaoMemoryStatus.CANDIDATE -> "候选待确认"
    ZhiyaoMemoryStatus.CONFIRMED -> "已确认"
    ZhiyaoMemoryStatus.REJECTED -> "已拒绝"
    ZhiyaoMemoryStatus.DELETED -> "已删除"
}

@Composable
private fun EditMemoryDialog(memory: ZhiyaoMemory, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember(memory.id) { mutableStateOf(memory.content) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑记忆") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 5
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (text.isNotBlank()) onSave(text.trim()) },
                enabled = text.isNotBlank()
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun TodayTab(brief: ZhiyaoTodayBrief?, onOpenMemory: () -> Unit) {
    if (brief == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("正在汇总今日信息……", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column {
                Text(brief.greeting, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "关系第 ${brief.relation.version} 版 · 最近关系事件 ${brief.relationEvents.size} 条",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            TodaySectionCard(
                title = "新记忆候选",
                items = brief.candidates.map { "${it.category.label} · ${it.content}" },
                unavailableReason = null,
                emptyText = "没有候选记忆",
                action = { TextButton(onClick = onOpenMemory) { Text("去记忆页确认") } }
            )
        }
        item {
            TodaySectionCard(
                title = "今日任务",
                items = brief.tasks.items.map { "${it.title}（${it.status}）" },
                unavailableReason = brief.tasks.unavailableReason,
                emptyText = "没有进行中的任务"
            )
        }
        item {
            TodaySectionCard(
                title = "待审批",
                items = brief.approvals.items.map { "${it.title}（${it.status}）" },
                unavailableReason = brief.approvals.unavailableReason,
                emptyText = "没有待审批"
            )
        }
        item {
            TodaySectionCard(
                title = "最近关系事件",
                items = brief.relationEvents.map { "${it.type.label} · ${it.title} · ${formatOccurredAt(it.occurredAt)}" },
                unavailableReason = null,
                emptyText = "还没有关系事件"
            )
        }
    }
}

@Composable
private fun TodaySectionCard(
    title: String,
    items: List<String>,
    unavailableReason: String?,
    emptyText: String,
    action: (@Composable () -> Unit)? = null
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                action?.invoke()
            }
            when {
                unavailableReason != null -> Text(
                    "不可用：$unavailableReason",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                items.isEmpty() -> Text(
                    emptyText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> items.forEach { line ->
                    Text(line, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun todayTasksSection(state: LoadState<TaskPage>): ZhiyaoTodaySection<ZhiyaoTodayTask> = when (state) {
    is LoadState.Ready -> if (state.value.availability.status == "ready") {
        ZhiyaoTodaySection(
            items = state.value.items.map {
                ZhiyaoTodayTask(id = it.id, title = it.title, status = it.status, updatedAt = it.updatedAt)
            }
        )
    } else {
        ZhiyaoTodaySection(
            unavailableReason = unavailableLabel("任务", state.value.availability.status, state.value.availability.reasons)
        )
    }
    is LoadState.Failed -> ZhiyaoTodaySection(unavailableReason = state.message)
    LoadState.Idle, LoadState.Loading -> ZhiyaoTodaySection(unavailableReason = "宿主未连接或任务尚未加载")
}

private fun todayApprovalsSection(state: LoadState<ApprovalPage>): ZhiyaoTodaySection<ZhiyaoTodayApproval> = when (state) {
    is LoadState.Ready -> if (state.value.availability.status == "ready") {
        ZhiyaoTodaySection(
            items = state.value.items.map {
                ZhiyaoTodayApproval(id = it.id, title = it.title, status = it.status, requestedBy = it.requestedBy)
            }
        )
    } else {
        ZhiyaoTodaySection(
            unavailableReason = unavailableLabel("审批", state.value.availability.status, state.value.availability.reasons)
        )
    }
    is LoadState.Failed -> ZhiyaoTodaySection(unavailableReason = state.message)
    LoadState.Idle, LoadState.Loading -> ZhiyaoTodaySection(unavailableReason = "宿主未连接或审批尚未加载")
}

private fun unavailableLabel(name: String, status: String, reasons: List<String>): String =
    if (reasons.isEmpty()) "${name}状态：$status" else "${name}状态：$status（${reasons.joinToString("；")}）"

private fun formatOccurredAt(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))

@Composable
private fun StarMapTab(
    map: ZhiyaoStarMap,
    status: String?,
    project: ZhiyaoStarProjectFilter,
    query: String,
    onStatus: (String?) -> Unit,
    onProject: (ZhiyaoStarProjectFilter) -> Unit,
    onQuery: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            singleLine = true,
            placeholder = { Text("搜索任务标题") }
        )
        if (!map.ready) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "不可用：${map.unavailableReason}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = status == null, onClick = { onStatus(null) }, label = { Text("全部") })
            map.statusOptions.forEach { option ->
                FilterChip(
                    selected = status == option.status,
                    onClick = { onStatus(option.status) },
                    label = { Text("${option.status} ${option.count}") }
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = project == ZhiyaoStarProjectFilter.All,
                onClick = { onProject(ZhiyaoStarProjectFilter.All) },
                label = { Text("全部项目") }
            )
            map.projectOptions.forEach { id ->
                FilterChip(
                    selected = project == ZhiyaoStarProjectFilter.Project(id),
                    onClick = { onProject(ZhiyaoStarProjectFilter.Project(id)) },
                    label = { Text(id) }
                )
            }
            if (map.hasUnassignedProject) {
                FilterChip(
                    selected = project == ZhiyaoStarProjectFilter.Unassigned,
                    onClick = { onProject(ZhiyaoStarProjectFilter.Unassigned) },
                    label = { Text("未归属") }
                )
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    "进行中 ${map.unfinishedCount} 条 · 筛选后 ${map.nodes.size} 条",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (map.gaps.isNotEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "契约未提供的星图维度",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            map.gaps.forEach { gap ->
                                Text(
                                    "${gap.dimension} — ${gap.reason}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            if (map.nodes.isEmpty()) {
                item {
                    Text(
                        "没有匹配的任务",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            map.clusters.forEach { cluster ->
                item(key = "cluster-${cluster.projectId ?: "unassigned"}") {
                    Text(
                        cluster.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(cluster.nodes, key = { it.id }) { node -> StarMapRow(node) }
            }
        }
    }
}

@Composable
private fun StarMapRow(node: ZhiyaoStarNode) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                node.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                starRowDetail(node),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun starRowDetail(node: ZhiyaoStarNode): String = buildString {
    append(node.status)
    if (node.agentId != null) append(" · 智能体 ").append(node.agentId)
    if (node.updatedAt != null) append(" · 更新 ").append(node.updatedAt)
    if (node.version != null) append(" · v").append(node.version)
}

private fun zhiyaoStarMapOf(
    tasks: LoadState<TaskPage>,
    status: String?,
    project: ZhiyaoStarProjectFilter,
    query: String
): ZhiyaoStarMap = when (tasks) {
    is LoadState.Ready -> if (tasks.value.availability.status == "ready") {
        ZhiyaoStarMapComposer.compose(
            nodes = ZhiyaoStarMapComposer.fromTasks(tasks.value.items),
            status = status,
            projectFilter = project,
            query = query
        )
    } else {
        ZhiyaoStarMapComposer.compose(
            nodes = null,
            unavailableReason = unavailableLabel("任务", tasks.value.availability.status, tasks.value.availability.reasons)
        )
    }
    is LoadState.Failed -> ZhiyaoStarMapComposer.compose(nodes = null, unavailableReason = tasks.message)
    LoadState.Idle, LoadState.Loading -> ZhiyaoStarMapComposer.compose(
        nodes = null,
        unavailableReason = "宿主未连接或任务尚未加载"
    )
}

