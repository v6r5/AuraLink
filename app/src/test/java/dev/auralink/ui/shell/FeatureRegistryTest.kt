package dev.auralink.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureRegistryTest {
    private fun assertIllegalArgument(block: () -> Unit): IllegalArgumentException {
        try {
            block()
        } catch (error: IllegalArgumentException) {
            return error
        }
        throw AssertionError("Expected IllegalArgumentException")
    }

    private fun module(
        id: String,
        title: String = "模块 $id",
        parentCore: CoreTab = CoreTab.ME,
        order: Int = 100,
        requiredCapabilities: List<String> = emptyList(),
        requiresWriteScope: Boolean = false,
        entries: List<FeatureEntry> = emptyList()
    ) = FeatureModule(
        id = id,
        title = title,
        icon = "◆",
        parentCore = parentCore,
        order = order,
        requiredCapabilities = requiredCapabilities,
        requiresWriteScope = requiresWriteScope,
        entries = entries
    )

    // ---- init / registry basics ----

    @Test
    fun emptyRegistry() {
        assertTrue(FeatureRegistry.EMPTY.modules.isEmpty())
        assertNull(FeatureRegistry.EMPTY.module("demo"))
        assertNull(FeatureRegistry.EMPTY.moduleFor(Route.Extension("demo")))
        assertEquals(emptyList<RegisteredSidebarEntry>(), FeatureRegistry.EMPTY.sidebarEntries(SidebarSlot.LEFT_NAV))
        assertEquals(emptyList<RegisteredWorkbenchCard>(), FeatureRegistry.EMPTY.workbenchCards(WorkbenchSlot.ME_AFTER_TOOLS))
        assertEquals(
            RouteResolution.NotFound("/ext/demo"),
            FeatureRegistry.EMPTY.resolve(Route.Extension("demo"))
        )
    }

    @Test
    fun defaultConstructorIsEmpty() {
        assertTrue(FeatureRegistry().modules.isEmpty())
    }

    @Test
    fun invalidIdRejectedWithFeatureModuleMessage() {
        val invalidIds = listOf(
            "",
            "Demo",
            "1demo",
            "-demo",
            "de_mo",
            "de mo",
            "a".repeat(33),
            "demo!"
        )
        for (id in invalidIds) {
            val error = assertIllegalArgument { FeatureRegistry(listOf(module(id))) }
            assertTrue("非法 id=$id 的报错文案应包含 feature module", error.message.orEmpty().contains("feature module"))
        }
    }

    @Test
    fun validIdsAccepted() {
        val ids = listOf("a", "demo", "demo-1", "a-b-c", "a" + "b".repeat(31))
        val registry = FeatureRegistry(ids.map { module(it) })
        assertEquals(ids, registry.modules.map { it.id })
        assertEquals("a", registry.module("a")?.id)
    }

    @Test
    fun duplicateIdRejectedWithFeatureModuleMessage() {
        val error = assertIllegalArgument {
            FeatureRegistry(listOf(module("demo", order = 1), module("demo", order = 2)))
        }
        assertTrue(error.message.orEmpty().contains("feature module"))
        assertTrue(error.message.orEmpty().contains("demo"))
    }

    // ---- availability ----

    @Test
    fun availabilityAllReasons() {
        val registry = FeatureRegistry.EMPTY
        val noRequirement = module("plain")
        assertEquals(Availability.Available, registry.availability(noRequirement))

        val needsCap = module("needs-cap", requiredCapabilities = listOf("memory.read", "memory.write"))
        assertEquals(
            "缺失能力",
            Availability.Unavailable("CAPABILITY_UNAVAILABLE"),
            registry.availability(needsCap, mapOf("memory.read" to "ready"))
        )
        assertEquals(
            "首个缺失的能力优先",
            Availability.Unavailable("CAPABILITY_UNAVAILABLE"),
            registry.availability(needsCap, emptyMap())
        )
        assertEquals(
            "能力非 ready",
            Availability.Unavailable("CAPABILITY_NOT_READY:memory.read:denied"),
            registry.availability(needsCap, mapOf("memory.read" to "denied", "memory.write" to "ready"))
        )
        assertEquals(
            "能力按顺序校验，先报前一个",
            Availability.Unavailable("CAPABILITY_NOT_READY:memory.read:denied"),
            registry.availability(needsCap, mapOf("memory.read" to "denied", "memory.write" to "pending"))
        )
        assertEquals(
            "能力全部 ready",
            Availability.Available,
            registry.availability(needsCap, mapOf("memory.read" to "ready", "memory.write" to "ready"))
        )

        val writeOnly = module("writer", requiresWriteScope = true)
        assertEquals(
            "只读 scope 被拒",
            Availability.Unavailable("WRITE_SCOPE_REQUIRED"),
            registry.availability(writeOnly, writeScope = false)
        )
        assertEquals(Availability.Available, registry.availability(writeOnly, writeScope = true))

        val both = module("both", requiredCapabilities = listOf("cap"), requiresWriteScope = true)
        assertEquals(
            "缺能力优先于写 scope",
            Availability.Unavailable("CAPABILITY_UNAVAILABLE"),
            registry.availability(both, writeScope = false)
        )
        assertEquals(
            "能力未就绪优先于写 scope",
            Availability.Unavailable("CAPABILITY_NOT_READY:cap:pending"),
            registry.availability(both, mapOf("cap" to "pending"), writeScope = false)
        )
        assertEquals(
            "能力 ready 后检查写 scope",
            Availability.Unavailable("WRITE_SCOPE_REQUIRED"),
            registry.availability(both, mapOf("cap" to "ready"), writeScope = false)
        )
        assertEquals(
            "全部满足",
            Availability.Available,
            registry.availability(both, mapOf("cap" to "ready"), writeScope = true)
        )
    }

    // ---- sidebarEntries ----

    @Test
    fun sidebarEntriesFilterBySlotAndSort() {
        val moduleB = module(
            id = "beta",
            order = 1,
            entries = listOf(
                FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "B-20", order = 20),
                FeatureEntry.SidebarNav(SidebarSlot.RIGHT_BLOCK, "B-right", order = 1)
            )
        )
        val moduleA = module(
            id = "alpha",
            order = 1,
            entries = listOf(
                FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "A-20b", order = 20),
                FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "A-20a", order = 20),
                FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "A-5", order = 5),
                FeatureEntry.WorkbenchCard(WorkbenchSlot.ME_AFTER_TOOLS, "卡片", order = 1),
                FeatureEntry.ToolRow(ToolSlot.ME_TOOLS, "工具", order = 1)
            )
        )
        val moduleC = module(
            id = "gamma",
            order = 0,
            entries = listOf(
                FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "C-100", order = 100),
                FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "C-1", order = 1)
            )
        )
        val registry = FeatureRegistry(listOf(moduleB, moduleA, moduleC))

        val entries = registry.sidebarEntries(SidebarSlot.LEFT_NAV)
        assertEquals(
            listOf("C-1", "A-5", "A-20a", "A-20b", "B-20", "C-100"),
            entries.map { it.entry.label }
        )
        assertTrue(entries.all { it.entry.slot == SidebarSlot.LEFT_NAV })
        assertTrue(entries.all { it.availability == Availability.Available })
        assertEquals("gamma", entries.first().module.id)

        val right = registry.sidebarEntries(SidebarSlot.RIGHT_BLOCK)
        assertEquals(listOf("B-right"), right.map { it.entry.label })
    }

    @Test
    fun sidebarEntriesDoNotTruncateAndCarryAvailability() {
        val entries = (1..30).map { FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "项$it", order = it) }
        val needsCap = module(
            id = "needs-cap",
            requiredCapabilities = listOf("cap"),
            entries = entries
        )
        val registry = FeatureRegistry(listOf(needsCap))
        val result = registry.sidebarEntries(SidebarSlot.LEFT_NAV, mapOf("cap" to "pending"))
        assertEquals(30, result.size)
        assertTrue(result.all { it.availability == Availability.Unavailable("CAPABILITY_NOT_READY:cap:pending") })
    }

    // ---- workbenchCards ----

    @Test
    fun workbenchCardsFilterSortAndTruncate() {
        val alpha = module(
            id = "alpha",
            order = 2,
            entries = listOf(
                FeatureEntry.WorkbenchCard(WorkbenchSlot.TASKS_BEFORE_LIST, "A-10", order = 10),
                FeatureEntry.WorkbenchCard(WorkbenchSlot.TASKS_BEFORE_LIST, "A-20", order = 20),
                FeatureEntry.WorkbenchCard(WorkbenchSlot.INBOX_AFTER_APPROVALS, "A-inbox", order = 1)
            )
        )
        val beta = module(
            id = "beta",
            order = 1,
            entries = listOf(
                FeatureEntry.WorkbenchCard(WorkbenchSlot.TASKS_BEFORE_LIST, "B-10", order = 10),
                FeatureEntry.WorkbenchCard(WorkbenchSlot.TASKS_BEFORE_LIST, "B-5", order = 5)
            )
        )
        val gamma = module(
            id = "gamma",
            order = 1,
            entries = listOf(
                FeatureEntry.WorkbenchCard(WorkbenchSlot.TASKS_BEFORE_LIST, "G-10b", order = 10),
                FeatureEntry.WorkbenchCard(WorkbenchSlot.TASKS_BEFORE_LIST, "G-10a", order = 10)
            )
        )
        val registry = FeatureRegistry(listOf(alpha, beta, gamma))

        val cards = registry.workbenchCards(WorkbenchSlot.TASKS_BEFORE_LIST)
        assertEquals(
            "按 entry.order、module.order、module.id、entry.title 排序后截断到 maxCards=2",
            listOf("B-5", "B-10"),
            cards.map { it.entry.title }
        )
        assertEquals(2, WorkbenchSlot.TASKS_BEFORE_LIST.maxCards)
        assertTrue(cards.all { it.entry.slot == WorkbenchSlot.TASKS_BEFORE_LIST })

        val inbox = registry.workbenchCards(WorkbenchSlot.INBOX_AFTER_APPROVALS)
        assertEquals(listOf("A-inbox"), inbox.map { it.entry.title })
    }

    @Test
    fun workbenchCardsTieBreakByOrderIdAndTitle() {
        val alpha = module(
            id = "alpha",
            order = 1,
            entries = listOf(
                FeatureEntry.WorkbenchCard(WorkbenchSlot.ME_AFTER_TOOLS, "b", order = 10),
                FeatureEntry.WorkbenchCard(WorkbenchSlot.ME_AFTER_TOOLS, "a", order = 10)
            )
        )
        val beta = module(
            id = "beta",
            order = 2,
            entries = listOf(FeatureEntry.WorkbenchCard(WorkbenchSlot.ME_AFTER_TOOLS, "x", order = 10))
        )
        val gamma = module(
            id = "gamma",
            order = 1,
            entries = listOf(
                FeatureEntry.WorkbenchCard(WorkbenchSlot.ME_AFTER_TOOLS, "c", order = 5),
                FeatureEntry.WorkbenchCard(WorkbenchSlot.ME_AFTER_TOOLS, "d", order = 10)
            )
        )
        val registry = FeatureRegistry(listOf(alpha, beta, gamma))

        val cards = registry.workbenchCards(WorkbenchSlot.ME_AFTER_TOOLS)
        assertEquals(
            "先按 entry.order，再按 module.order/module.id，再按 title，最后取 3 张",
            listOf("c", "a", "b"),
            cards.map { it.entry.title }
        )
    }

    @Test
    fun workbenchCardsRespectMaxCardsPerSlot() {
        val meCards = (1..6).map { FeatureEntry.WorkbenchCard(WorkbenchSlot.ME_AFTER_TOOLS, "卡$it", order = it) }
        val detailCards = (1..6).map {
            FeatureEntry.WorkbenchCard(WorkbenchSlot.TASK_DETAIL_AFTER_OVERVIEW, "详$it", order = it)
        }
        val inboxCards = (1..6).map {
            FeatureEntry.WorkbenchCard(WorkbenchSlot.INBOX_AFTER_APPROVALS, "收$it", order = it)
        }
        val registry = FeatureRegistry(
            listOf(
                module(
                    id = "big",
                    requiresWriteScope = true,
                    entries = meCards + detailCards + inboxCards
                )
            )
        )

        val me = registry.workbenchCards(WorkbenchSlot.ME_AFTER_TOOLS, writeScope = false)
        assertEquals(3, me.size)
        assertEquals(listOf("卡1", "卡2", "卡3"), me.map { it.entry.title })
        assertTrue(me.all { it.availability == Availability.Unavailable("WRITE_SCOPE_REQUIRED") })

        assertEquals(2, registry.workbenchCards(WorkbenchSlot.TASK_DETAIL_AFTER_OVERVIEW).size)
        assertEquals(2, registry.workbenchCards(WorkbenchSlot.INBOX_AFTER_APPROVALS).size)
        assertEquals(2, WorkbenchSlot.TASK_DETAIL_AFTER_OVERVIEW.maxCards)
        assertEquals(3, WorkbenchSlot.ME_AFTER_TOOLS.maxCards)
    }

    // ---- resolve ----

    @Test
    fun resolveCoreRoutes() {
        val registry = FeatureRegistry(listOf(module("demo")))
        val inbox = Route.Inbox("重要")
        assertEquals(RouteResolution.Core(inbox), registry.resolve(inbox))
        assertEquals(RouteResolution.Core(Route.Tasks()), registry.resolve(Route.Tasks()))
        assertEquals(RouteResolution.Core(Route.TaskDetail("t-1")), registry.resolve(Route.TaskDetail("t-1")))
        assertEquals(RouteResolution.Core(Route.Me), registry.resolve(Route.Me))
        assertEquals(RouteResolution.Core(Route.Audit), registry.resolve(Route.Audit))
        assertEquals(RouteResolution.Core(Route.BackendHealth), registry.resolve(Route.BackendHealth))
    }

    @Test
    fun resolveExtensionRoute() {
        val demo = module("demo")
        val registry = FeatureRegistry(listOf(demo))
        assertEquals(
            RouteResolution.Extension(demo, ""),
            registry.resolve(Route.Extension("demo"))
        )
        assertEquals(
            RouteResolution.Extension(demo, "a/b"),
            registry.resolve(Route.Extension("demo", "a/b"))
        )
    }

    @Test
    fun resolveExtensionUnavailable() {
        val needsCap = module("needs-cap", requiredCapabilities = listOf("cap"))
        val writer = module("writer", requiresWriteScope = true)
        val registry = FeatureRegistry(listOf(needsCap, writer))

        assertEquals(
            RouteResolution.Unavailable(needsCap, "CAPABILITY_UNAVAILABLE"),
            registry.resolve(Route.Extension("needs-cap"))
        )
        assertEquals(
            RouteResolution.Unavailable(needsCap, "CAPABILITY_NOT_READY:cap:pending"),
            registry.resolve(Route.Extension("needs-cap", "a/b"), mapOf("cap" to "pending"))
        )
        assertEquals(
            RouteResolution.Unavailable(writer, "WRITE_SCOPE_REQUIRED"),
            registry.resolve(Route.Extension("writer"), writeScope = false)
        )
        assertEquals(
            RouteResolution.Extension(writer, ""),
            registry.resolve(Route.Extension("writer"), writeScope = true)
        )
    }

    @Test
    fun resolveNotFoundCases() {
        val registry = FeatureRegistry(listOf(module("demo")))
        assertEquals(
            "未注册模块返回扩展路径",
            RouteResolution.NotFound("/ext/missing/a/b"),
            registry.resolve(Route.Extension("missing", "a/b"))
        )
        assertEquals(
            RouteResolution.NotFound("/whatever"),
            registry.resolve(Route.NotFound("/whatever"))
        )
    }

    // ---- module lookups / coreTabFor ----

    @Test
    fun moduleForOnlyMatchesExtension() {
        val demo = module("demo")
        val registry = FeatureRegistry(listOf(demo))
        assertEquals(demo, registry.module("demo"))
        assertNull(registry.module("missing"))
        assertEquals(demo, registry.moduleFor(Route.Extension("demo", "a")))
        assertNull(registry.moduleFor(Route.Inbox()))
        assertNull(registry.moduleFor(Route.Tasks()))
        assertNull(registry.moduleFor(Route.Me))
        assertNull(registry.moduleFor(Route.TaskDetail("demo")))
        assertNull(registry.moduleFor(Route.NotFound("/ext/demo")))
    }

    @Test
    fun coreTabForUsesModuleParentCoreOverride() {
        val tasksModule = module("task-mod", parentCore = CoreTab.TASKS)
        val inboxModule = module("inbox-mod", parentCore = CoreTab.INBOX)
        val registry = FeatureRegistry(listOf(tasksModule, inboxModule))

        assertEquals(
            "扩展路由默认属于 ME，但模块 parentCore 覆盖为 TASKS",
            CoreTab.TASKS,
            registry.coreTabFor(Route.Extension("task-mod"))
        )
        assertEquals("路由自身仍归属 ME", CoreTab.ME, Route.Extension("task-mod").coreTab)
        assertEquals(CoreTab.INBOX, registry.coreTabFor(Route.Extension("inbox-mod", "a/b")))
        assertEquals(
            "未注册扩展回落路由自身 coreTab",
            CoreTab.ME,
            registry.coreTabFor(Route.Extension("missing"))
        )
        assertEquals(CoreTab.TASKS, registry.coreTabFor(Route.TaskDetail("t-1")))
        assertEquals(CoreTab.INBOX, registry.coreTabFor(Route.Inbox()))
        assertEquals(CoreTab.ME, registry.coreTabFor(Route.Audit))
        assertEquals(CoreTab.INBOX, registry.coreTabFor(Route.NotFound("/nope")))
    }
}
