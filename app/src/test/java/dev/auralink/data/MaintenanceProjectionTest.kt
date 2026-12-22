package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.13 只读运维投影解析测试。 */
class MaintenanceProjectionTest {

    @Test
    fun `parseMaintenance 解析 health 与 services`() {
        val json = JSONObject(
            "{\"health\":\"ok\",\"services\":[" +
                "{\"name\":\"web\",\"status\":\"up\",\"detail\":\"3080\"}," +
                "{\"status\":\"x\"}," +
                "{\"id\":\"db\"}" +
                "],\"backups\":2}"
        )
        val info = parseMaintenance(json)
        assertEquals("ok", info.health)
        assertEquals(2, info.services.size)
        assertEquals("web", info.services[0].name)
        assertEquals("up", info.services[0].status)
        assertEquals("3080", info.services[0].detail)
        assertEquals("db", info.services[1].name)
        assertEquals(2, info.backups)
    }

    @Test
    fun `parseMaintenance 空对象给空投影而非崩溃`() {
        val info = parseMaintenance(JSONObject("{}"))
        assertEquals(null, info.health)
        assertTrue(info.services.isEmpty())
        assertEquals(null, info.backups)
    }
}
