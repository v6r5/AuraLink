package dev.auralink.ui

import dev.auralink.ui.shell.CoreTab
import dev.auralink.ui.shell.FeatureEntry
import dev.auralink.ui.shell.FeatureModule
import dev.auralink.ui.shell.FeatureRegistry
import dev.auralink.ui.shell.FeatureRoute
import dev.auralink.ui.shell.SidebarSlot
import dev.auralink.ui.shell.WorkbenchSlot

/**
 * 内置扩展模块（v0.11 编译期注册，不改底栏；均归属「我的」核心）。
 *
 * - `pet`：宠物域 P0 —— 小屋 / 表达 / 设置（/ext/pet/house 等）；
 * - `memory`：全局记忆只读投影（/ext/memory）。
 *
 * 所有数据只来自宿主契约已有只读端点 `/persona`、`/emotion`、`/memory`；
 * 写能力（互动/表达/设置保存/记忆写入）契约 v1 未提供，页面按原因码降级，不伪造。
 */
object AppFeatures {
    const val PET_MODULE_ID = "pet"
    const val MEMORY_MODULE_ID = "memory"
    const val ZHIYAO_MODULE_ID = "zhiyao"

    private val petModule = FeatureModule(
        id = PET_MODULE_ID,
        title = "宠物",
        icon = "宠",
        parentCore = CoreTab.ME,
        order = 10,
        entries = listOf(
            FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "宠物小屋", order = 10, subPath = "house"),
            FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "表达", order = 20, subPath = "expression"),
            FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "宠物设置", order = 30, subPath = "settings"),
            FeatureEntry.SidebarNav(SidebarSlot.RIGHT_BLOCK, "宠物状态", order = 10, subPath = "house"),
            FeatureEntry.WorkbenchCard(WorkbenchSlot.ME_AFTER_TOOLS, "宠物小屋", order = 10)
        ),
        route = FeatureRoute(
            basePath = "/ext/pet",
            hasDetailRoutes = true,
            defaultSubPath = "house"
        ),
        pageTitles = mapOf(
            "house" to "宠物小屋",
            "expression" to "表达",
            "settings" to "宠物设置"
        )
    )

    private val memoryModule = FeatureModule(
        id = MEMORY_MODULE_ID,
        title = "记忆",
        icon = "记",
        parentCore = CoreTab.ME,
        order = 20,
        entries = listOf(
            FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "记忆", order = 40),
            FeatureEntry.SidebarNav(SidebarSlot.RIGHT_BLOCK, "记忆状态", order = 20),
            FeatureEntry.WorkbenchCard(WorkbenchSlot.ME_AFTER_TOOLS, "记忆摘要", order = 20)
        ),
        route = FeatureRoute(basePath = "/ext/memory")
    )


    private val zhiyaoModule = FeatureModule(
        id = ZHIYAO_MODULE_ID,
        title = "知遥",
        icon = "遥",
        parentCore = CoreTab.ME,
        order = 30,
        entries = listOf(
            FeatureEntry.SidebarNav(SidebarSlot.LEFT_NAV, "知遥", order = 5),
            FeatureEntry.SidebarNav(SidebarSlot.RIGHT_BLOCK, "知遥状态", order = 30),
            FeatureEntry.WorkbenchCard(WorkbenchSlot.ME_AFTER_TOOLS, "知遥", order = 30)
        ),
        route = FeatureRoute(basePath = "/ext/zhiyao")
    )

    val registry: FeatureRegistry = FeatureRegistry(listOf(petModule, memoryModule, zhiyaoModule))
}
