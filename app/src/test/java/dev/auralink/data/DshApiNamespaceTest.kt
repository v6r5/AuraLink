package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DshApiNamespaceTest {
    @Test fun `parses namespaces and methods`() {
        val json = JSONObject("{\"namespaces\":[{\"namespace\":\"sessions\",\"methods\":[\"list\",\"get\"]},{\"namespace\":\"goals\",\"methods\":[]}]}")
        val list = parseDshApiNamespaces(json)
        assertEquals(2, list.size)
        assertEquals("sessions", list[0].namespace)
        assertEquals(listOf("list", "get"), list[0].methods)
        assertTrue(list[1].methods.isEmpty())
    }

    @Test fun `skips blank namespace and missing array`() {
        assertTrue(parseDshApiNamespaces(JSONObject("{}")).isEmpty())
        val json = JSONObject("{\"namespaces\":[{\"namespace\":\"  \",\"methods\":[\"x\"]}]}")
        assertTrue(parseDshApiNamespaces(json).isEmpty())
    }
}
