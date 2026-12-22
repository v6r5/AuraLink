package dev.auralink.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.auralink.data.Emotion
import dev.auralink.data.MemoryPage
import dev.auralink.data.Persona
import dev.auralink.ui.shell.Availability
import dev.auralink.ui.shell.Route
import dev.auralink.ui.tokens.WbEmotion

/**
 * 6 种情绪（与宿主 `/emotion` 的 mood 取值一一对应）→ 中文标签。
 * 未知取值原样显示，不编造含义；null/空 → 「情绪未提供」。
 */
internal fun moodLabel(mood: String?): String = when (mood?.trim()?.lowercase()) {
    "calm" -> "平静"
    "focus" -> "专注"
    "content" -> "满足"
    "anxious" -> "焦虑"
    "tired" -> "疲惫"
    "curious" -> "好奇"
    null, "" -> "情绪未提供"
    else -> mood ?: "情绪未提供"
}

/** 6 情绪环色（`WbEmotion`）；未知 mood 返回 null，由界面用主题中性色兜底。 */
internal fun moodColorOrNull(mood: String?): Color? = when (mood?.trim()?.lowercase()) {
    "calm" -> WbEmotion.calm
    "focus" -> WbEmotion.focus
    "content" -> WbEmotion.content
    "anxious" -> WbEmotion.anxious
    "tired" -> WbEmotion.tired
    "curious" -> WbEmotion.curious
    else -> null
}

/** 只读导出文本（不含 token/密钥；只导出当前已加载投影，不改动宿主数据）。 */
internal fun buildMemoryExport(page: MemoryPage): String = buildString {
    appendLine("AuraLink 记忆导出（只读投影）")
    appendLine("摘要: " + page.summary.ifBlank { "（宿主未返回摘要）" })
    val items = page.items
    if (items == null) {
        appendLine("条目: 未提供")
    } else {
        appendLine("条目: ${items.size}")
        appendLine("---")
        items.forEachIndexed { index, item ->
            val kind = item.kind.ifBlank { "未分类" }
            appendLine("${index + 1}. [$kind] ${item.text}")
            val meta = buildList {
                item.scope?.let { add("scope=$it") }
                item.at?.let { add("at=$it") }
                if (item.tags.isNotEmpty()) add("tags=${item.tags.joinToString(",")}")
            }
            if (meta.isNotEmpty()) appendLine("   " + meta.joinToString(" · "))
        }
    }
}

/** 情绪色点 + 标签（颜色 + 文字冗余表意）。 */
@Composable
internal fun MoodBadge(mood: String?, modifier: Modifier = Modifier) {
    val color = moodColorOrNull(mood) ?: MaterialTheme.colorScheme.outline
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = moodLabel(mood),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/**
 * 2D 化身：仅用 Compose Canvas 画一个简单圆脸，颜色来自真实情绪投影；
 * mood 未知时使用中性色（不伪造情绪）。不使用外部素材，不涉及许可。
 */
@Composable
internal fun PetAvatar(mood: String?, size: Dp = 96.dp, modifier: Modifier = Modifier) {
    val moodColor = moodColorOrNull(mood)
    val outline = moodColor ?: MaterialTheme.colorScheme.outline
    val fill = moodColor?.copy(alpha = 0.22f) ?: MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        drawCircle(color = fill, radius = r * 0.94f, center = c)
        drawCircle(color = outline, radius = r * 0.94f, center = c, style = Stroke(width = r * 0.06f))
        val eyeY = c.y - r * 0.12f
        val eyeX = r * 0.32f
        drawCircle(color = outline, radius = r * 0.085f, center = Offset(c.x - eyeX, eyeY))
        drawCircle(color = outline, radius = r * 0.085f, center = Offset(c.x + eyeX, eyeY))
        // 中性微笑嘴型（装饰；情绪状态由颜色 + 文本表达，不从嘴型推断情绪）
        drawArc(
            color = outline,
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(c.x - r * 0.30f, c.y + r * 0.05f),
            size = Size(r * 0.60f, r * 0.42f),
            style = Stroke(width = r * 0.05f)
        )
    }
}

/** 右栏扩展区块：宠物状态摘要（只读；情绪只来自宿主投影）。 */
@Composable
internal fun PetStatusSummary(
    persona: LoadState<Persona>,
    emotion: LoadState<Emotion>,
    availability: Availability,
    onOpenRoute: (Route) -> Unit,
    onDismiss: () -> Unit
) {
    val unavailable = availability as? Availability.Unavailable
    if (unavailable != null) {
        Text(
            text = "不可用：${unavailable.reason}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
        return
    }
    val name = (persona as? LoadState.Ready)?.value?.name ?: "宠物"
    val mood = (emotion as? LoadState.Ready)?.value?.mood
    Row(verticalAlignment = Alignment.CenterVertically) {
        PetAvatar(mood = mood, size = 36.dp)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            when (emotion) {
                LoadState.Idle, LoadState.Loading -> Text(
                    text = "情绪加载中…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                is LoadState.Failed -> Text(
                    text = "情绪不可用：${emotion.message}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                is LoadState.Ready -> MoodBadge(mood = emotion.value.mood)
            }
        }
    }
    when (persona) {
        is LoadState.Failed -> Text(
            text = "人格不可用：${persona.message}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        else -> Unit
    }
    SidebarRow(
        label = "打开宠物小屋",
        onClick = {
            onOpenRoute(Route.Extension(AppFeatures.PET_MODULE_ID, "house"))
            onDismiss()
        }
    )
}

/** 右栏扩展区块：记忆状态摘要（只读）。 */
@Composable
internal fun MemoryStatusSummary(
    memory: LoadState<MemoryPage>,
    availability: Availability,
    onOpenRoute: (Route) -> Unit,
    onDismiss: () -> Unit
) {
    val unavailable = availability as? Availability.Unavailable
    if (unavailable != null) {
        Text(
            text = "不可用：${unavailable.reason}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
        return
    }
    when (memory) {
        LoadState.Idle, LoadState.Loading -> Text(
            text = "加载记忆…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        is LoadState.Failed -> Text(
            text = "不可用：${memory.message}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        is LoadState.Ready -> {
            val page = memory.value
            Text(
                text = page.summary.ifBlank { "宿主未返回记忆摘要" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            val count = page.items?.size
            Text(
                text = if (count == null) "条目未提供" else "共 $count 条",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    SidebarRow(
        label = "打开记忆",
        onClick = {
            onOpenRoute(Route.Extension(AppFeatures.MEMORY_MODULE_ID))
            onDismiss()
        }
    )
}

/** 我的页工作台卡片内容：宠物小屋摘要（外层由 WorkbenchSlotHost 的 SectionCard 包裹）。 */
@Composable
internal fun PetMiniCardBody(
    persona: LoadState<Persona>,
    emotion: LoadState<Emotion>,
    onOpenRoute: (Route) -> Unit
) {
    val name = (persona as? LoadState.Ready)?.value?.name ?: "宠物"
    val mood = (emotion as? LoadState.Ready)?.value?.mood
    Row(verticalAlignment = Alignment.CenterVertically) {
        PetAvatar(mood = mood, size = 56.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            when (emotion) {
                LoadState.Idle, LoadState.Loading -> Text(
                    text = "情绪加载中…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                is LoadState.Failed -> Text(
                    text = "情绪不可用：${emotion.message}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                is LoadState.Ready -> MoodBadge(mood = emotion.value.mood)
            }
        }
    }
    when (persona) {
        LoadState.Idle, LoadState.Loading -> Text(
            text = "人格加载中…",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        is LoadState.Failed -> Text(
            text = "人格不可用：${persona.message}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        is LoadState.Ready -> {
            val value = persona.value
            value.summary?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (value.traits.isNotEmpty()) {
                Text(
                    text = "特征：${value.traits.joinToString(" · ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    TextButton(onClick = { onOpenRoute(Route.Extension(AppFeatures.PET_MODULE_ID, "house")) }) {
        Text("进入小屋")
    }
}

/** 我的页工作台卡片内容：记忆摘要（外层由 WorkbenchSlotHost 的 SectionCard 包裹）。 */
@Composable
internal fun MemorySummaryBody(
    memory: LoadState<MemoryPage>,
    onOpenRoute: (Route) -> Unit
) {
    when (memory) {
        LoadState.Idle, LoadState.Loading -> Text(
            text = "加载记忆…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        is LoadState.Failed -> Text(
            text = "不可用：${memory.message}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        is LoadState.Ready -> {
            val page = memory.value
            Text(
                text = page.summary.ifBlank { "宿主未返回记忆摘要" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            val count = page.items?.size
            Text(
                text = if (count == null) "条目未提供" else "共 $count 条",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    TextButton(onClick = { onOpenRoute(Route.Extension(AppFeatures.MEMORY_MODULE_ID)) }) {
        Text("打开记忆")
    }
}
