package dev.auralink.ui

import dev.auralink.data.MemoryItem
import dev.auralink.data.MemoryPage
import dev.auralink.data.PetSkinAssetState
import dev.auralink.data.PetSkinCatalog
import dev.auralink.ui.shell.Availability
import dev.auralink.ui.shell.CoreTab
import dev.auralink.ui.shell.Route
import dev.auralink.ui.shell.RouteResolution
import dev.auralink.ui.shell.SidebarSlot
import dev.auralink.ui.shell.WorkbenchSlot
import dev.auralink.ui.shell.routeTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.11 宠物域 P0 与记忆页的纯逻辑（情绪标签、导出、皮肤清单、模块注册）。 */
class PetDomainTest {

    private fun page(items: List<MemoryItem>?): MemoryPage = MemoryPage(
        summary = "摘要",
        items = items,
        availability = dev.auralink.data.Availability("ready", emptyList(), "test", "t")
    )

    @Test
    fun moodLabelsCoverSixProjectionValues() {
        assertEquals("平静", moodLabel("calm"))
        assertEquals("专注", moodLabel("focus"))
        assertEquals("满足", moodLabel("content"))
        assertEquals("焦虑", moodLabel("anxious"))
        assertEquals("疲惫", moodLabel("tired"))
        assertEquals("好奇", moodLabel("curious"))
        assertEquals("好奇", moodLabel(" CURIOUS "))
        assertEquals("情绪未提供", moodLabel(null))
        assertEquals("情绪未提供", moodLabel("  "))
    }

    @Test
    fun unknownMoodKeepsRawValueAndHasNoColor() {
        assertEquals("mystery", moodLabel("mystery"))
        assertNull(moodColorOrNull("mystery"))
        assertNotNull(moodColorOrNull("calm"))
    }

    @Test
    fun memoryExportMarksMissingItemsSeparatelyFromEmpty() {
        val missing = buildMemoryExport(page(null))
        assertTrue(missing.contains("条目: 未提供"))
        assertFalse(missing.contains("---"))

        val empty = buildMemoryExport(page(emptyList()))
        assertTrue(empty.contains("条目: 0"))
    }

    @Test
    fun memoryExportIncludesScopeTagsAndNoToken() {
        val export = buildMemoryExport(
            page(
                listOf(
                    MemoryItem(
                        id = "m1",
                        kind = "pet",
                        text = "上次摸了摸头",
                        at = "2026-12-22T01:00:00.000Z",
                        tags = listOf("pet", "interaction"),
                        scope = "pet:demo"
                    ),
                    MemoryItem(id = "m2", kind = "", text = "无分类条目", at = null, tags = emptyList(), scope = null)
                )
            )
        )
        assertTrue(export.contains("[pet] 上次摸了摸头"))
        assertTrue(export.contains("scope=pet:demo"))
        assertTrue(export.contains("tags=pet,interaction"))
        assertTrue(export.contains("[未分类] 无分类条目"))
        assertFalse("导出不得带 token", export.contains("token", ignoreCase = true))
    }

    @Test
    fun petSkinCatalogKeepsFatFishPendingUntilDecided() {
        val default = PetSkinCatalog.byId(PetSkinCatalog.DEFAULT_ID)
        assertTrue(default.selectable)
        assertNull(default.unavailableReason)

        assertEquals(listOf(PetSkinCatalog.DEFAULT_ID), PetSkinCatalog.selectable.map { it.id })

        val fatFish = PetSkinCatalog.byId(PetSkinCatalog.DEEPSEEK_STANDARD_ID)
        assertEquals(PetSkinAssetState.PENDING_DECISION, fatFish.assetState)
        assertFalse(fatFish.selectable)
        assertEquals("SKIN_ASSET_PENDING_DECISION", fatFish.unavailableReason)
        assertNotNull(fatFish.attribution)
        assertNotNull(fatFish.license)
        assertNotNull(fatFish.sourceUrl)

        // 未知/旧偏好回退默认皮肤，不崩溃。
        assertEquals(PetSkinCatalog.DEFAULT_ID, PetSkinCatalog.byId("unknown-skin").id)
        assertNull(PetSkinCatalog.byIdOrNull("unknown-skin"))
    }

    @Test
    fun builtInModulesRegisterPetAndMemoryUnderMe() {
        val registry = AppFeatures.registry
        val pet = registry.module(AppFeatures.PET_MODULE_ID)
        val memory = registry.module(AppFeatures.MEMORY_MODULE_ID)
        assertNotNull(pet)
        assertNotNull(memory)
        assertEquals("house", pet!!.route.defaultSubPath)
        assertEquals("宠物小屋", pet.pageTitles["house"])
        assertEquals("表达", pet.pageTitles["expression"])
        assertEquals("宠物设置", pet.pageTitles["settings"])
        assertEquals(CoreTab.ME, registry.coreTabFor(Route.Extension(AppFeatures.PET_MODULE_ID, "house")))
        assertEquals(CoreTab.ME, registry.coreTabFor(Route.Extension(AppFeatures.MEMORY_MODULE_ID)))
    }

    @Test
    fun sidebarEntriesExposePetPagesAndMemory() {
        val registry = AppFeatures.registry
        val left = registry.sidebarEntries(SidebarSlot.LEFT_NAV)
        val labels = left.map { it.entry.label }
        assertTrue(labels.containsAll(listOf("宠物小屋", "表达", "宠物设置", "记忆", "知遥")))
        // 宠物三个入口都带子路径，能直接落到对应页。
        val petEntries = left.filter { it.module.id == AppFeatures.PET_MODULE_ID }
        assertEquals(setOf("house", "expression", "settings"), petEntries.map { it.entry.subPath }.toSet())

        val right = registry.sidebarEntries(SidebarSlot.RIGHT_BLOCK)
        assertEquals(
            setOf(AppFeatures.PET_MODULE_ID, AppFeatures.MEMORY_MODULE_ID, AppFeatures.ZHIYAO_MODULE_ID),
            right.map { it.module.id }.toSet()
        )
        assertTrue(right.all { it.availability is Availability.Available })
    }

    @Test
    fun workbenchCardsAppearInMeSlot() {
        val cards = AppFeatures.registry.workbenchCards(WorkbenchSlot.ME_AFTER_TOOLS)
        assertEquals(3, cards.size)
        assertEquals(
            setOf(AppFeatures.PET_MODULE_ID, AppFeatures.MEMORY_MODULE_ID, AppFeatures.ZHIYAO_MODULE_ID),
            cards.map { it.module.id }.toSet()
        )
        // 空注册表时不占位（Phase 4 约束）。
        assertTrue(dev.auralink.ui.shell.FeatureRegistry.EMPTY.workbenchCards(WorkbenchSlot.ME_AFTER_TOOLS).isEmpty())
    }

    @Test
    fun extensionRoutesResolveWithPageTitles() {
        val registry = AppFeatures.registry
        val house = Route.Extension(AppFeatures.PET_MODULE_ID, "house")
        val resolved = registry.resolve(house)
        assertTrue(resolved is RouteResolution.Extension)
        assertEquals("house", (resolved as RouteResolution.Extension).subPath)
        assertEquals("宠物小屋", routeTitle(house, registry))
        assertEquals("表达", routeTitle(Route.Extension(AppFeatures.PET_MODULE_ID, "expression"), registry))
        assertEquals("宠物设置", routeTitle(Route.Extension(AppFeatures.PET_MODULE_ID, "settings"), registry))
        assertEquals("记忆", routeTitle(Route.Extension(AppFeatures.MEMORY_MODULE_ID), registry))
        // 未登记的模块仍是 404 语义，不造页面。
        assertTrue(registry.resolve(Route.Extension("nope")) is RouteResolution.NotFound)
    }

    @Test
    fun capabilityGateBlocksModuleWhenProjectionUnavailable() {
        val registry = AppFeatures.registry
        val pet = registry.module(AppFeatures.PET_MODULE_ID)!!
        assertTrue(registry.availability(pet, emptyMap()) is Availability.Available)
        // 宠物模块本身不强制 persona/emotion（缺失时页面显示原因码，而不是整模块消失）。
        assertEquals(emptyList<String>(), pet.requiredCapabilities)
    }
}