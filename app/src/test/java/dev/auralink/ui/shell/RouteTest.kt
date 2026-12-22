package dev.auralink.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteTest {
    // ---- CoreTab ----

    @Test
    fun coreTabMetadataAndFallback() {
        assertEquals(0, CoreTab.INBOX.index)
        assertEquals("收件箱", CoreTab.INBOX.label)
        assertEquals("/inbox", CoreTab.INBOX.rootPath)
        assertEquals("▣", CoreTab.INBOX.iconGlyph)
        assertEquals(listOf(CoreTab.INBOX, CoreTab.TASKS, CoreTab.ME), CoreTab.entries)

        assertEquals(CoreTab.INBOX, CoreTab.fromIndex(0))
        assertEquals(CoreTab.TASKS, CoreTab.fromIndex(1))
        assertEquals(CoreTab.ME, CoreTab.fromIndex(2))
        assertEquals("越界回落到收件箱", CoreTab.INBOX, CoreTab.fromIndex(-1))
        assertEquals("越界回落到收件箱", CoreTab.INBOX, CoreTab.fromIndex(99))
    }

    @Test
    fun coreTabRootRoutes() {
        assertEquals(Route.Inbox(), CoreTab.INBOX.rootRoute)
        assertEquals(Route.Tasks(), CoreTab.TASKS.rootRoute)
        assertEquals(Route.Me, CoreTab.ME.rootRoute)
    }

    // ---- Route path ----

    @Test
    fun routePathsEncodeParameters() {
        assertEquals("/inbox", Route.Inbox().path)
        assertEquals("/inbox?filter=a%20b", Route.Inbox("a b").path)
        assertEquals("/tasks", Route.Tasks().path)
        assertEquals("/tasks?status=in_progress", Route.Tasks("in_progress").path)
        assertEquals("/me", Route.Me.path)
        assertEquals("/tasks/t-1", Route.TaskDetail("t-1").path)
        assertEquals("/ops/audit", Route.Audit.path)
        assertEquals("/ops/backend-health", Route.BackendHealth.path)
        assertEquals("/ext/demo", Route.Extension("demo").path)
        assertEquals("/ext/demo/a/b", Route.Extension("demo", "a/b").path)
        assertEquals("/ext/demo/a%20b/c%20d", Route.Extension("demo", "/a b//c d/").path)
    }

    @Test
    fun routeCoreTabs() {
        assertEquals(CoreTab.INBOX, Route.Inbox().coreTab)
        assertEquals(CoreTab.TASKS, Route.Tasks().coreTab)
        assertEquals(CoreTab.TASKS, Route.TaskDetail("t-1").coreTab)
        assertEquals(CoreTab.ME, Route.Me.coreTab)
        assertEquals(CoreTab.ME, Route.Audit.coreTab)
        assertEquals(CoreTab.ME, Route.BackendHealth.coreTab)
        assertEquals(CoreTab.ME, Route.Extension("demo").coreTab)
        assertEquals(CoreTab.INBOX, Route.NotFound("/nope").coreTab)
    }

    // ---- RouteCodec ----

    @Test
    fun encodeDecodeSegmentRoundTrip() {
        assertEquals("hello", RouteCodec.encodeSegment("hello"))
        assertEquals("a%20b", RouteCodec.encodeSegment("a b"))
        assertEquals("a%2Bb", RouteCodec.encodeSegment("a+b"))
        assertEquals("%E4%BB%BB%E5%8A%A1%201", RouteCodec.encodeSegment("任务 1"))
        assertEquals("a b", RouteCodec.decodeSegment("a%20b"))
        assertEquals("任务 1", RouteCodec.decodeSegment(RouteCodec.encodeSegment("任务 1")))
    }

    @Test
    fun decodeMalformedSegmentReturnsOriginal() {
        assertEquals("bad%ZZ", RouteCodec.decodeSegment("bad%ZZ"))
    }

    // ---- RouteCodec.parse ----

    @Test
    fun parseEmptyAndRootPaths() {
        assertEquals(Route.Inbox(), RouteCodec.parse(""))
        assertEquals(Route.Inbox(), RouteCodec.parse("   "))
        assertEquals(Route.Inbox(), RouteCodec.parse("/"))
        assertEquals(Route.Inbox(), RouteCodec.parse("  /  "))
        assertEquals("根路径忽略 query", Route.Inbox(), RouteCodec.parse("/?filter=x"))
    }

    @Test
    fun parseInboxAndFilterQuery() {
        assertEquals(Route.Inbox(), RouteCodec.parse("/inbox"))
        assertEquals(Route.Inbox(), RouteCodec.parse("/inbox?filter="))
        assertEquals(Route.Inbox("待办"), RouteCodec.parse("/inbox?filter=%E5%BE%85%E5%8A%9E"))
        assertEquals(Route.Inbox("a b"), RouteCodec.parse("/inbox?filter=a%20b"))
        assertEquals(
            "parse 与 path 往返",
            Route.Inbox("a b"),
            RouteCodec.parse(Route.Inbox("a b").path)
        )
        assertEquals(
            "parse 与 path 往返（中文）",
            Route.Inbox("待办 清单"),
            RouteCodec.parse(Route.Inbox("待办 清单").path)
        )
    }

    @Test
    fun parseTasksAndStatusQuery() {
        assertEquals(Route.Tasks(), RouteCodec.parse("/tasks"))
        assertEquals(Route.Tasks(), RouteCodec.parse("/tasks?status="))
        assertEquals(Route.Tasks("in_progress"), RouteCodec.parse("/tasks?status=in_progress"))
        assertEquals(
            "parse 与 path 往返",
            Route.Tasks("进行中 的任务"),
            RouteCodec.parse(Route.Tasks("进行中 的任务").path)
        )
    }

    @Test
    fun parseTaskDetailEncodesAndDecodes() {
        assertEquals(Route.TaskDetail("t-1"), RouteCodec.parse("/tasks/t-1"))
        assertEquals(Route.TaskDetail("任务 1"), RouteCodec.parse("/tasks/%E4%BB%BB%E5%8A%A1%201"))
        assertEquals(
            "中文/空格 taskId 往返",
            Route.TaskDetail("任务 1/子项"),
            RouteCodec.parse(Route.TaskDetail("任务 1/子项").path)
        )
        assertEquals(
            "加号 taskId 往返",
            Route.TaskDetail("a+b"),
            RouteCodec.parse(Route.TaskDetail("a+b").path)
        )
        assertEquals("尾部斜杠按根任务页处理", Route.Tasks(), RouteCodec.parse("/tasks/"))
    }

    @Test
    fun parseMeAndOps() {
        assertEquals(Route.Me, RouteCodec.parse("/me"))
        assertEquals(Route.Audit, RouteCodec.parse("/ops/audit"))
        assertEquals(Route.Audit, RouteCodec.parse("/ops/audit?x=1"))
        assertEquals(Route.BackendHealth, RouteCodec.parse("/ops/backend-health"))
    }

    @Test
    fun parseExtensionAndSubPath() {
        assertEquals(Route.Extension("demo"), RouteCodec.parse("/ext/demo"))
        assertEquals(Route.Extension("demo", "a/b"), RouteCodec.parse("/ext/demo/a/b"))
        assertEquals(
            "子路径中文/空格往返",
            Route.Extension("demo", "项目/任务 1"),
            RouteCodec.parse(Route.Extension("demo", "项目/任务 1").path)
        )
        assertEquals(
            "空段被丢弃",
            Route.Extension("demo", "a/b"),
            RouteCodec.parse("/ext/demo/a//b/")
        )
        assertEquals(Route.Extension("demo"), RouteCodec.parse("/ext/demo/"))
    }

    @Test
    fun parseUnknownPathReturnsNotFound() {
        assertEquals(Route.NotFound("/nope"), RouteCodec.parse("/nope"))
        assertEquals("NotFound 使用不含 query 的原始 path", Route.NotFound("/nope"), RouteCodec.parse("/nope?a=1"))
        assertEquals(Route.NotFound("/ext"), RouteCodec.parse("/ext"))
        assertEquals(Route.NotFound("/ext/"), RouteCodec.parse("/ext/"))
        assertEquals(Route.NotFound("/ops"), RouteCodec.parse("/ops"))
        assertEquals(Route.NotFound("/ops/unknown"), RouteCodec.parse("/ops/unknown"))
    }

    @Test
    fun parseExtraSegmentsReturnsNotFound() {
        assertEquals(Route.NotFound("/inbox/extra"), RouteCodec.parse("/inbox/extra"))
        assertEquals(Route.NotFound("/tasks/a/b"), RouteCodec.parse("/tasks/a/b"))
        assertEquals(Route.NotFound("/me/extra"), RouteCodec.parse("/me/extra"))
        assertEquals(Route.NotFound("/ops/audit/extra"), RouteCodec.parse("/ops/audit/extra"))
        assertEquals(
            Route.NotFound("/tasks/%E4%BB%BB%E5%8A%A1/extra"),
            RouteCodec.parse("/tasks/%E4%BB%BB%E5%8A%A1/extra")
        )
    }

    @Test
    fun parseQueryRules() {
        assertEquals(
            "重复 key 取第一个",
            Route.Inbox("first"),
            RouteCodec.parse("/inbox?filter=first&filter=second")
        )
        assertEquals(
            "无等号的值按空串处理",
            Route.Inbox("x"),
            RouteCodec.parse("/inbox?flag&filter=x")
        )
        assertEquals(
            "忽略空 key 与空对",
            Route.Inbox("x"),
            RouteCodec.parse("/inbox?=bad&&filter=x")
        )
        assertEquals(
            "query 的 key/value 均解码",
            Route.Tasks("进行中"),
            RouteCodec.parse("/tasks?%73tatus=%E8%BF%9B%E8%A1%8C%E4%B8%AD")
        )
    }

    // ---- NavState ----

    @Test
    fun navGoPushesAndIgnoresSameRoute() {
        val start = NavState()
        val next = start.go(Route.TaskDetail("t-1"))
        assertEquals(Route.TaskDetail("t-1"), next.route)
        assertEquals(listOf<Route>(Route.Inbox()), next.backStack)

        val same = next.go(Route.TaskDetail("t-1"))
        assertEquals("相同路由不重复压栈", next, same)
        assertTrue(next.backStack === next.go(Route.TaskDetail("t-1")).backStack)

        val deeper = next.go(Route.Audit)
        assertEquals(Route.Audit, deeper.route)
        assertEquals(listOf(Route.Inbox(), Route.TaskDetail("t-1")), deeper.backStack)
    }

    @Test
    fun navGoKeepsOnlyLatest32InBackStack() {
        var state = NavState()
        for (i in 1..40) {
            state = state.go(Route.TaskDetail("t-$i"))
        }
        assertEquals(32, state.backStack.size)
        assertEquals(Route.TaskDetail("t-8"), state.backStack.first())
        assertEquals(Route.TaskDetail("t-39"), state.backStack.last())
        assertEquals(Route.TaskDetail("t-40"), state.route)
    }

    @Test
    fun navBackPopsAndFallsBackToCoreRoot() {
        val state = NavState(Route.Inbox()).go(Route.TaskDetail("t-1")).go(Route.Audit)
        val back1 = state.back()
        assertEquals(Route.TaskDetail("t-1"), back1.route)
        assertEquals(listOf<Route>(Route.Inbox()), back1.backStack)

        val back2 = back1.back()
        assertEquals(Route.Inbox(), back2.route)
        assertTrue(back2.backStack.isEmpty())

        val atRoot = back2.back()
        assertEquals("已在核心根时原样返回", back2, atRoot)
    }

    @Test
    fun navBackWithoutStackGoesToCoreRoot() {
        val state = NavState(Route.TaskDetail("t-1"))
        val back = state.back()
        assertEquals(Route.Tasks(), back.route)
        assertTrue(back.backStack.isEmpty())

        val meDetail = NavState(Route.Extension("demo", "a"))
        assertEquals(Route.Me, meDetail.back().route)
    }

    @Test
    fun navSelectTabClearsStack() {
        val state = NavState().go(Route.TaskDetail("t-1")).go(Route.Audit)
        val selected = state.selectTab(CoreTab.TASKS)
        assertEquals(Route.Tasks(), selected.route)
        assertTrue(selected.backStack.isEmpty())
        assertEquals(CoreTab.INBOX.rootRoute, state.selectTab(CoreTab.INBOX).route)
        assertEquals(Route.Me, state.selectTab(CoreTab.ME).route)
    }

    @Test
    fun navGoCoreClearsStack() {
        val state = NavState().go(Route.TaskDetail("t-1")).go(Route.Audit)
        val filtered = state.goCore(Route.Inbox("重要"))
        assertEquals(Route.Inbox("重要"), filtered.route)
        assertTrue(filtered.backStack.isEmpty())
        assertFalse("带筛选的核心根页不算子页，不拦截返回", filtered.canGoBack)
    }

    @Test
    fun navReplaceKeepsStack() {
        val state = NavState().go(Route.TaskDetail("t-1"))
        val replaced = state.replace(Route.TaskDetail("t-2"))
        assertEquals(Route.TaskDetail("t-2"), replaced.route)
        assertEquals(state.backStack, replaced.backStack)
    }

    @Test
    fun navCanGoBack() {
        assertFalse(NavState().canGoBack)
        assertFalse(NavState(Route.Tasks()).canGoBack)
        assertFalse(NavState(Route.Me).canGoBack)
        assertTrue("非核心根可返回", NavState(Route.TaskDetail("t-1")).canGoBack)
        assertFalse("带筛选的收件箱仍是核心根", NavState(Route.Inbox("x")).canGoBack)
        assertFalse("带状态筛选的任务页仍是核心根", NavState(Route.Tasks("running")).canGoBack)
        assertTrue("审计子页可返回", NavState(Route.Audit).canGoBack)
        assertTrue("后端健康子页可返回", NavState(Route.BackendHealth).canGoBack)
        assertTrue("有栈可返回", NavState(Route.Inbox(), listOf(Route.Audit)).canGoBack)
    }

    @Test
    fun parseAllQueryNormalizesToDefault() {
        assertEquals(Route.Inbox(), RouteCodec.parse("/inbox?filter=all"))
        assertEquals(Route.Tasks(), RouteCodec.parse("/tasks?status=all"))
        assertEquals(Route.Inbox("approval"), RouteCodec.parse("/inbox?filter=approval"))
        assertEquals(Route.Tasks("running"), RouteCodec.parse("/tasks?status=running"))
    }

    @Test
    fun navBackKeepsFilteredCoreRoot() {
        val filtered = NavState(Route.Inbox("failed"))
        assertEquals("筛选核心根返回不改变路由", filtered, filtered.back())
        val withStack = NavState(Route.Inbox("failed")).go(Route.TaskDetail("t-1"))
        val back = withStack.back()
        assertEquals(Route.Inbox("failed"), back.route)
        assertTrue(back.backStack.isEmpty())
    }

    @Test
    fun navReset() {
        val state = NavState().go(Route.TaskDetail("t-1")).go(Route.Audit)
        val resetDefault = state.reset()
        assertEquals(Route.Inbox(), resetDefault.route)
        assertTrue(resetDefault.backStack.isEmpty())

        val resetTasks = state.reset(CoreTab.TASKS)
        assertEquals(Route.Tasks(), resetTasks.route)
        assertTrue(resetTasks.backStack.isEmpty())

        val resetMe = state.reset(CoreTab.ME)
        assertEquals(Route.Me, resetMe.route)
    }

    // ---- routeTitle ----

    @Test
    fun routeTitleForBuiltInRoutes() {
        assertEquals("收件箱", routeTitle(Route.Inbox()))
        assertEquals("任务", routeTitle(Route.Tasks()))
        assertEquals("我的", routeTitle(Route.Me))
        assertEquals("任务详情", routeTitle(Route.TaskDetail("t-1")))
        assertEquals("本地审计", routeTitle(Route.Audit))
        assertEquals("后端健康", routeTitle(Route.BackendHealth))
        assertEquals("页面不存在", routeTitle(Route.NotFound("/nope")))
    }

    @Test
    fun routeTitleForExtensionUsesRegistry() {
        val module = FeatureModule(id = "demo", title = "演示模块", parentCore = CoreTab.ME)
        val registry = FeatureRegistry(listOf(module))
        assertEquals("演示模块", routeTitle(Route.Extension("demo"), registry))
        assertEquals("演示模块", routeTitle(Route.Extension("demo", "a/b"), registry))
        assertEquals("模块未注册", routeTitle(Route.Extension("missing"), registry))
        assertEquals("模块未注册", routeTitle(Route.Extension("demo")))
    }

    @Test
    fun routeTitleFallbackWithoutRegistry() {
        val title = routeTitle(Route.Extension("demo"), FeatureRegistry.EMPTY)
        assertEquals("模块未注册", title)
    }
}
