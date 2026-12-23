package dev.auralink.ui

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.RadioButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import dev.auralink.data.ParkApps
import dev.auralink.data.ParkBootstrapStage
import dev.auralink.data.ParkFailure
import dev.auralink.data.ParkRootChoice
import dev.auralink.data.ParkTiers
import dev.auralink.data.ParkState

/**
 * 外部应用入口页（v0.11.3）。状态只来自真实探测；写操作一律二次确认。
 */
@Composable
fun ParkScreen(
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
    var confirmUninstall by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard("外部应用（${ParkApps.PACKAGE}）") {
            Text(state.describe(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (!hasManifest) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "未配置发布清单：assets/${ParkApps.ASSET_NAME} 不存在，无法下载安装。请放入真实清单后重试。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (message != null) {
                Spacer(Modifier.height(6.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(12.dp))
            when (state) {
                is ParkState.Installed -> {
                    Button(onClick = onOpen, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("打开") }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { confirmUninstall = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy
                    ) { Text("卸载") }
                }

                is ParkState.Downloading, ParkState.Installing -> Button(
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                    enabled = false
                ) { Text(state.describe()) }

                is ParkState.Error -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRefresh, modifier = Modifier.weight(1f), enabled = !busy) { Text("重试") }
                    if (hasManifest && state.code == ParkFailure.NeedPermissionCode) {
                        OutlinedButton(onClick = onInstall, modifier = Modifier.weight(1f), enabled = !busy) {
                            Text("去授权 / 安装")
                        }
                    }
                }

                ParkState.NotInstalled -> Button(
                    onClick = onInstall,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && hasManifest
                ) { Text(if (hasManifest) "安装" else "未配置清单") }
            }
        }

        SectionCard("使用流程") {
            val steps = listOf(
                ParkBootstrapStage.SHELL to "安装壳（仅空壳，不含运行环境）",
                ParkBootstrapStage.ENVIRONMENT to "自动下载环境",
                ParkBootstrapStage.DONE to "确认使用方式"
            )
            steps.forEach { (step, label) ->
                val reached = when (step) {
                    ParkBootstrapStage.SHELL -> true
                    ParkBootstrapStage.ENVIRONMENT -> stage != ParkBootstrapStage.SHELL || environmentReady
                    ParkBootstrapStage.DONE -> environmentReady
                }
                Text(
                    text = (if (reached) "✓ " else "○ ") + label,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (stage == ParkBootstrapStage.ENVIRONMENT && environmentProgress in 1..99) {
                Text("环境下载 " + environmentProgress + "%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        SectionCard("确认") {
            ParkRootChoice.entries.forEach { choice ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = rootChoice == choice, onClick = { onChooseRoot(choice) })
                    Text(choice.label, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Text(
                text = "二选一互斥：原生不包含完整版的功能与插件。默认「原生」。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val tierPlan = ParkTiers.plan(rootChoice, emptyList())
            Text(
                text = if (tierPlan.installable) {
                    if (tierPlan.installs.isEmpty()) "该档不安装任何附加包（仅壳 + 环境）"
                    else "将安装 " + tierPlan.installs.size + " 项附加包"
                } else {
                    "该档暂不可用：" + tierPlan.unavailableReason
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (tierPlan.installable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
            )
        }

        SectionCard("说明") {
            Text(
                text = "只做引导安装：不静默安装、不读取对方数据、不注入任何凭据；下载仅允许 GitHub Releases 白名单域名并校验 SHA-256。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (confirmUninstall) {
        AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = { Text("确认卸载") },
            text = { Text("将交给系统卸载器处理，是否继续？") },
            confirmButton = {
                TextButton(onClick = { confirmUninstall = false; onUninstall() }) { Text("继续卸载") }
            },
            dismissButton = { TextButton(onClick = { confirmUninstall = false }) { Text("取消") } }
        )
    }
}
