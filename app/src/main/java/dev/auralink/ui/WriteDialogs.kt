package dev.auralink.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/** 任务动作 / 审批的二次确认与回执。 */
@Composable
fun WriteDialogs(
    write: WriteUi,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    /** 目标主机 + 当前线路标签（SPEC-v0.11.1 FR-8）：写操作必须让人看清发给谁。 */
    target: String? = null
) {
    val confirm = write.confirm
    if (confirm != null) {
        val title: String
        val body: String
        when (confirm) {
            is WriteConfirm.TaskAction -> {
                title = "确认任务动作"
                body = buildString {
                    if (!target.isNullOrBlank()) append("目标：").append(target).append('\n')
                    append("任务：").append(confirm.taskId).append('\n')
                    append("动作：").append(actionLabel(confirm.action)).append('\n')
                    append("端点：POST /tasks/{taskId}/actions · 作用域 write").append('\n')
                    append("期望版本：").append(confirm.expectedVersion)
                    if (confirm.action == "stop") {
                        append("\n\n注意：停止不可逆，确定继续？")
                    }
                }
            }

            is WriteConfirm.Approval -> {
                title = "确认审批决定"
                body = buildString {
                    if (!target.isNullOrBlank()) append("目标：").append(target).append('\n')
                    append("审批：").append(confirm.approvalId).append('\n')
                    append("决定：").append(if (confirm.decision == "approve") "同意" else "拒绝").append('\n')
                    append("端点：POST /approvals/{approvalId}/decision · 作用域 write").append('\n')
                    append("期望版本：").append(confirm.expectedVersion)
                    if (confirm.reason.isNotBlank()) append("\n理由：").append(confirm.reason)
                }
            }
        }

        AlertDialog(
            onDismissRequest = onCancel,
            title = { Text(title) },
            text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = onConfirm, enabled = !write.submitting) {
                    Text(if (write.submitting) "提交中…" else "确认")
                }
            },
            dismissButton = {
                TextButton(onClick = onCancel, enabled = !write.submitting) { Text("取消") }
            }
        )
    }

    val receipt = write.receipt
    if (confirm == null && receipt != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("操作完成") },
            text = { Text(receipt, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
        )
    }

    val error = write.error
    if (confirm == null && receipt == null && error != null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("操作未完成") },
            text = { Text(error, color = MaterialTheme.colorScheme.error) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("知道了") } }
        )
    }
}

private fun actionLabel(action: String): String = when (action) {
    "pause" -> "暂停"
    "resume" -> "继续"
    "stop" -> "停止"
    else -> action
}