package dev.auralink.ui.zhiyao

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.auralink.data.ProjectInfo
import dev.auralink.ui.LoadState
import dev.auralink.zhiyao.ZhiyaoProject
import dev.auralink.zhiyao.ZhiyaoProjects
import dev.auralink.zhiyao.ZhiyaoProjectsComposer

/**
 * M1.10 项目海域页签：只读展示宿主项目，写能力缺口显式列出（见 ZhiyaoProjectsComposer.GAPS）。
 */
internal fun zhiyaoProjectsOf(
    projects: LoadState<List<ProjectInfo>>,
    status: String?,
    query: String
): ZhiyaoProjects = when (projects) {
    is LoadState.Ready -> ZhiyaoProjectsComposer.compose(
        projects = ZhiyaoProjectsComposer.fromProjects(projects.value),
        status = status,
        query = query
    )
    is LoadState.Failed -> ZhiyaoProjectsComposer.compose(
        projects = null,
        unavailableReason = projects.message
    )
    LoadState.Idle, LoadState.Loading -> ZhiyaoProjectsComposer.compose(
        projects = null,
        unavailableReason = "宿主未连接或项目尚未加载"
    )
}

@Composable
internal fun ProjectsTab(
    projects: ZhiyaoProjects,
    status: String?,
    query: String,
    onStatus: (String?) -> Unit,
    onQuery: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            singleLine = true,
            placeholder = { Text("搜索项目名或 id") }
        )
        if (!projects.ready) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "不可用：" + projects.unavailableReason.orEmpty(),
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
            projects.statusOptions.forEach { option ->
                FilterChip(
                    selected = status == option.status,
                    onClick = { onStatus(option.status) },
                    label = { Text(option.status + " " + option.count) }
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
                    "筛选后 " + projects.items.size + " 个项目",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (projects.gaps.isNotEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "契约未提供的项目能力",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(4.dp))
                            projects.gaps.forEach { gap ->
                                Text(
                                    gap.dimension + " — " + gap.reason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            if (projects.items.isEmpty()) {
                item {
                    Text(
                        "没有匹配的项目",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(projects.items, key = { it.id }) { project -> ProjectRow(project) }
        }
    }
}

@Composable
private fun ProjectRow(project: ZhiyaoProject) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                project.label,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                projectRowDetail(project),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun projectRowDetail(project: ZhiyaoProject): String = buildString {
    append(project.status ?: "状态未提供")
    append(" · ").append(project.id)
    if (project.updatedAt != null) append(" · 更新 ").append(project.updatedAt)
}
