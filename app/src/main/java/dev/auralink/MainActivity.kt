package dev.auralink

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.auralink.data.FrontMode
import dev.auralink.data.HostUrl
import dev.auralink.ui.Connection
import dev.auralink.ui.ConnectScreen
import dev.auralink.ui.AuraLinkTheme
import dev.auralink.ui.HomeScreen
import dev.auralink.ui.Screen
import dev.auralink.ui.WebScreen
import dev.auralink.ui.AuraLinkViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: AuraLinkViewModel = viewModel()
            val state by viewModel.state.collectAsState()
            val style = when (state.themeMode) {
                dev.auralink.data.ThemeMode.LIGHT -> dev.auralink.ui.WbThemeStyle.LIGHT
                dev.auralink.data.ThemeMode.DARK -> dev.auralink.ui.WbThemeStyle.DARK
                dev.auralink.data.ThemeMode.HIGH_CONTRAST -> dev.auralink.ui.WbThemeStyle.HIGH_CONTRAST
                dev.auralink.data.ThemeMode.BRAND -> dev.auralink.ui.WbThemeStyle.BRAND
                dev.auralink.data.ThemeMode.PAPER -> dev.auralink.ui.WbThemeStyle.PAPER
                dev.auralink.data.ThemeMode.SYSTEM -> dev.auralink.ui.WbThemeStyle.fromSystem(androidx.compose.foundation.isSystemInDarkTheme())
            }
            LaunchedEffect(style) {
                val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                c.isAppearanceLightStatusBars = !style.isDark
                c.isAppearanceLightNavigationBars = !style.isDark
            }
            AuraLinkTheme(style = style) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    when (state.screen) {
                        Screen.Connect -> ConnectScreen(
                            state = state,
                            onUrlChange = viewModel::onUrlChange,
                            onTokenChange = viewModel::onTokenChange,
                            onConnect = viewModel::connect,
                            onAddLine = viewModel::openLineEditor,
                            onEditLine = viewModel::editLine,
                            onLineUrlChange = viewModel::onLineUrlChange,
                            onLineLabelChange = viewModel::onLineLabelChange,
                            onLinePriorityChange = viewModel::onLinePriorityChange,
                            onSaveLine = viewModel::saveLineDraft,
                            onCloseLineEditor = viewModel::closeLineEditor,
                            onRemoveLine = viewModel::removeLine,
                            onRetryLine = viewModel::retryLine,
                            onUseLine = viewModel::useLine
                        )

                        Screen.Home -> if (state.frontMode == FrontMode.HOST_WEB) {
                            val hostUrl = (state.connection as? Connection.Connected)?.hostUrl
                                ?: state.urlInput
                            // 换线路若同源（scheme+host+端口）变了，销毁并重建 WebView，不沿用旧源 cookie。
                            key(HostUrl.origin(hostUrl)) {
                                WebScreen(
                                    url = hostUrl,
                                    title = "DSH 原生 Web",
                                    onExit = { viewModel.switchFrontMode(FrontMode.NATIVE) }
                                )
                            }
                        } else {
                            HomeScreen(
                            state = state,
                            onRefresh = viewModel::refresh,
                            onSwitchHost = viewModel::switchHost,
                            onEditConnection = viewModel::editConnection,
                            onDisconnect = viewModel::disconnect,
                            onSelectTab = viewModel::selectTab,
                            onRetryInbox = viewModel::loadInbox,
                            onRetryTasks = viewModel::loadTasks,
                            onLoadMoreTasks = viewModel::loadMoreTasks,
                            onOpenTask = viewModel::openTask,
                            onCloseTask = viewModel::closeTask,
                            onOpenDispatch = viewModel::openDispatch,
                            onCloseDispatch = viewModel::closeDispatch,
                            onDispatchGoalChange = viewModel::onDispatchGoalChange,
                            onSetDispatchMode = viewModel::setDispatchMode,
                            onDispatchFieldChange = viewModel::onDispatchFieldChange,
                            onRequestDispatchConfirm = viewModel::requestDispatchConfirm,
                            onCancelDispatchConfirm = viewModel::cancelDispatchConfirm,
                            onConfirmDispatch = viewModel::confirmDispatch,
                            onDismissDispatchReceipt = viewModel::dismissDispatchReceipt,
                            onRequestTaskAction = viewModel::requestTaskAction,
                            onRequestApprovalDecision = viewModel::requestApprovalDecision,
                            onRetryApprovals = viewModel::loadApprovals,
                            onToggleApproval = viewModel::toggleApproval,
                            onApprovalReasonChange = viewModel::onApprovalReasonChange,
                            onOpenAudit = viewModel::openAudit,
                            onCloseAudit = viewModel::closeAudit,
                            onRetryAudit = viewModel::loadAudit,
                            onBackendUrlChange = viewModel::onBackendUrlChange,
                            onCheckBackendHealth = viewModel::checkBackendHealth,
                            onCancelWrite = viewModel::cancelWrite,
                            onConfirmWrite = viewModel::confirmWrite,
                            onDismissWrite = viewModel::dismissWrite,
                            onSwitchFrontMode = viewModel::switchFrontMode,
                            onChatTextChange = viewModel::onChatTextChange,
                            onSendChat = viewModel::sendChat,
                            onFlushOutbox = viewModel::flushOutbox,
                            onNavigateBack = viewModel::navigateBack,
                            onOpenRoute = viewModel::openRoute,
                            onOpenBackendHealth = viewModel::openBackendHealth,
                            onToggleLeftSidebar = viewModel::toggleLeftSidebar,
                            onToggleMediumLeftSidebar = viewModel::toggleMediumLeftSidebar,
                            onToggleRightSidebar = viewModel::toggleRightSidebar,
                            registry = dev.auralink.ui.AppFeatures.registry,
                            onPetNameChange = viewModel::setPetName,
                            onPetSkinChange = viewModel::setPetSkin,
                            onRefreshPet = viewModel::refreshPetData,
                            onRefreshMemory = viewModel::loadMemory,
                            onDismissLineNotice = viewModel::dismissLineNotice,
                            onParkInstall = viewModel::installPark,
                            onParkOpen = viewModel::openPark,
                            onParkUninstall = viewModel::uninstallPark,
                            onParkRefresh = viewModel::refreshParkState,
                            onRefreshAgents = viewModel::loadAgents,
                            onRefreshProjects = viewModel::loadProjects,
                            onRefreshMaintenance = viewModel::loadMaintenance,
                            onSetThemeMode = viewModel::setThemeMode,
                            onRefreshChats = viewModel::loadChats,
                            onRefreshFeedback = viewModel::loadFeedback,
                            onSubmitFeedback = viewModel::submitFeedback,
                            onOpenFeedbackDetail = viewModel::loadFeedbackDetail,
                            onExportDiagnostics = viewModel::exportDiagnostics,
                            onRefreshNotifications = viewModel::loadNotifications,
                            onAddComment = viewModel::addFeedbackComment,
                            onRefreshKnowledge = viewModel::loadKnowledge,
                            onOpenKnowledgeDetail = viewModel::loadKnowledgeDetail,
                            onOpenKnowledgeDocs = viewModel::loadKnowledgeDocuments,
                            onOpenProjectDetail = viewModel::loadProjectDetail,
                            onOpenAgentDetail = viewModel::loadAgentDetail,
                            onRefreshPlugins = viewModel::loadPlugins,
                            onRefreshBackups = viewModel::loadBackups,
                            onRefreshSecurity = viewModel::loadSecurity,
                            onSetFeaturePreset = viewModel::setFeaturePreset,
                            onToggleFeature = viewModel::toggleFeature,
                            onLoadFiles = viewModel::loadFiles,
                            onLoadFileContent = viewModel::loadFileContent,
                            onRefreshLibrary = viewModel::loadLibrary,
                            onChooseParkRoot = viewModel::chooseParkRoot,
                            onUpdateMemory = { item, text -> viewModel.updateMemory(item.id, text, item.version ?: 0) },
                            onImportMemories = viewModel::importMemories,
                            onLoadMemoryPolicies = viewModel::loadMemoryPolicies,
                            onSaveMemoryPolicies = viewModel::saveMemoryPolicies,
                            onMergeMemories = { targetId, ver, absorb -> viewModel.mergeMemory(targetId, ver, absorb) },
                            onCallDshApi = viewModel::callDshApi,
                            onUploadAttachment = viewModel::uploadAttachment,
                            onLoadDshNamespaces = viewModel::loadDshApiNamespaces,
                            onLoadNotifSettings = viewModel::loadNotificationSettings,
                            onSaveNotifSettings = viewModel::saveNotificationSettings
                            )
                        }
                    }
                }
            }
        }
    }
}
