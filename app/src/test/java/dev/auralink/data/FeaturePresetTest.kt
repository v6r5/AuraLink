package dev.auralink.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.23 功能预设五档解析测试。 */
class FeaturePresetTest {

    @Test
    fun `五档互斥且默认初始`() {
        assertEquals(5, FeaturePreset.entries.size)
        assertEquals(FeaturePreset.INITIAL, FeaturePreset.DEFAULT)
        assertEquals(FeaturePreset.INITIAL, FeaturePreset.byKey("bogus"))
    }

    @Test
    fun `resolve 各档可见集合`() {
        val custom = setOf("chats", "feedback")
        assertTrue(FeatureCatalog.resolve(FeaturePreset.NATIVE, custom).isEmpty())
        assertEquals(FeatureCatalog.ALL_IDS, FeatureCatalog.resolve(FeaturePreset.INITIAL, custom))
        assertEquals(FeatureCatalog.ALL_IDS, FeatureCatalog.resolve(FeaturePreset.ALL_ON, custom))
        assertEquals(FeatureCatalog.PRESET_IDS, FeatureCatalog.resolve(FeaturePreset.PRESET, custom))
        assertEquals(custom, FeatureCatalog.resolve(FeaturePreset.CUSTOM, custom))
        assertTrue(FeatureCatalog.PRESET_IDS.isNotEmpty())
        assertTrue(FeatureCatalog.ALL_IDS.containsAll(FeatureCatalog.PRESET_IDS))
    }

    @Test
    fun `capability 映射覆盖已实现能力键`() {
        val byId = FeatureCatalog.ITEMS.associateBy { it.id }
        assertEquals("chats", byId["chats"]?.capability)
        assertEquals("backup", byId["backups"]?.capability)
        assertEquals(null, byId["park"]?.capability)
    }
}
