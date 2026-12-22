package dev.auralink.ui.shell

enum class SidebarSlot {
    LEFT_NAV,
    RIGHT_BLOCK
}

enum class WorkbenchSlot(val parentCore: CoreTab, val maxCards: Int) {
    INBOX_AFTER_APPROVALS(CoreTab.INBOX, 2),
    TASKS_BEFORE_LIST(CoreTab.TASKS, 2),
    ME_AFTER_TOOLS(CoreTab.ME, 3),
    TASK_DETAIL_AFTER_OVERVIEW(CoreTab.TASKS, 2)
}

enum class ToolSlot {
    ME_TOOLS,
    SIDEBAR_TOOLS
}

sealed interface FeatureEntry {
    val order: Int

    data class SidebarNav(
        val slot: SidebarSlot,
        val label: String,
        override val order: Int = 100,
        /** 模块内子路径（如 pet 的 house/expression/settings）；空串表示模块默认页。 */
        val subPath: String = ""
    ) : FeatureEntry

    data class WorkbenchCard(
        val slot: WorkbenchSlot,
        val title: String,
        override val order: Int = 100
    ) : FeatureEntry

    data class ToolRow(
        val slot: ToolSlot,
        val label: String,
        override val order: Int = 100
    ) : FeatureEntry
}

data class FeatureRoute(
    val basePath: String = "/ext",
    val hasDetailRoutes: Boolean = false,
    /** 模块默认子路径（如 pet → house）；空时由页面自行决定默认页。 */
    val defaultSubPath: String? = null
)

data class FeatureModule(
    val id: String,
    val title: String,
    val icon: String? = null,
    val parentCore: CoreTab,
    val order: Int = 100,
    val requiredCapabilities: List<String> = emptyList(),
    val requiresWriteScope: Boolean = false,
    val entries: List<FeatureEntry> = emptyList(),
    val route: FeatureRoute = FeatureRoute(),
    /** 扩展子路由标题（如 house → 宠物小屋）；未登记时回退模块标题。 */
    val pageTitles: Map<String, String> = emptyMap()
)

sealed interface Availability {
    data object Available : Availability
    data class Unavailable(val reason: String) : Availability
}

data class RegisteredSidebarEntry(
    val module: FeatureModule,
    val entry: FeatureEntry.SidebarNav,
    val availability: Availability
)

data class RegisteredWorkbenchCard(
    val module: FeatureModule,
    val entry: FeatureEntry.WorkbenchCard,
    val availability: Availability
)

sealed interface RouteResolution {
    data class Core(val route: Route) : RouteResolution
    data class Extension(val module: FeatureModule, val subPath: String) : RouteResolution
    data class Unavailable(val module: FeatureModule, val reason: String) : RouteResolution
    data class NotFound(val path: String) : RouteResolution
}

class FeatureRegistry(val modules: List<FeatureModule> = emptyList()) {
    private val moduleIndex: Map<String, FeatureModule>

    init {
        val index = LinkedHashMap<String, FeatureModule>()
        for (module in modules) {
            require(module.id.matches(MODULE_ID_REGEX)) {
                "Invalid feature module id: ${module.id}"
            }
            require(!index.containsKey(module.id)) {
                "Duplicate feature module id: ${module.id}"
            }
            index[module.id] = module
        }
        moduleIndex = index
    }

    fun module(id: String): FeatureModule? = moduleIndex[id]

    fun moduleFor(route: Route): FeatureModule? =
        when (route) {
            is Route.Extension -> module(route.moduleId)
            else -> null
        }

    fun availability(
        module: FeatureModule,
        capabilityStatus: Map<String, String> = emptyMap(),
        writeScope: Boolean = true
    ): Availability {
        for (capability in module.requiredCapabilities) {
            val status = capabilityStatus[capability]
                ?: return Availability.Unavailable("CAPABILITY_UNAVAILABLE")
            if (status != "ready") {
                return Availability.Unavailable("CAPABILITY_NOT_READY:$capability:$status")
            }
        }
        if (module.requiresWriteScope && !writeScope) {
            return Availability.Unavailable("WRITE_SCOPE_REQUIRED")
        }
        return Availability.Available
    }

    fun sidebarEntries(
        slot: SidebarSlot,
        capabilityStatus: Map<String, String> = emptyMap(),
        writeScope: Boolean = true
    ): List<RegisteredSidebarEntry> =
        modules
            .flatMap { module ->
                module.entries
                    .filterIsInstance<FeatureEntry.SidebarNav>()
                    .filter { it.slot == slot }
                    .map { entry ->
                        RegisteredSidebarEntry(
                            module = module,
                            entry = entry,
                            availability = availability(module, capabilityStatus, writeScope)
                        )
                    }
            }
            .sortedWith(
                compareBy(
                    { it.entry.order },
                    { it.module.order },
                    { it.module.id },
                    { it.entry.label }
                )
            )

    fun workbenchCards(
        slot: WorkbenchSlot,
        capabilityStatus: Map<String, String> = emptyMap(),
        writeScope: Boolean = true
    ): List<RegisteredWorkbenchCard> =
        modules
            .flatMap { module ->
                module.entries
                    .filterIsInstance<FeatureEntry.WorkbenchCard>()
                    .filter { it.slot == slot }
                    .map { entry ->
                        RegisteredWorkbenchCard(
                            module = module,
                            entry = entry,
                            availability = availability(module, capabilityStatus, writeScope)
                        )
                    }
            }
            .sortedWith(
                compareBy(
                    { it.entry.order },
                    { it.module.order },
                    { it.module.id },
                    { it.entry.title }
                )
            )
            .take(slot.maxCards)

    fun resolve(
        route: Route,
        capabilityStatus: Map<String, String> = emptyMap(),
        writeScope: Boolean = true
    ): RouteResolution =
        when (route) {
            is Route.Extension -> {
                val module = module(route.moduleId)
                if (module == null) {
                    RouteResolution.NotFound(route.path)
                } else {
                    when (val state = availability(module, capabilityStatus, writeScope)) {
                        is Availability.Available ->
                            RouteResolution.Extension(module, route.subPath)

                        is Availability.Unavailable ->
                            RouteResolution.Unavailable(module, state.reason)
                    }
                }
            }

            is Route.NotFound -> RouteResolution.NotFound(route.path)
            else -> RouteResolution.Core(route)
        }

    fun coreTabFor(route: Route): CoreTab = moduleFor(route)?.parentCore ?: route.coreTab

    companion object {
        private val MODULE_ID_REGEX = Regex("^[a-z][a-z0-9-]{0,31}$")

        val EMPTY = FeatureRegistry(emptyList())
    }
}
