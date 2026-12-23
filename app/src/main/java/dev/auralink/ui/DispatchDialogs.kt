package dev.auralink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.auralink.data.DispatchBrief

/**
 * 派活三段式对话框：填目标 → 二次确认 → 回执。
 *
 * 规则（SPEC-v0.3 FR-1/FR-2/FR-7、SPEC-v0.12 FR-1…FR-5、constitution 铁律 3）：
 * - 未确认不发请求；
 * - 提交前把目标全文展示给用户确认；
 * - 失败保留表单与同一个幂等键，便于真正幂等重试；
 * - 回执/错误都显示在页面内，不用 Toast；
 * - v0.12 新增「结构化目标书」方式：目标七问逐项填写，只把非空段落组合成纯文本 goal，
 *   契约与请求体形状不变（仅可选 title 取「目的」首行）。
 */
@Composable
fun DispatchDialogs(
    dispatch: DispatchUi,
    onGoalChange: (String) -> Unit,
    onRequestConfirm: () -> Unit,
    onCancelConfirm: () -> Unit,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
    onDismissReceipt: () -> Unit,
    /** 目标主机 + 当前线路标签（SPEC-v0.11.1 FR-8）。 */
    target: String? = null,
    /** 切换派活方式（v0.12）。 */
    onSetMode: (DispatchMode) -> Unit = {},
    /** 结构化目标书单字段输入（v0.12）。 */
    onFieldChange: (String, String) -> Unit = { _, _ -> }
) {
    // 1) 填写表单（含提交中与失败态）
    if (dispatch.open && !dispatch.confirmOpen) {
        val structured = dispatch.mode == DispatchMode.STRUCTURED
        val issues = if (structured) DispatchBrief.issues(dispatch.fields) else emptyList()
        val suggestions = if (structured) DispatchBrief.suggestions(dispatch.fields) else emptyList()
        // FR-5：判定为 CLARIFY 时不给「下一步」——先让用户看清候选，不静默猜意图。
        val canProceed = (if (structured) issues.isEmpty() else dispatch.goal.isNotBlank()) &&
            dispatch.clarifyHint == null
        AlertDialog(
            onDismissRequest = { if (!dispatch.submitting) onClose() },
            title = { Text("派活") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModeChip("直接写目标", !structured) { onSetMode(DispatchMode.PLAIN) }
                        ModeChip("结构化目标书", structured) { onSetMode(DispatchMode.STRUCTURED) }
                    }

                    if (structured) {
                        Text(
                            text = "按「目标七问」填写；留空的项不会写进目标书，也不会自动补全。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        DispatchBrief.SPECS.forEach { spec ->
                            val value = DispatchBrief.valueOf(dispatch.fields, spec.key)
                            OutlinedTextField(
                                value = value,
                                onValueChange = { onFieldChange(spec.key, it) },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(spec.label) },
                                placeholder = { Text(spec.hint) },
                                minLines = if (spec.required) 2 else 1,
                                maxLines = 4,
                                enabled = !dispatch.submitting,
                                isError = spec.required && value.isBlank()
                            )
                        }
                        Text(
                            text = "目标书 " + dispatch.goal.length + " / " + DispatchBrief.LIMIT + " 字",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (dispatch.goal.length > DispatchBrief.LIMIT) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        if (issues.isNotEmpty()) {
                            issues.forEach { issue ->
                                Text(
                                    text = issue,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        } else {
                            suggestions.forEach { hint ->
                                Text(
                                    text = hint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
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
                            text = dispatch.goal.length.toString() + " / 2000",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (dispatch.error != null) {
                        Text(
                            text = dispatch.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    dispatch.clarifyHint?.let { hint ->
                        Text(
                            text = hint,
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
                    enabled = !dispatch.submitting && canProceed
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
                    if (!target.isNullOrBlank()) {
                        Text(
                            text = "目标主机：" + target,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        text = if (dispatch.mode == DispatchMode.STRUCTURED) "以下目标书将提交给宿主：" else "以下目标将提交给宿主：",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    dispatch.routeNotice?.let { notice ->
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text(
                            text = dispatch.goal,
                            modifier = Modifier
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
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

/** 派活方式切换（两态，不用额外依赖）。 */
@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(
            text = if (selected) "● " + label else "○ " + label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
