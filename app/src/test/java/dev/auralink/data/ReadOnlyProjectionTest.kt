package dev.auralink.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.11 只读投影解析：/memory、/persona、/emotion（不伪造缺失字段）。 */
class ReadOnlyProjectionTest {

    private val availability = Availability("ready", emptyList(), "test", "2026-12-22T00:00:00.000Z")

    @Test
    fun parseMemoryKeepsSummaryAndItems() {
        val data = JSONObject(
            """
            {
              "summary": "3 条（1 条宠物域）",
              "items": [
                { "id": "m1", "kind": "global", "text": "用户偏好深色主题", "at": "2026-12-22T01:00:00.000Z", "tags": ["pref"], "scope": "global" },
                { "id": "m2", "type": "pet", "content": "上次摸了摸头", "tags": ["pet", "interaction"], "scope": "pet:demo" }
              ]
            }
            """.trimIndent()
        )
        val page = parseMemory(data, availability)
        assertEquals("3 条（1 条宠物域）", page.summary)
        val items = page.items!!
        assertEquals(2, items.size)
        assertEquals("m1", items[0].id)
        assertEquals("global", items[0].kind)
        assertEquals("用户偏好深色主题", items[0].text)
        assertEquals("global", items[0].scope)
        assertEquals(listOf("pref"), items[0].tags)
        // kind 取 kind/type 回退，text 取 text/content 回退。
        assertEquals("pet", items[1].kind)
        assertEquals("上次摸了摸头", items[1].text)
        assertNull(items[1].at)
    }

    @Test
    fun parseMemoryDistinguishesMissingItemsFromEmptyList() {
        val missing = parseMemory(JSONObject("""{"summary":"只有摘要"}"""), availability)
        assertNull("宿主未提供 items 时不能当空列表", missing.items)
        assertEquals("只有摘要", missing.summary)

        val empty = parseMemory(JSONObject("""{"summary":"","items":[]}"""), availability)
        assertTrue(empty.items!!.isEmpty())

        val noSummary = parseMemory(JSONObject("""{"items":[{"text":"x"}]}"""), availability)
        assertEquals("", noSummary.summary)
        assertEquals(1, noSummary.items!!.size)
    }

    @Test
    fun parseMemoryDropsItemsWithoutText() {
        val data = JSONObject(
            """{"summary":"s","items":[{"id":"a"},{"title":"保留"},{"content":""},{"summary":"也保留"}]}"""
        )
        val items = parseMemory(data, availability).items!!
        assertEquals(2, items.size)
        assertEquals("保留", items[0].text)
        assertEquals("也保留", items[1].text)
    }

    @Test
    fun parsePersonaReadsOptionalFields() {
        val persona = parsePersona(
            JSONObject("""{"name":"小蓝","summary":"住在手机里","traits":["好奇","温和","好奇"]}"""),
            availability
        )
        assertEquals("小蓝", persona.name)
        assertEquals("住在手机里", persona.summary)
        assertEquals(listOf("好奇", "温和", "好奇"), persona.traits)

        val sparse = parsePersona(JSONObject("{}"), availability)
        assertNull(sparse.name)
        assertNull(sparse.summary)
        assertTrue(sparse.traits.isEmpty())
    }

    @Test
    fun parseEmotionRequiresMoodFromHost() {
        val emotion = parseEmotion(
            JSONObject("""{"mood":"calm","intensity":0.6,"updatedAt":"2026-12-22T02:00:00.000Z","reason":"演示"}"""),
            availability
        )
        assertEquals("calm", emotion.mood)
        assertEquals(0.6, emotion.intensity!!, 0.0001)
        assertEquals("2026-12-22T02:00:00.000Z", emotion.updatedAt)
        assertEquals("演示", emotion.reason)

        // App 侧不推算情绪：宿主没有 mood 就是 null，界面显示「情绪未提供」。
        val noMood = parseEmotion(JSONObject("""{"intensity":0.3}"""), availability)
        assertNull(noMood.mood)
        assertEquals(0.3, noMood.intensity!!, 0.0001)
        assertNull(noMood.updatedAt)
    }

    @Test
    fun parseEmotionFallsBackToAlternateKeys() {
        val emotion = parseEmotion(JSONObject("""{"emotion":"focus","at":"2026-12-22T03:00:00.000Z"}"""), availability)
        assertEquals("focus", emotion.mood)
        assertEquals("2026-12-22T03:00:00.000Z", emotion.updatedAt)
        assertNull(emotion.intensity)
    }
}