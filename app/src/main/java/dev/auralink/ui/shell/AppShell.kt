package dev.auralink.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** 壳顶栏 / 底栏需要的状态摘要；只读投影自 UiState，不承载业务状态。 */
data class ShellSummary(
    val title: String,
    val routeKey: String,
    val coreTab: CoreTab,
    val canGoBack: Boolean = false,
    val refreshEnabled: Boolean = true,
    val inboxBadge: Int? = null,
    val tasksBadge: Int? = null,
    val statusBadge: Int? = null,
    val offline: Boolean = false,
    val hostLabel: String? = null,
    val leftCollapsed: Boolean = false,
    val rightCollapsed: Boolean = false,
    /** 中屏左栏是否手动展开（默认 72dp 图标栏）。 */
    val mediumLeftExpanded: Boolean = false
)

private enum class ShellDrawer { LEFT, RIGHT }

private val COMPACT_BREAKPOINT = 600.dp
private val EXPANDED_BREAKPOINT = 840.dp
private val LEFT_WIDTH = 240.dp
private val LEFT_RAIL_WIDTH = 72.dp
private val RIGHT_WIDTH = 280.dp
private val RIGHT_RAIL_WIDTH = 56.dp
private val DRAWER_MAX_WIDTH = 320.dp

/**
 * 工具优先主壳（docs/UI-REDESIGN-SHELL.md §3）：
 * 顶栏 + 固定 3 核心底栏 + 左侧导航栏 + 右侧状态栏。
 *
 * 响应式：Compact(<600dp) 左右均为模态抽屉；Medium(600–839dp) 左栏常驻（可折叠为图标栏）、右栏抽屉；
 * Expanded(≥840dp) 双侧栏常驻（可各自折叠）。同一时刻只开一个抽屉，系统返回键优先关闭抽屉。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppShell(
    shell: ShellSummary,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectTab: (CoreTab) -> Unit,
    onToggleLeft: () -> Unit,
    onToggleRight: () -> Unit,
    leftSidebar: @Composable (collapsed: Boolean, onCollapse: () -> Unit, onDismiss: () -> Unit) -> Unit,
    rightSidebar: @Composable (collapsed: Boolean, onCollapse: () -> Unit, onDismiss: () -> Unit) -> Unit,
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val width = maxWidth
        val compact = width < COMPACT_BREAKPOINT
        val expanded = width >= EXPANDED_BREAKPOINT
        var drawer by remember { mutableStateOf<ShellDrawer?>(null) }
        // 中屏左栏默认折叠为 72dp 图标栏；宽屏使用持久化的折叠偏好。
        val leftCollapsed = when {
            compact -> false
            expanded -> shell.leftCollapsed
            else -> !shell.mediumLeftExpanded
        }

        // 路由变化（点侧栏筛选/工具/任务）后自动关闭模态抽屉；核心页内切换不会残留抽屉。
        LaunchedEffect(shell.routeKey) { drawer = null }
        // 屏幕宽度跨断点时清掉不再合法的抽屉，避免常驻侧栏与遮罩/模态抽屉并存。
        LaunchedEffect(compact, expanded) { drawer = null }

        // 系统返回：先关抽屉，再退路由；核心根页不拦截。
        BackHandler(enabled = drawer != null || shell.canGoBack) {
            if (drawer != null) drawer = null else onBack()
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        navigationIcon = {
                            val label = when {
                                shell.canGoBack -> "‹"
                                compact || leftCollapsed -> "☰"
                                else -> "☰"
                            }
                            TextButton(
                                onClick = {
                                    when {
                                        shell.canGoBack -> onBack()
                                        compact -> drawer =
                                            if (drawer == ShellDrawer.LEFT) null else ShellDrawer.LEFT
                                        else -> onToggleLeft()
                                    }
                                },
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.width(48.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.titleLarge)
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = shell.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val host = shell.hostLabel
                                if (!host.isNullOrBlank()) {
                                    Text(
                                        text = host,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        actions = {
                            if (shell.refreshEnabled) {
                                TextButton(onClick = onRefresh) { Text("刷新") }
                            }
                            TextButton(
                                onClick = {
                                    if (expanded) {
                                        onToggleRight()
                                    } else {
                                        drawer = if (drawer == ShellDrawer.RIGHT) null else ShellDrawer.RIGHT
                                    }
                                }
                            ) {
                                val badge = shell.statusBadge
                                val text = buildString {
                                    append("状态")
                                    if (badge != null && badge > 0) append(" $badge")
                                    if (shell.offline) append(" !")
                                }
                                Text(text)
                            }
                        }
                    )
                },
                bottomBar = {
                    CoreBottomBar(
                        shell = shell,
                        onSelectTab = onSelectTab
                    )
                }
            ) { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        // 左侧栏：Compact 为抽屉，Medium/Expanded 常驻（可折叠成图标栏）。
                        if (!compact) {
                            val railWidth = if (leftCollapsed) LEFT_RAIL_WIDTH else LEFT_WIDTH
                            SidebarSurface(width = railWidth) {
                                leftSidebar(leftCollapsed, onToggleLeft, {})
                            }
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                content()
                                // FAB 放在中间内容区内，避免 Expanded 下压住右侧栏。
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(16.dp)
                                ) {
                                    floatingActionButton()
                                }
                            }
                        }

                        // 右侧栏：仅 Expanded 常驻（可折叠成状态竖条）；Compact/Medium 走抽屉。
                        if (expanded) {
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            val railWidth = if (shell.rightCollapsed) RIGHT_RAIL_WIDTH else RIGHT_WIDTH
                            SidebarSurface(width = railWidth) {
                                rightSidebar(shell.rightCollapsed, onToggleRight, {})
                            }
                        }
                    }
                }
            }

            // 模态抽屉覆盖层（同一时刻只开一个；点击遮罩/返回键关闭）。
            when {
                compact && drawer == ShellDrawer.LEFT -> ModalDrawerPanel(
                    alignment = Alignment.CenterStart,
                    panelWidth = minOf(width * 0.86f, DRAWER_MAX_WIDTH),
                    onDismiss = { drawer = null }
                ) {
                    leftSidebar(false, { drawer = null }, { drawer = null })
                }

                !expanded && drawer == ShellDrawer.RIGHT -> ModalDrawerPanel(
                    alignment = Alignment.CenterEnd,
                    panelWidth = minOf(width * 0.86f, DRAWER_MAX_WIDTH),
                    onDismiss = { drawer = null }
                ) {
                    rightSidebar(false, { drawer = null }, { drawer = null })
                }
            }
        }
    }
}

@Composable
private fun SidebarSurface(width: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier
            .width(width)
            .fillMaxHeight(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        content()
    }
}

@Composable
private fun ModalDrawerPanel(
    alignment: Alignment,
    panelWidth: androidx.compose.ui.unit.Dp,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )
        Surface(
            modifier = Modifier
                .align(alignment)
                .fillMaxHeight()
                .width(panelWidth),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
            ) {
                content()
            }
        }
    }
}

@Composable
private fun CoreBottomBar(shell: ShellSummary, onSelectTab: (CoreTab) -> Unit) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        CoreTab.entries.forEach { tab ->
            val badge = when (tab) {
                CoreTab.INBOX -> shell.inboxBadge
                CoreTab.TASKS -> shell.tasksBadge
                CoreTab.ME -> null
            }
            NavigationBarItem(
                selected = shell.coreTab == tab,
                onClick = { onSelectTab(tab) },
                icon = {
                    if (badge != null && badge > 0) {
                        BadgedBox(badge = { Badge { Text(badge.toString()) } }) {
                            Text(text = tab.iconGlyph, style = MaterialTheme.typography.titleMedium)
                        }
                    } else {
                        Text(text = tab.iconGlyph, style = MaterialTheme.typography.titleMedium)
                    }
                },
                label = { Text(tab.label) },
                alwaysShowLabel = true
            )
        }
    }
}
