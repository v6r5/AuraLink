package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v1.4 dsh-api 结果解析测试。 */
class DshApiProjectionTest {
    @Test fun `result object serialized`() {
        val out = parseDshApiResult(JSONObject("{\"result\":{\"items\":[{\"id\":\"s1\"}]}}"))
        assertEquals("{\"items\":[{\"id\":\"s1\"}]}", out)
    }
    @Test fun `missing or null result yields null`() {
        assertNull(parseDshApiResult(JSONObject("{}")))
        assertNull(parseDshApiResult(JSONObject("{\"result\":null}")))
    }
}
