package dev.auralink.ui.shell

import java.net.URLDecoder
import java.net.URLEncoder

enum class CoreTab(
    val index: Int,
    val label: String,
    val rootPath: String,
    val iconGlyph: String
) {
    INBOX(0, "收件箱", "/inbox", "▣"),
    TASKS(1, "任务", "/tasks", "≡"),
    ME(2, "我的", "/me", "◉");

    val rootRoute: Route
        get() = when (this) {
            INBOX -> Route.Inbox()
            TASKS -> Route.Tasks()
            ME -> Route.Me
        }

    companion object {
        fun fromIndex(index: Int): CoreTab = entries.firstOrNull { it.index == index } ?: INBOX
    }
}

sealed interface Route {
    val path: String
    val coreTab: CoreTab

    data class Inbox(val filter: String? = null) : Route {
        override val path: String
            get() = if (filter.isNullOrEmpty()) "/inbox" else "/inbox?filter=${RouteCodec.encodeSegment(filter)}"

        override val coreTab: CoreTab
            get() = CoreTab.INBOX
    }

    data class Tasks(val status: String? = null) : Route {
        override val path: String
            get() = if (status.isNullOrEmpty()) "/tasks" else "/tasks?status=${RouteCodec.encodeSegment(status)}"

        override val coreTab: CoreTab
            get() = CoreTab.TASKS
    }

    data object Me : Route {
        override val path: String
            get() = "/me"

        override val coreTab: CoreTab
            get() = CoreTab.ME
    }

    data class TaskDetail(val taskId: String) : Route {
        override val path: String
            get() = "/tasks/${RouteCodec.encodeSegment(taskId)}"

        override val coreTab: CoreTab
            get() = CoreTab.TASKS
    }

    data object Audit : Route {
        override val path: String
            get() = "/ops/audit"

        override val coreTab: CoreTab
            get() = CoreTab.ME
    }

    data object BackendHealth : Route {
        override val path: String
            get() = "/ops/backend-health"

        override val coreTab: CoreTab
            get() = CoreTab.ME
    }

    data class Extension(val moduleId: String, val subPath: String = "") : Route {
        override val path: String
            get() {
                val base = "/ext/$moduleId"
                val segments = subPath.split('/').filter { it.isNotEmpty() }
                if (segments.isEmpty()) return base
                return base + "/" + segments.joinToString("/") { RouteCodec.encodeSegment(it) }
            }

        override val coreTab: CoreTab
            get() = CoreTab.ME
    }

    data class NotFound(val rawPath: String) : Route {
        override val path: String
            get() = rawPath

        override val coreTab: CoreTab
            get() = CoreTab.INBOX
    }
}

object RouteCodec {
    fun encodeSegment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    fun decodeSegment(value: String): String =
        try {
            URLDecoder.decode(value, "UTF-8")
        } catch (_: Exception) {
            value
        }

    fun parse(uri: String): Route {
        val trimmed = uri.trim()
        val queryIndex = trimmed.indexOf('?')
        val rawPath = if (queryIndex >= 0) trimmed.substring(0, queryIndex) else trimmed
        val queryPart = if (queryIndex >= 0) trimmed.substring(queryIndex + 1) else ""
        val query = parseQuery(queryPart)

        if (rawPath.isEmpty() || rawPath == "/") return Route.Inbox()

        val segments = rawPath.split('/')
            .filter { it.isNotEmpty() }
            .map { decodeSegment(it) }

        return when {
            segments == listOf("inbox") -> {
                val filter = query["filter"]
                // 路由表约定 all 与缺省等价（/inbox 与 /inbox?filter=all 都是「全部」）。
                Route.Inbox(filter?.takeIf { it.isNotEmpty() && it != "all" })
            }

            segments == listOf("tasks") -> {
                val status = query["status"]
                Route.Tasks(status?.takeIf { it.isNotEmpty() && it != "all" })
            }

            segments.size == 2 && segments[0] == "tasks" && segments[1].isNotEmpty() ->
                Route.TaskDetail(segments[1])

            segments == listOf("me") -> Route.Me
            segments == listOf("ops", "audit") -> Route.Audit
            segments == listOf("ops", "backend-health") -> Route.BackendHealth

            segments.size >= 2 && segments[0] == "ext" && segments[1].isNotEmpty() ->
                Route.Extension(segments[1], segments.drop(2).joinToString("/"))

            else -> Route.NotFound(rawPath.ifEmpty { "/" })
        }
    }

    private fun parseQuery(queryPart: String): Map<String, String> {
        if (queryPart.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in queryPart.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val rawKey = if (eq >= 0) pair.substring(0, eq) else pair
            val rawValue = if (eq >= 0) pair.substring(eq + 1) else ""
            val key = decodeSegment(rawKey)
            if (key.isEmpty()) continue
            if (!result.containsKey(key)) {
                result[key] = decodeSegment(rawValue)
            }
        }
        return result
    }
}

data class NavState(
    val route: Route = Route.Inbox(),
    val backStack: List<Route> = emptyList()
) {
    /** 核心根路由（含带 query 的收件箱/任务筛选）不算子页，不拦截系统返回，也不显示返回箭头。 */
    val canGoBack: Boolean
        get() = backStack.isNotEmpty() || !route.isCoreRoot

    fun selectTab(tab: CoreTab): NavState = NavState(route = tab.rootRoute)

    fun go(next: Route): NavState {
        if (next == route) return this
        return NavState(route = next, backStack = (backStack + route).takeLast(32))
    }

    fun goCore(next: Route): NavState = NavState(route = next)

    fun replace(next: Route): NavState = copy(route = next)

    fun back(): NavState {
        if (backStack.isNotEmpty()) {
            return NavState(route = backStack.last(), backStack = backStack.dropLast(1))
        }
        if (!route.isCoreRoot) {
            return NavState(route = route.coreTab.rootRoute)
        }
        return this
    }

    fun reset(tab: CoreTab = CoreTab.INBOX): NavState = NavState(route = tab.rootRoute)
}

/** 收件箱/任务/我的三个核心根路由（含筛选 query）；子页（详情/审计/后端健康/扩展/404）不是。 */
val Route.isCoreRoot: Boolean
    get() = when (this) {
        is Route.Inbox, is Route.Tasks -> true
        Route.Me -> true
        else -> false
    }

fun routeTitle(route: Route, registry: FeatureRegistry = FeatureRegistry.EMPTY): String = when (route) {
    is Route.Inbox -> "收件箱"
    is Route.Tasks -> "任务"
    is Route.Me -> "我的"
    is Route.TaskDetail -> "任务详情"
    is Route.Audit -> "本地审计"
    is Route.BackendHealth -> "后端健康"
    is Route.Extension -> {
        val module = registry.module(route.moduleId)
        module?.pageTitles?.get(route.subPath) ?: module?.title ?: "模块未注册"
    }
    is Route.NotFound -> "页面不存在"
}
