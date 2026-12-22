package dev.auralink.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.auralink.ui.shell.Availability
import dev.auralink.ui.shell.FeatureEntry
import dev.auralink.ui.shell.FeatureRegistry
import dev.auralink.ui.shell.Route
import dev.auralink.ui.shell.ToolSlot
import dev.auralink.ui.shell.WorkbenchSlot
import dev.auralink.data.Emotion
import dev.auralink.data.MemoryPage
import dev.auralink.data.Persona

/**
 * 工作台槽位渲染（UI-REDESIGN-SHELL §5.2 / Phase 4）。
 *
 * 只渲染编译期注册的卡片；没有注册卡片时不占位（不预建任何未来功能页）。
 * 单卡不可用时只在该卡内显示原因码，不影响核心页；可用时提供进入 `/ext/{moduleId}` 的入口。
 */
@Composable
internal fun WorkbenchSlotHost(
    slot: WorkbenchSlot,
    registry: FeatureRegistry,
    connection: Connection.Connected?,
    onOpenRoute: (Route) -> Unit,
    persona: LoadState<Persona> = LoadState.Idle,
    emotion: LoadState<Emotion> = LoadState.Idle,
    memory: LoadState<MemoryPage> = LoadState.Idle
) {
    val cards = registry.workbenchCards(
        slot = slot,
        capabilityStatus = capabilityStatusMap(connection),
        writeScope = true
    )
    if (cards.isEmpty()) return
    Column {
        cards.forEach { card ->
            SectionCard(card.entry.title) {
                when (val availability = card.availability) {
                    is Availability.Unavailable -> Text(
                        text = "不可用：${availability.reason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )

                    is Availability.Available -> {
                        when (card.module.id) {
                            AppFeatures.PET_MODULE_ID -> {
                                PetMiniCardBody(
                                    persona = persona,
                                    emotion = emotion,
                                    onOpenRoute = onOpenRoute
                                )
                            }

                            AppFeatures.MEMORY_MODULE_ID -> {
                                MemorySummaryBody(
                                    memory = memory,
                                    onOpenRoute = onOpenRoute
                                )
                            }

                            else -> {
                                Text(
                                    text = "由扩展模块「${card.module.title}」提供",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(onClick = { onOpenRoute(Route.Extension(card.module.id)) }) {
                                    Text("打开模块")
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** 工具行槽位（`FeatureEntry.ToolRow`）的消费者；无注册时不占位。 */
@Composable
internal fun ToolRowHost(
    slot: ToolSlot,
    registry: FeatureRegistry,
    connection: Connection.Connected?,
    onOpenRoute: (Route) -> Unit
) {
    val statuses = capabilityStatusMap(connection)
    val rows = registry.modules
        .flatMap { module ->
            module.entries
                .filterIsInstance<FeatureEntry.ToolRow>()
                .filter { it.slot == slot }
                .map { entry -> module to entry }
        }
        .sortedWith(
            compareBy(
                { it.second.order },
                { it.first.order },
                { it.first.id },
                { it.second.label }
            )
        )
    if (rows.isEmpty()) return
    Column {
        rows.forEach { (module, entry) ->
            when (val availability = registry.availability(module, statuses, writeScope = true)) {
                is Availability.Unavailable -> Text(
                    text = "${entry.label}（${availability.reason}）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                is Availability.Available -> TextButton(
                    onClick = { onOpenRoute(Route.Extension(module.id)) }
                ) { Text(entry.label) }
            }
        }
    }
}
