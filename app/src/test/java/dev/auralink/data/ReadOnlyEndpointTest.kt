package dev.auralink.data

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** v0.11 只读端点：/memory、/persona、/emotion 的请求路径、鉴权头与降级映射。 */
class ReadOnlyEndpointTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun api(): HostApi = HostApi(server.url("/").toString().trimEnd('/'), "fake-read-token")

    private fun envelope(data: String): String = """
        {
          "hostId": "host-fake",
          "schemaVersion": "1.0",
          "generatedAt": "2026-12-22T00:00:00.000Z",
          "availability": {
            "status": "ready",
            "reasons": [],
            "source": "test",
            "checkedAt": "2026-12-22T00:00:00.000Z"
          },
          "data": $data
        }
    """.trimIndent()

    @Test
    fun memoryPersonaEmotionUseContractPathsAndAuthHeaders() {
        server.enqueue(MockResponse().setBody(envelope("""{"summary":"摘要","items":[]}""")))
        server.enqueue(MockResponse().setBody(envelope("""{"name":"小蓝"}""")))
        server.enqueue(MockResponse().setBody(envelope("""{"mood":"calm"}""")))

        val memory = api().fetchMemory()
        val persona = api().fetchPersona()
        val emotion = api().fetchEmotion()

        assertTrue(memory is ApiResult.Success)
        assertTrue(persona is ApiResult.Success)
        assertTrue(emotion is ApiResult.Success)

        assertEquals("/host-adapter/v1/memory", server.takeRequest().path)
        val personaRequest = server.takeRequest()
        assertEquals("/host-adapter/v1/persona", personaRequest.path)
        assertEquals("Bearer fake-read-token", personaRequest.getHeader("Authorization"))
        assertEquals("1.0", personaRequest.getHeader("X-Contract-Version"))
        assertTrue(personaRequest.getHeader("X-Trace-Id")!!.isNotBlank())
        assertEquals("/host-adapter/v1/emotion", server.takeRequest().path)

        assertEquals("calm", ((emotion as ApiResult.Success).value).mood)
    }

    @Test
    fun noProvider503BecomesCapabilityUnavailableWithReason() {
        server.enqueue(
            MockResponse().setResponseCode(503).setBody(
                """
                {
                  "hostId": "host-fake",
                  "schemaVersion": "1.0",
                  "generatedAt": "2026-12-22T00:00:00.000Z",
                  "error": {
                    "code": "CAPABILITY_UNAVAILABLE",
                    "message": "宿主没有记忆提供方",
                    "retryable": false,
                    "details": { "reason": "NO_PROVIDER" }
                  }
                }
                """.trimIndent()
            )
        )

        val result = api().fetchMemory()
        assertTrue(result is ApiResult.Failure)
        val failure = result as ApiResult.Failure
        assertEquals(503, failure.httpStatus)
        assertEquals("CAPABILITY_UNAVAILABLE", failure.code)
        assertEquals("NO_PROVIDER", failure.reason)
        // 能力不可用不是「没有记忆」：不产生空数据，也不可自动重试。
        assertTrue(!failure.retryable)
        assertEquals("/host-adapter/v1/memory", server.takeRequest().path)
    }

    @Test
    fun unavailableEnvelopeWithNullDataIsNotFakedAsEmpty() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "hostId": "host-fake",
                  "schemaVersion": "1.0",
                  "generatedAt": "2026-12-22T00:00:00.000Z",
                  "availability": {
                    "status": "unavailable",
                    "reasons": ["NO_PROVIDER"],
                    "source": "test",
                    "checkedAt": "2026-12-22T00:00:00.000Z"
                  },
                  "data": null
                }
                """.trimIndent()
            )
        )

        val result = api().fetchEmotion()
        assertTrue(result is ApiResult.Failure)
        val failure = result as ApiResult.Failure
        assertEquals("CAPABILITY_UNAVAILABLE", failure.code)
        assertEquals("NO_PROVIDER", failure.reason)
    }
}