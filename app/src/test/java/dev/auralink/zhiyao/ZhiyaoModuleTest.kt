package dev.auralink.zhiyao

import dev.auralink.ui.AppFeatures
import dev.auralink.ui.shell.CoreTab
import dev.auralink.ui.shell.FeatureEntry
import dev.auralink.ui.shell.Route
import dev.auralink.ui.shell.RouteResolution
import dev.auralink.ui.shell.SidebarSlot
import dev.auralink.ui.shell.WorkbenchSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZhiyaoModuleTest {
    @Test
    fun moduleIsRegisteredWithoutChangingCoreTabs() {
        val module = AppFeatures.registry.module(AppFeatures.ZHIYAO_MODULE_ID)
        assertNotNull(module)
        assertEquals(CoreTab.ME, module!!.parentCore)
        assertTrue(
            AppFeatures.registry.sidebarEntries(SidebarSlot.LEFT_NAV)
                .any { it.module.id == AppFeatures.ZHIYAO_MODULE_ID }
        )
        assertTrue(
            AppFeatures.registry.workbenchCards(WorkbenchSlot.ME_AFTER_TOOLS)
                .any { it.module.id == AppFeatures.ZHIYAO_MODULE_ID }
        )
        assertTrue(
            AppFeatures.registry.resolve(Route.Extension(AppFeatures.ZHIYAO_MODULE_ID)) is RouteResolution.Extension
        )
        assertTrue(module.entries.any { it is FeatureEntry.WorkbenchCard })
    }
}
