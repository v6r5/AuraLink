package dev.auralink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.auralink.data.HostLine
import dev.auralink.data.HostLines

/**
 * 连接页（v0.11.1 起兼作多线路候选的管理入口，SPEC-v0.11.1 FR-7）：
 * 上半是地址 + token，下半是这台已保存主机的线路列表（增删/标签/优先级/手动重试）。
 */
@Composable
fun ConnectScreen(
    state: UiState,
    onUrlChange: (String) -> Unit,
    onTokenChange: (String) -> Unit,
    onConnect: () -> Unit,
    onAddLine: () -> Unit = {},
    onEditLine: (String) -> Unit = {},
    onLineUrlChange: (String) -> Unit = {},
    onLineLabelChange: (String) -> Unit = {},
    onLinePriorityChange: (String) -> Unit = {},
    onSaveLine: () -> Unit = {},
    onCloseLineEditor: () -> Unit = {},
    onRemoveLine: (String) -> Unit = {},
    onRetryLine: (String) -> Unit = {},
    onUseLine: (String) -> Unit = {}
) {
    val connecting = state.connection is Connection.Connecting
    var tokenVisible by remember { mutableStateOf(false) }
    val editor = state.lineEditor

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "AuraLink",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "连接你的 DSH 宿主（/host-adapter/v1）",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = onUrlChange,
                    label = { Text("主机地址") },
                    placeholder = { Text("http://127.0.0.1:3080") },
                    singleLine = true,
                    enabled = !connecting,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next
                    )
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = state.tokenInput,
                    onValueChange = onTokenChange,
                    label = { Text("设备 token") },
                    singleLine = true,
                    enabled = !connecting,
                    visualTransformation = if (tokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { tokenVisible = !tokenVisible }) {
                            Text(if (tokenVisible) "隐藏" else "显示")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    )
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "仅本机地址允许 http；远程主机必须 https。token 经 Android Keystore（AES-256-GCM）加密后保存在本机私有数据库，不写日志、不参与系统备份。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.lines.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "连接时按线路优先级（数字小者先）依次探测，失败会自动换下一条。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (state.formError != null) {
            Spacer(Modifier.height(16.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = state.formError,
                    modifier = Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onConnect,
            enabled = !connecting,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            if (connecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(Modifier.width(10.dp))
                Text("连接中…")
            } else {
                Text("连接并进入")
            }
        }

        if (state.activeHostId != null) {
            Spacer(Modifier.height(24.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = "已保存线路（${state.lines.size}）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    if (state.lines.isEmpty()) {
                        Text(
                            text = "这台主机还没有线路记录；成功连接一次后会自动补上。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.lines.forEach { line ->
                            LineRow(
                                line = line,
                                onUse = { onUseLine(line.id) },
                                onRetry = { onRetryLine(line.id) },
                                onEdit = { onEditLine(line.id) },
                                onRemove = { onRemoveLine(line.id) }
                            )
                        }
                    }
                    if (state.lineEditor.error != null && !state.lineEditor.open) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = state.lineEditor.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onAddLine,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !connecting
                    ) { Text("添加线路") }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = "v0.11.1 · 契约 v1.0 · 不伪造数据",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "权限与隐私：仅申请网络权限（INTERNET）用于连接你填写的宿主；不读取通讯录/存储/位置，不申请悬浮窗权限。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }

    if (editor.open) {
        AlertDialog(
            onDismissRequest = onCloseLineEditor,
            title = { Text(if (editor.editingId == null) "添加线路" else "编辑线路") },
            text = {
                Column {
                    OutlinedTextField(
                        value = editor.url,
                        onValueChange = onLineUrlChange,
                        label = { Text("线路地址") },
                        placeholder = { Text("https://dsh.example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editor.label,
                        onValueChange = onLineLabelChange,
                        label = { Text("标签（可选）") },
                        placeholder = { Text("家里局域网 / 隧道") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editor.priority,
                        onValueChange = onLinePriorityChange,
                        label = { Text("优先级（0–999，小者先试）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    if (editor.error != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = editor.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = onSaveLine) { Text("保存") } },
            dismissButton = { TextButton(onClick = onCloseLineEditor) { Text("取消") } }
        )
    }
}

@Composable
private fun LineRow(
    line: HostLine,
    onUse: () -> Unit,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit
) {
    Column(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = line.label.ifBlank { kindLabel(line.kind) },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = line.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "优先级 ${line.priority} · ${statusText(line)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = lineStatusColor(line.lastStatus)
                )
            }
            TextButton(onClick = onUse) { Text("连接") }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onRetry) { Text("重试") }
            TextButton(onClick = onEdit) { Text("编辑") }
            TextButton(onClick = onRemove) { Text("删除") }
        }
    }
}

@Composable
private fun lineStatusColor(status: String): Color = when (status) {
    HostLines.STATUS_OK -> MaterialTheme.colorScheme.primary
    HostLines.STATUS_UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> MaterialTheme.colorScheme.error
}

internal fun statusText(line: HostLine): String = when (line.lastStatus) {
    HostLines.STATUS_OK -> "上次探测可用"
    HostLines.STATUS_UNKNOWN -> "尚未探测"
    HostLines.STATUS_UNREACHABLE -> "不可达" + reasonSuffix(listOf(line.lastReason).filter { it.isNotBlank() })
    HostLines.STATUS_NOT_ADAPTER -> "不是 DSH 适配层"
    HostLines.STATUS_UNAUTHORIZED -> "token 无效/作用域不足"
    HostLines.STATUS_HOST_MISMATCH -> "主机身份不符"
    HostLines.STATUS_INVALID -> "地址不合格（远程必须 https）"
    else -> line.lastStatus
}

internal fun kindLabel(kind: String): String = when (kind) {
    HostLines.KIND_LOOPBACK -> "本机"
    HostLines.KIND_LAN -> "局域网"
    HostLines.KIND_TUNNEL -> "隧道"
    HostLines.KIND_DIRECT -> "公网"
    HostLines.KIND_SSH -> "SSH 转发"
    else -> kind
}
