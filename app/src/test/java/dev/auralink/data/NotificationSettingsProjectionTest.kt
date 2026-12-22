package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.2 通知设置解析测试。 */
class NotificationSettingsProjectionTest {
    @Test
    fun `parseNotificationSettings 保留分类与开关`() {
        val json = "{\"categories\":[{\"key\":\"system\",\"label\":\"系统\",\"enabled\":true},{\"enabled\":false}],\"dnd\":{\"enabled\":true,\"startMinute\":1320,\"endMinute\":420},\"sound\":true,\"vibration\":false,\"lockscreen\":true,\"version\":3}"
        val s = parseNotificationSettings(JSONObject(json))
        assertEquals(1, s.categories.size)
        assertEquals("system", s.categories[0].key)
        assertEquals(true, s.categories[0].enabled)
        assertEquals(1320, s.dnd?.startMinute)
        assertEquals(420, s.dnd?.endMinute)
        assertEquals(true, s.sound)
        assertEquals(false, s.vibration)
        assertEquals(3, s.version)
    }
    @Test
    fun `parseNotificationSettings 缺省为 null 与空表`() {
        val s = parseNotificationSettings(JSONObject("{}"))
        assertTrue(s.categories.isEmpty())
        assertNull(s.dnd)
        assertNull(s.sound)
        assertNull(s.version)
    }
}