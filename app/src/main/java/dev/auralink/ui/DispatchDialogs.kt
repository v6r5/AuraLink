package dev.auralink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 派活三段式对话框：填目标 → 二次确认 → 回执。
 *
 * 规则（SPEC-v0.3 FR-1/FR-2/FR-7、constitution 铁律 3）：
 * - 未确认不发请求；
 * - 提交前把目标全文展示给用户确认；
 * - 失败保留表单与同一个幂等键，便于真正幂等重试；
 * - 回执/错误都显示在页面内，不用 Toast。
 */
@Composable
fun DispatchDialogs(
    dispatch: DispatchUi,
    onGoalChange: (String) -> Unit,
    onRequestConfirm: () -> Unit,
    onCancelConfirm: () -> Unit,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
    onDismissReceipt: () -> Unit
) {
    // 1) 填写表单（含提交中与失败态）
    if (dispatch.open && !dispatch.confirmOpen) {
        AlertDialog(
            onDismissRequest = { if (!dispatch.submitting) onClose() },
            title = { Text("派活") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dispatch.goal,
                        onValueChange = onGoalChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("目标描述（必填）") },
                        placeholder = { Text("例如：把第 3 章拆成 5 个场景卡") },
                        minLines = 4,
                        maxLines = 8,
                        enabled = !dispatch.submitting,
                        isError = dispatch.error != null
                    )
                    Text(
                        text = "${dispatch.goal.length} / 2000",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (dispatch.error != null) {
                        Text(
                            text = dispatch.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        text = "下一步会再确认一次；确认后由宿主执行，App 不本地代执行。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onRequestConfirm,
                    enabled = !dispatch.submitting && dispatch.goal.isNotBlank()
                ) { Text(if (dispatch.submitting) "提交中…" else "下一步") }
            },
            dismissButton = {
                TextButton(onClick = onClose, enabled = !dispatch.submitting) { Text("取消") }
            }
        )
    }

    // 2) 二次确认：展示目标全文
    if (dispatch.confirmOpen) {
        AlertDialog(
            onDismissRequest = onCancelConfirm,
            title = { Text("确认派活") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("以下目标将提交给宿主：", style = MaterialTheme.typography.bodyMedium)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text(
                            text = dispatch.goal,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onConfirm, enabled = !dispatch.submitting) {
                    Text(if (dispatch.submitting) "提交中…" else "确认提交")
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelConfirm, enabled = !dispatch.submitting) { Text("返回修改") }
            }
        )
    }

    // 3) 回执
    val receipt = dispatch.receipt
    if (!dispatch.open && receipt != null) {
        AlertDialog(
            onDismissRequest = onDismissReceipt,
            title = { Text("已受理") },
            text = { Text(receipt, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = onDismissReceipt) { Text("关闭") } }
        )
    }

    // 4) 只在关闭态出现的错误（例如能力门禁）
    if (!dispatch.open && receipt == null && dispatch.error != null) {
        AlertDialog(
            onDismissRequest = onDismissReceipt,
            title = { Text("未提交") },
            text = {
                Text(
                    text = dispatch.error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            },
            confirmButton = { TextButton(onClick = onDismissReceipt) { Text("知道了") } }
        )
    }
}