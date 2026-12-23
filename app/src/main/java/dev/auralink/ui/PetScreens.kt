package dev.auralink.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import dev.auralink.data.CapabilityLabels
import dev.auralink.data.Emotion
import dev.auralink.data.MemoryItem
import dev.auralink.data.MemoryPage
import dev.auralink.data.MemoryPolicies
import dev.auralink.data.Persona
import dev.auralink.data.PetSkin
import dev.auralink.data.PetSkinCatalog
import dev.auralink.ui.shell.Route

/**
 * 宠物域 P0（UI-REDESIGN-SHELL §10 / §10.6.7 / §11）。
 *
 * 只读投影消费宿主的 persona / emotion / memory；互动、表达发送、设置保存等写能力
 * 契约 v1 尚未提供，按钮明确置灰并显示原因码，绝不伪造情绪、回复或成功回执。
 */
@Composable
internal fun PetRouteView(
    page: String,
    state: UiState,
    onOpenRoute: (Route) -> Unit,
    onPetNameChange: (String) -> Unit,
    onPetSkinChange: (String) -> Unit
) {
    when (page) {
        "house" -> PetHousePage(
            petName = state.pet.name,
            skin = PetSkinCatalog.byId(state.pet.skinId),
            persona = state.persona,
            emotion = state.emotion,
            onOpenRoute = onOpenRoute
        )

        "expression" -> PetExpressionPage(
            petName = state.pet.name,
            persona = state.persona,
            emotion = state.emotion,
            onOpenRoute = onOpenRoute
        )

        "settings" -> PetSettingsPage(
            petName = state.pet.name,
            currentSkin = PetSkinCatalog.byId(state.pet.skinId),
            connection = state.connection,
            onPetNameChange = onPetNameChange,
            onPetSkinChange = onPetSkinChange,
            onOpenRoute = onOpenRoute
        )

        else -> Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("宠物页面不存在", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "/ext/pet/$page",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = { onOpenRoute(Route.Extension(AppFeatures.PET_MODULE_ID, "house")) }) {
                Text("返回宠物小屋")
            }
        }
    }
}

@Composable
private fun PetHousePage(
    petName: String,
    skin: PetSkin,
    persona: LoadState<Persona>,
    emotion: LoadState<Emotion>,
    onOpenRoute: (Route) -> Unit
) {
    val personaName = (persona as? LoadState.Ready)?.value?.name?.takeIf { it.isNotBlank() }
    val displayName = personaName ?: petName
    val mood = (emotion as? LoadState.Ready)?.value?.mood

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("宠物小屋") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PetAvatar(mood = mood, size = 112.dp)
                Spacer(Modifier.height(0.dp))
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    when (emotion) {
                        LoadState.Idle, LoadState.Loading -> Text(
                            text = "情绪加载中…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        is LoadState.Failed -> Text(
                            text = "情绪不可用：${emotion.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )

                        is LoadState.Ready -> MoodBadge(mood = emotion.value.mood)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (personaName != null) "人格：宿主 /persona 只读投影" else "人格：未提供，显示本机名称",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = {}, enabled = false) { Text("摸摸") }
                OutlinedButton(onClick = {}, enabled = false) { Text("喂食") }
                OutlinedButton(onClick = {}, enabled = false) { Text("安慰") }
                OutlinedButton(
                    onClick = { onOpenRoute(Route.Extension(AppFeatures.PET_MODULE_ID, "expression")) },
                    enabled = true
                ) { Text("对话 → 表达") }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "互动/写操作契约 v1 未提供（UNSUPPORTED）；按钮置灰，不伪造互动反馈或情绪变化。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard("外观 / 皮肤") {
            InfoRow("当前皮肤", skin.displayName)
            if (!skin.selectable) {
                InfoRow("素材状态", skin.unavailableReason ?: "UNAVAILABLE")
            } else {
                InfoRow("素材来源", "系统自带几何化身（不涉及第三方素材）")
            }
            Text(
                text = "皮肤只改外观，不改人格、情绪或记忆。大肥鱼素材目前未内置，打包/按需下载方式待确认。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { onOpenRoute(Route.Extension(AppFeatures.PET_MODULE_ID, "settings")) }) {
                Text("打开宠物设置 / 换装")
            }
        }

        SectionCard("快捷入口") {
            Text(
                text = "世界、生活、渠道等页不在本轮 P0 范围；记忆接入全局记忆引擎只读投影。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { onOpenRoute(Route.Extension(AppFeatures.MEMORY_MODULE_ID)) }) {
                Text("打开记忆（只读投影）")
            }
            TextButton(onClick = { onOpenRoute(Route.Extension(AppFeatures.PET_MODULE_ID, "expression")) }) {
                Text("打开表达")
            }
        }
    }
}

@Composable
private fun PetExpressionPage(
    petName: String,
    persona: LoadState<Persona>,
    emotion: LoadState<Emotion>,
    onOpenRoute: (Route) -> Unit
) {
    val displayName = (persona as? LoadState.Ready)?.value?.name?.takeIf { it.isNotBlank() } ?: petName
    val mood = (emotion as? LoadState.Ready)?.value?.mood

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("表达") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PetAvatar(mood = mood, size = 64.dp)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    when (emotion) {
                        is LoadState.Ready -> MoodBadge(mood = emotion.value.mood)
                        is LoadState.Failed -> Text(
                            text = "情绪不可用：${emotion.message}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        else -> Text(
                            text = "情绪加载中…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = "",
                onValueChange = {},
                enabled = false,
                label = { Text("表达输入（契约 v1 未提供）") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {}, enabled = false) { Text("图片") }
                OutlinedButton(onClick = {}, enabled = false) { Text("视频") }
                OutlinedButton(onClick = {}, enabled = false) { Text("生图") }
                OutlinedButton(onClick = {}, enabled = false) { Text("说话") }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "UNSUPPORTED：当前契约 v1 没有宠物表达/多模态写端点；文字对话复用 DSH 模型路由与多模态接 dsh-im 均未接入。写操作仍需二次确认 + 幂等，不提供假发送。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { onOpenRoute(Route.Extension(AppFeatures.PET_MODULE_ID, "house")) }) {
                Text("返回宠物小屋")
            }
        }
    }
}

@Composable
private fun PetSettingsPage(
    petName: String,
    currentSkin: PetSkin,
    connection: Connection,
    onPetNameChange: (String) -> Unit,
    onPetSkinChange: (String) -> Unit,
    onOpenRoute: (Route) -> Unit
) {
    var nameInput by remember(petName) { mutableStateOf(petName) }
    val statuses = capabilityStatusMap(connection as? Connection.Connected)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("宠物名称（本机偏好）") {
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it.take(32) },
                label = { Text("名称（最多 32 字）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { onPetNameChange(nameInput) },
                    enabled = nameInput.trim().isNotEmpty() && nameInput.trim() != petName
                ) { Text("保存本机名称") }
                Spacer(Modifier.height(0.dp))
                Text(
                    text = "仅写本机 UI 偏好，不向宿主写入；宿主人格名称以 /persona 投影为准。",
                    modifier = Modifier.padding(start = 10.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SectionCard("外观 / 皮肤") {
            InfoRow("当前", currentSkin.displayName)
            PetSkinCatalog.all.forEach { skin ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = currentSkin.id == skin.id,
                        onClick = { onPetSkinChange(skin.id) },
                        enabled = skin.selectable
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = skin.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = skin.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!skin.selectable) {
                            Text(
                                text = "不可选：${skin.unavailableReason}（素材内置/按需下载方式待确认）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "大肥鱼皮肤来源：savanna0425/llm-pet（deepseek-standard / deepseek-chibi）；署名 ZipZipPipe / 上善；仅非商业；CC BY-NC-SA 4.0。当前只登记来源与许可，未内置素材。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { onOpenRoute(Route.Extension(AppFeatures.PET_MODULE_ID, "house")) }) {
                Text("返回宠物小屋")
            }
        }

        SectionCard("依赖与诊断") {
            listOf("persona", "emotion", "memory").forEach { key ->
                InfoRow(
                    CapabilityLabels.label(key),
                    statuses[key] ?: "CAPABILITY_UNAVAILABLE"
                )
            }
            InfoRow("互动写能力", "UNSUPPORTED（契约 v1 未提供）")
            InfoRow("皮肤素材", "PENDING_DECISION（待确认内置/按需下载）")
            Text(
                text = "只读 token 不能改宿主名称/皮肤；本页只写本机外观偏好，不涉及宿主写操作。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun MemoryRouteView(
    memory: LoadState<MemoryPage>,
    onRetry: () -> Unit,
    onUpdateMemory: (MemoryItem, String) -> Unit = { _, _ -> },
    saveMessage: String? = null,
    onImportMemories: (String) -> Unit = {},
    importMessage: String? = null,
    policiesView: LoadState<MemoryPolicies> = LoadState.Idle,
    onLoadPolicies: () -> Unit = {},
    onSavePolicies: (String) -> Unit = {},
    policySaveMessage: String? = null,
    onMergeMemories: (String, Int, List<String>) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    var kindFilter by remember { mutableStateOf<String?>(null) }
    var exportText by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<MemoryItem?>(null) }
    var mergeSel by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("记忆导入 / 策略") {
            var importText by remember { mutableStateOf("") }
            androidx.compose.material3.OutlinedTextField(
                value = importText,
                onValueChange = { importText = it },
                label = { Text("每行一条记忆内容") },
                modifier = Modifier.fillMaxWidth()
            )
            Row {
                TextButton(onClick = { onImportMemories(importText); importText = "" }) { Text("导入") }
                TextButton(onClick = onLoadPolicies) { Text("刷新策略") }
            }
            importMessage?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            when (val pv = policiesView) {
                LoadState.Idle -> Text("策略未加载", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LoadState.Loading -> Text("策略加载中…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                is LoadState.Failed -> Text("策略不可用：" + pv.message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                is LoadState.Ready -> {
                    if (pv.value.policies.isEmpty()) Text("暂无策略", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else pv.value.policies.forEach { p -> Text("· " + p.key + " = " + (p.value ?: "—"), style = MaterialTheme.typography.labelSmall) }
                }
            }
            var policyText by remember { mutableStateOf("") }
            androidx.compose.material3.OutlinedTextField(
                value = policyText,
                onValueChange = { policyText = it },
                label = { Text("策略 key=value，每行一条") },
                modifier = Modifier.fillMaxWidth()
            )
            Row {
                TextButton(onClick = { onSavePolicies(policyText); policyText = "" }) { Text("保存策略") }
            }
            policySaveMessage?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }

        SectionCard("记忆（全局只读投影）") {
            when (memory) {
                LoadState.Idle, LoadState.Loading -> Text(
                    text = "加载记忆…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                is LoadState.Failed -> {
                    Text(
                        text = memory.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onRetry) { Text("重试") }
                }

                is LoadState.Ready -> {
                    val page = memory.value
                    InfoRow("摘要", page.summary.ifBlank { "宿主未返回摘要" })
                    val items = page.items
                    if (items == null) {
                        Text(
                            text = "条目未提供（与空列表严格区分，不当作没有记忆）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (items.isEmpty()) {
                        Text(
                            text = "暂无记忆条目",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val kinds = items.map { it.kind.ifBlank { "未分类" } }.distinct().sorted()
                        val visible = items.filter {
                            kindFilter == null || it.kind.ifBlank { "未分类" } == kindFilter
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChipButton("全部（${items.size}）", kindFilter == null) { kindFilter = null }
                            kinds.forEach { kind ->
                                FilterChipButton(
                                    "$kind（${items.count { it.kind.ifBlank { "未分类" } == kind }}）",
                                    kindFilter == kind
                                ) { kindFilter = kind }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "显示 ${visible.size} 条",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (saveMessage != null) {
                            Text(saveMessage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("已选 " + mergeSel.size + " 条", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                val chosen = visible.filter { it.id in mergeSel }
                                if (chosen.size >= 2) {
                                    val target = chosen.first()
                                    onMergeMemories(target.id, target.version ?: 0, chosen.drop(1).map { it.id })
                                    mergeSel = emptySet()
                                }
                            }, enabled = mergeSel.size >= 2) { Text("合并选中") }
                        }
                        visible.forEach { item ->
                            Column(Modifier.padding(top = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.Checkbox(checked = item.id in mergeSel, onCheckedChange = { on -> mergeSel = if (on) mergeSel + item.id else mergeSel - item.id })
                                    Text(if (item.version != null) "v" + item.version else "—", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (editing?.id == item.id) {
                                    androidx.compose.material3.OutlinedTextField(
                                        value = editText,
                                        onValueChange = { editText = it },
                                        label = { Text("内容") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row {
                                        TextButton(onClick = { onUpdateMemory(item, editText); editing = null }) { Text("保存") }
                                        TextButton(onClick = { editing = null }) { Text("取消") }
                                    }
                                } else {
                                    TextButton(onClick = { editing = item; editText = item.text }) { Text("编辑") }
                                }
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                val meta = buildList {
                                    if (item.kind.isNotBlank()) add("kind=${item.kind}")
                                    item.scope?.let { add("scope=$it") }
                                    if (item.tags.isNotEmpty()) add("tags=${item.tags.joinToString(",")}")
                                    item.at?.let { add("at=$it") }
                                }
                                if (meta.isNotEmpty()) {
                                    Text(
                                        text = meta.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                exportText = buildMemoryExport(page)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("生成导出文本（只读）") }
                        if (exportText != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "导出文本已生成（不含 token）；复制后由你粘贴到别处。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = exportText.orEmpty().take(600),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 8,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("AuraLink 记忆导出", exportText.orEmpty()))
                                    Toast.makeText(context, "已复制记忆导出文本", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("复制到剪贴板") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "只读投影自宿主 /memory；App 不建第二套记忆库，也不在此页写入。写端点另立 ADR。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
