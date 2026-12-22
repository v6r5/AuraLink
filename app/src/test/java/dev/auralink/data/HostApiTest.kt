package dev.auralink.data

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HostApiTest {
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

    private fun api(token: String = "fake-read-token"): HostApi =
        HostApi(server.url("/").toString().trimEnd('/'), token)

    private fun envelope(
        data: String,
        status: String = "ready",
        reasons: String = "[]",
        schemaVersion: String = "1.0"
    ): String = """
        {
          "hostId": "host-fake",
          "schemaVersion": "$schemaVersion",
          "generatedAt": "2026-12-21T00:00:00.000Z",
          "availability": {
            "status": "$status",
            "reasons": $reasons,
            "source": "test",
            "checkedAt": "2026-12-21T00:00:00.000Z"
          },
          "data": $data
        }
    """.trimIndent()

    private fun metaData(): String = """
        {
          "hostId": "host-fake",
          "hostKind": "phone",
          "hostName": "Fake Phone",
          "dshVersion": "0.3.0-rc.4",
          "adapterVersion": "1.0.0",
          "contract": { "major": 1, "minor": 0 },
          "capabilities": {
            "approvals": { "status": "unavailable", "writable": false, "reasons": ["NO_PROVIDER"] },
            "tasks": { "status": "ready", "writable": true, "reasons": [] },
            "vibecoding": {
              "status": "ready",
              "writable": true,
              "reasons": [],
              "subcapabilities": {
                "workflow.templates": { "status": "ready", "writable": false, "reasons": [] },
                "workflow.projects": { "status": "ready", "writable": true, "reasons": [] },
                "workflow.dispatch": { "status": "ready", "writable": true, "reasons": [] },
                "workflow.gates": { "status": "ready", "writable": true, "reasons": [] },
                "workflow.artifacts": { "status": "ready", "writable": false, "reasons": [] },
                "workflow.events": { "status": "ready", "writable": false, "reasons": [] },
                "blocks": { "status": "unavailable", "writable": false, "reasons": ["UNSUPPORTED"] }
              }
            }
          }
        }
    """.trimIndent()

    @Test
    fun fetchMetaParsesHostInfoCapabilitiesAndSendsContractHeaders() {
        server.enqueue(MockResponse().setResponseCode(200).setBody(envelope(metaData())))

        val meta = api().fetchMeta().successValue()

        assertEquals("Fake Phone", meta.hostName)
        assertEquals("phone", meta.hostKind)
        assertEquals("0.3.0-rc.4", meta.dshVersion)
        assertEquals("1.0.0", meta.adapterVersion)
        assertEquals(1, meta.contractMajor)
        assertEquals(0, meta.contractMinor)

        val approvals = meta.capabilities.first { it.key == "approvals" }
        assertEquals("unavailable", approvals.status)
        assertEquals(listOf("NO_PROVIDER"), approvals.reasons)

        val vibecoding = meta.capabilities.first { it.key == "vibecoding" }
        assertEquals(7, vibecoding.subcapabilities.size)
        assertEquals("unavailable", vibecoding.subcapabilities.first { it.key == "blocks" }.status)

        val request = server.takeRequest()
        assertEquals("/host-adapter/v1/meta", request.path)
        assertEquals("Bearer fake-read-token", request.getHeader("Authorization"))
        assertEquals("1.0", request.getHeader("X-Contract-Version"))
    }

    @Test
    fun fetchHealthParsesStatusAndDependencies() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope("""{"status":"ok","dependencies":[{"name":"dsh","status":"ok"}]}""")
            )
        )

        val health = api().fetchHealth().successValue()

        assertEquals("ok", health.status)
        assertEquals(1, health.dependencies.size)
        assertEquals("dsh", health.dependencies[0].name)
        assertEquals("ok", health.dependencies[0].status)
    }

    @Test
    fun unauthenticatedErrorIsMappedFromErrorEnvelope() {
        server.enqueue(
            MockResponse().setResponseCode(401).setBody(
                """
                {
                  "hostId": "host-fake",
                  "schemaVersion": "1.0",
                  "generatedAt": "2026-12-21T00:00:00.000Z",
                  "error": {
                    "code": "UNAUTHENTICATED",
                    "message": "缺少或无效的设备 token",
                    "retryable": false
                  }
                }
                """.trimIndent()
            )
        )

        val failure = api("bad-token").fetchMeta().failureValue()

        assertEquals(401, failure.httpStatus)
        assertEquals("UNAUTHENTICATED", failure.code)
        assertTrue(failure.displayMessage().contains("401"))
    }

    @Test
    fun versionUnsupportedIsMappedFromErrorEnvelope() {
        server.enqueue(
            MockResponse().setResponseCode(400).setBody(
                """
                {
                  "hostId": "host-fake",
                  "schemaVersion": "1.0",
                  "generatedAt": "2026-12-21T00:00:00.000Z",
                  "error": {
                    "code": "VERSION_UNSUPPORTED",
                    "message": "X-Contract-Version 主版本不匹配",
                    "retryable": false
                  }
                }
                """.trimIndent()
            )
        )

        val failure = api().fetchMeta().failureValue()

        assertEquals(400, failure.httpStatus)
        assertEquals("VERSION_UNSUPPORTED", failure.code)
        assertTrue(failure.displayMessage().contains("major 1"))
    }

    @Test
    fun unsupportedSchemaVersionIsProtocolError() {
        server.enqueue(MockResponse().setResponseCode(200).setBody(envelope(metaData(), schemaVersion = "2.0")))

        val failure = api().fetchMeta().failureValue()

        assertEquals("PROTOCOL_ERROR", failure.code)
        assertNull(failure.httpStatus)
    }

    @Test
    fun unavailableWithDataIsProtocolError() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope("""{"status":"ok"}""", status = "unavailable", reasons = """["NO_PROVIDER"]""")
            )
        )

        val failure = api().fetchHealth().failureValue()

        assertEquals("PROTOCOL_ERROR", failure.code)
    }

    @Test
    fun unavailableWithoutDataReportsCapabilityUnavailable() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope("null", status = "unavailable", reasons = """["NO_PROVIDER"]""")
            )
        )

        val failure = api().fetchMeta().failureValue()

        assertEquals("CAPABILITY_UNAVAILABLE", failure.code)
        assertEquals("NO_PROVIDER", failure.reason)
    }

    @Test
    fun nonContractErrorBodyFallsBackToHttpMessage() {
        server.enqueue(MockResponse().setResponseCode(502).setBody("<html>bad gateway</html>"))

        val failure = api().fetchMeta().failureValue()

        assertEquals(502, failure.httpStatus)
        assertEquals("HTTP_502", failure.code)
        assertTrue(failure.retryable)
    }

    @Test
    fun connectionFailureIsNetworkError() {
        val dead = MockWebServer()
        dead.start()
        val url = dead.url("/").toString().trimEnd('/')
        dead.shutdown()

        val failure = HostApi(url, "token").fetchMeta().failureValue()

        assertEquals("NETWORK", failure.code)
        assertNull(failure.httpStatus)
        assertTrue(failure.retryable)
    }

    // ---------- v0.2 只读投影 ----------

    @Test
    fun fetchInboxParsesCategoriesAndUnavailableBlocks() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope(
                    """
                    {
                      "items": [
                        {
                          "id": "gate:02",
                          "category": "gate",
                          "title": "首页 demo 已产出，等你确认视觉方向",
                          "source": "Worker-1",
                          "at": "2026-12-21T00:00:00.000Z",
                          "taskId": "t2",
                          "actionHints": ["open-gate"]
                        }
                      ],
                      "categories": [
                        {
                          "key": "gate",
                          "availability": { "status": "ready", "reasons": [], "source": "tasks", "checkedAt": "2026-12-21T00:00:00.000Z" },
                          "items": [ { "id": "gate:02", "title": "首页 demo 已产出，等你确认视觉方向" } ]
                        },
                        {
                          "key": "approval",
                          "availability": { "status": "unavailable", "reasons": ["NO_PROVIDER"], "source": "approvals", "checkedAt": "2026-12-21T00:00:00.000Z" },
                          "items": null
                        },
                        {
                          "key": "blocked",
                          "availability": { "status": "ready", "reasons": [], "source": "tasks", "checkedAt": "2026-12-21T00:00:00.000Z" },
                          "items": []
                        }
                      ]
                    }
                    """.trimIndent(),
                    status = "partial",
                    reasons = """["NO_PROVIDER"]"""
                )
            )
        )

        val page = api().fetchInbox().successValue()

        assertEquals("partial", page.availability.status)
        assertEquals(1, page.items.size)
        assertEquals("t2", page.items[0].taskId)
        assertEquals(listOf("open-gate"), page.items[0].actionHints)

        val gate = page.categories.first { it.key == "gate" }
        assertEquals("ready", gate.availability.status)
        assertEquals(1, gate.items?.size)

        val approval = page.categories.first { it.key == "approval" }
        assertEquals("unavailable", approval.availability.status)
        assertEquals(listOf("NO_PROVIDER"), approval.availability.reasons)
        assertTrue("不可用分类的 items 必须为 null，不能用空列表冒充", approval.items == null)

        val blocked = page.categories.first { it.key == "blocked" }
        assertEquals(0, blocked.items?.size)

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/host-adapter/v1/inbox", request.path)
    }

    @Test
    fun fetchTasksParsesItemsAndCursorAndUsesGet() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope(
                    """
                    {
                      "items": [
                        {
                          "id": "t2",
                          "title": "UI 视觉确认：首页 demo",
                          "status": "waiting_confirm",
                          "projectId": "p1",
                          "agentId": "a1",
                          "updatedAt": "2026-12-21T00:00:00.000Z",
                          "version": 7
                        }
                      ],
                      "nextCursor": "cursor-2"
                    }
                    """.trimIndent()
                )
            )
        )

        val page = api().fetchTasks().successValue()

        assertEquals(1, page.items.size)
        val task = page.items[0]
        assertEquals("t2", task.id)
        assertEquals("UI 视觉确认：首页 demo", task.title)
        assertEquals("waiting_confirm", task.status)
        assertEquals("p1", task.projectId)
        assertEquals("a1", task.agentId)
        assertEquals(7, task.version)
        assertEquals("cursor-2", page.nextCursor)

        val firstRequest = server.takeRequest()
        assertEquals("GET", firstRequest.method)
        assertEquals("/host-adapter/v1/tasks", firstRequest.path)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope("""{"items":[],"nextCursor":null}""")
            )
        )
        val next = api().fetchTasks(cursor = "cursor-2").successValue()
        assertEquals(0, next.items.size)
        assertNull(next.nextCursor)

        val secondRequest = server.takeRequest()
        assertEquals("GET", secondRequest.method)
        assertEquals("/host-adapter/v1/tasks?cursor=cursor-2", secondRequest.path)
    }

    @Test
    fun fetchTaskParsesBlocksAndUnavailableReasons() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope(
                    """
                    {
                      "overview": {
                        "availability": { "status": "ready", "reasons": [], "source": "goals", "checkedAt": "2026-12-21T00:00:00.000Z" },
                        "title": "UI 视觉确认：首页 demo",
                        "status": "waiting_confirm"
                      },
                      "messages": {
                        "availability": { "status": "unavailable", "reasons": ["NO_PROVIDER"], "source": "goals", "checkedAt": "2026-12-21T00:00:00.000Z" },
                        "items": null
                      },
                      "subtasks": {
                        "availability": { "status": "ready", "reasons": [], "source": "goals", "checkedAt": "2026-12-21T00:00:00.000Z" },
                        "items": []
                      },
                      "outputs": {
                        "availability": { "status": "ready", "reasons": [], "source": "artifacts", "checkedAt": "2026-12-21T00:00:00.000Z" },
                        "items": [ { "id": "art_1", "name": "视觉规范草案.md" } ]
                      }
                    }
                    """.trimIndent(),
                    status = "partial",
                    reasons = """["NO_PROVIDER"]"""
                )
            )
        )

        val detail = api().fetchTask("t2").successValue()

        assertEquals("partial", detail.availability.status)
        assertEquals("UI 视觉确认：首页 demo", detail.title)
        assertEquals("waiting_confirm", detail.status)
        assertEquals("ready", detail.overviewAvailability?.status)

        assertEquals("unavailable", detail.messages.availability?.status)
        assertEquals(listOf("NO_PROVIDER"), detail.messages.availability?.reasons)
        assertTrue("不可用块 items 必须为 null", detail.messages.items == null)

        assertEquals("ready", detail.subtasks.availability?.status)
        assertEquals(0, detail.subtasks.items?.size)

        assertEquals("ready", detail.outputs.availability?.status)
        assertEquals(1, detail.outputs.items?.size)
        assertEquals("art_1", detail.outputs.items?.get(0)?.id)
        assertEquals("视觉规范草案.md", detail.outputs.items?.get(0)?.title)

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/host-adapter/v1/tasks/t2", request.path)
    }

    @Test
    fun fetchTaskEncodesTaskIdInPath() {
        server.enqueue(
            MockResponse().setResponseCode(404).setBody(
                """
                {
                  "hostId": "host-fake",
                  "schemaVersion": "1.0",
                  "generatedAt": "2026-12-21T00:00:00.000Z",
                  "error": { "code": "NOT_FOUND", "message": "任务不存在", "retryable": false }
                }
                """.trimIndent()
            )
        )

        val failure = api().fetchTask("t/2 中文").failureValue()

        assertEquals(404, failure.httpStatus)
        assertEquals("NOT_FOUND", failure.code)
        val request = server.takeRequest()
        assertEquals("/host-adapter/v1/tasks/t%2F2%20%E4%B8%AD%E6%96%87", request.path)
    }

    @Test
    fun fetchTasksUnavailableReturnsFailure() {
        server.enqueue(
            MockResponse().setResponseCode(503).setBody(
                """
                {
                  "hostId": "host-fake",
                  "schemaVersion": "1.0",
                  "generatedAt": "2026-12-21T00:00:00.000Z",
                  "error": {
                    "code": "CAPABILITY_UNAVAILABLE",
                    "message": "能力不可用",
                    "retryable": false,
                    "details": { "reason": "UNSUPPORTED" }
                  }
                }
                """.trimIndent()
            )
        )

        val failure = api().fetchTasks().failureValue()

        assertEquals(503, failure.httpStatus)
        assertEquals("CAPABILITY_UNAVAILABLE", failure.code)
        assertEquals("UNSUPPORTED", failure.reason)
        assertTrue(failure.displayMessage().contains("UNSUPPORTED"))
    }

    // ---------- v0.3 写路径 ----------

    @Test
    fun dispatchSendsIdempotencyKeyAndParsesReceipt() {
        server.enqueue(
            MockResponse().setResponseCode(201).setBody(
                envelope("""{"taskId":"t_new_1","operationId":"op_dispatch_1"}""")
            )
        )

        val result = api().dispatch("给项目写一个 README", "dispatch-key-1").successValue()

        assertEquals("t_new_1", result.taskId)
        assertEquals("op_dispatch_1", result.operationId)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/host-adapter/v1/dispatch", request.path)
        assertEquals("dispatch-key-1", request.getHeader("Idempotency-Key"))
        assertEquals("1.0", request.getHeader("X-Contract-Version"))
        val body = org.json.JSONObject(request.body.readUtf8())
        assertEquals("给项目写一个 README", body.getString("goal"))
    }

    @Test
    fun dispatchIdempotencyConflictIsMapped() {
        server.enqueue(
            MockResponse().setResponseCode(409).setBody(
                """
                {
                  "hostId": "host-fake",
                  "schemaVersion": "1.0",
                  "generatedAt": "2026-12-21T00:00:00.000Z",
                  "error": {
                    "code": "CONFLICT",
                    "message": "幂等键复用于不同请求",
                    "retryable": false,
                    "details": { "reason": "IDEMPOTENCY_KEY_REUSED" }
                  }
                }
                """.trimIndent()
            )
        )

        val failure = api().dispatch("x", "dispatch-key-1").failureValue()

        assertEquals(409, failure.httpStatus)
        assertEquals("CONFLICT", failure.code)
        assertEquals("IDEMPOTENCY_KEY_REUSED", failure.reason)
        assertTrue(failure.displayMessage().contains("IDEMPOTENCY_KEY_REUSED"))
    }

    @Test
    fun taskActionSendsExpectedVersionAndIdempotencyKey() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope("""{"taskId":"t2","action":"pause","status":"paused","taskVersion":8}""")
            )
        )

        val result = api().taskAction("t2", "pause", 7, "action-key-1").successValue()

        assertEquals("t2", result.taskId)
        assertEquals("pause", result.action)
        assertEquals("paused", result.status)
        assertEquals(8, result.taskVersion)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/host-adapter/v1/tasks/t2/actions", request.path)
        assertEquals("action-key-1", request.getHeader("Idempotency-Key"))
        val body = org.json.JSONObject(request.body.readUtf8())
        assertEquals("pause", body.getString("action"))
        assertEquals(7, body.getInt("expectedVersion"))
    }

    @Test
    fun taskActionVersionConflictIsMapped() {
        server.enqueue(
            MockResponse().setResponseCode(409).setBody(
                """
                {
                  "hostId": "host-fake",
                  "schemaVersion": "1.0",
                  "generatedAt": "2026-12-21T00:00:00.000Z",
                  "error": {
                    "code": "CONFLICT",
                    "message": "任务版本已变化",
                    "retryable": false,
                    "details": { "reason": "VERSION_CONFLICT" }
                  }
                }
                """.trimIndent()
            )
        )

        val failure = api().taskAction("t2", "stop", 7, "action-key-1").failureValue()

        assertEquals(409, failure.httpStatus)
        assertEquals("VERSION_CONFLICT", failure.reason)
    }

    @Test
    fun approvalDecisionCarriesReasonExpectedVersionAndKey() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope(
                    """{"approvalId":"ap1","decision":"reject","status":"rejected","approvalVersion":3}"""
                )
            )
        )

        val result = api().approvalDecision("ap1", "reject", "证据不足", 2, "approval-key-1").successValue()

        assertEquals("ap1", result.approvalId)
        assertEquals("reject", result.decision)
        assertEquals("rejected", result.status)
        assertEquals(3, result.approvalVersion)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/host-adapter/v1/approvals/ap1/decision", request.path)
        assertEquals("approval-key-1", request.getHeader("Idempotency-Key"))
        val body = org.json.JSONObject(request.body.readUtf8())
        assertEquals("reject", body.getString("decision"))
        assertEquals("证据不足", body.getString("reason"))
        assertEquals(2, body.getInt("expectedVersion"))
    }

    @Test
    fun fetchEventsParsesItemsAndSendsCursor() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope(
                    """
                    {
                      "events": [
                        { "id": "ev-3", "type": "task.updated", "at": "2026-12-22T00:00:00.000Z",
                          "payload": { "taskId": "t-9", "status": "running", "previousStatus": "queued" } }
                      ],
                      "nextCursor": "ev:3",
                      "gap": false
                    }
                    """.trimIndent()
                )
            )
        )

        val page = api().fetchEvents(cursor = "ev:2", limit = 20).successValue()

        assertEquals(1, page.events.size)
        assertEquals("ev-3", page.events.first().id)
        assertEquals("task.updated", page.events.first().type)
        assertEquals("t-9", page.events.first().taskId)
        assertEquals("running", page.events.first().status)
        assertEquals("ev:3", page.nextCursor)
        assertFalse(page.gap)

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        val path = request.path ?: ""
        assertTrue("path was $path", path.startsWith("/host-adapter/v1/events?"))
        assertTrue("path was $path", path.contains("cursor="))
        assertTrue("path was $path", path.contains("limit=20"))
    }

    @Test
    fun fetchEventsSurfacesGapAndEmptyCursor() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope("""{ "events": [], "nextCursor": "ev:9", "gap": true }""")
            )
        )

        val page = api().fetchEvents().successValue()

        assertTrue(page.gap)
        assertTrue(page.events.isEmpty())
        assertEquals("ev:9", page.nextCursor)
        assertEquals("/host-adapter/v1/events", server.takeRequest().path)
    }

    @Test
    fun requestCarriesTraceIdAndParsesResponseHeader() {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("X-Trace-Id", "trace-resp-12345")
                .setBody(envelope("""{ "items": [], "nextCursor": null }"""))
        )

        val result = api().fetchTasks()
        assertTrue("expected Success but was $result", result is ApiResult.Success)
        @Suppress("UNCHECKED_CAST")
        val success = result as ApiResult.Success<TaskPage>
        assertEquals("trace-resp-12345", success.traceId)
        assertTrue(success.value.items.isEmpty())

        val request = server.takeRequest()
        val sentTraceId = request.getHeader("X-Trace-Id")
        assertTrue("X-Trace-Id missing", !sentTraceId.isNullOrBlank())
        assertTrue(
            "X-Trace-Id invalid: $sentTraceId",
            sentTraceId!!.matches(Regex("^[A-Za-z0-9._-]{8,64}$"))
        )
    }

    @Test
    fun fetchApprovalsParsesQueueItems() {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                envelope(
                    """
                    {
                      "items": [
                        { "id": "ap1", "title": "发布到生产", "status": "pending", "version": 2,
                          "taskId": "t-1", "requestedBy": "agent", "summary": "涉及高风险文件",
                          "createdAt": "2026-12-22T00:00:00.000Z" },
                        { "id": "ap2", "subject": "次要审批", "status": "approved", "version": 3 }
                      ]
                    }
                    """.trimIndent()
                )
            )
        )

        val page = api().fetchApprovals().successValue()

        assertEquals(2, page.items.size)
        val first = page.items.first()
        assertEquals("ap1", first.id)
        assertEquals("发布到生产", first.title)
        assertEquals("pending", first.status)
        assertEquals(2, first.version)
        assertEquals("t-1", first.taskId)
        assertEquals("agent", first.requestedBy)
        assertEquals("涉及高风险文件", first.summary)
        assertEquals("2026-12-22T00:00:00.000Z", first.createdAt)
        // title 缺失时回落到 subject；可选字段缺省为 null
        assertEquals("ap2", page.items[1].id)
        assertEquals("次要审批", page.items[1].title)
        assertNull(page.items[1].taskId)
        assertNull(page.items[1].requestedBy)
        assertEquals("ready", page.availability.status)

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/host-adapter/v1/approvals", request.path)
    }

    @Test
    fun parseBackendHealthParsesChecksAndRejectsMalformed() {
        val json = org.json.JSONObject(
            """
            {
              "status": "degraded",
              "version": "0.1.0",
              "checks": {
                "agent": { "status": "ok", "detail": "pid 1" },
                "config": { "status": "ok", "detail": "version 1" },
                "memory": { "status": "ok", "detail": "ok" },
                "github": { "status": "degraded", "reason": "NOT_CONFIGURED", "detail": "缺环境变量" }
              }
            }
            """.trimIndent()
        )
        val parsed = parseBackendHealth(json)
        assertTrue(parsed != null)
        assertEquals("degraded", parsed!!.status)
        assertEquals("0.1.0", parsed.version)
        assertEquals(4, parsed.checks.size)
        val github = parsed.checks.first { it.name == "github" }
        assertEquals("degraded", github.status)
        assertEquals("NOT_CONFIGURED", github.reason)
        assertNull(parseBackendHealth(org.json.JSONObject("""{"status":"weird"}""")))
        assertNull(parseBackendHealth(org.json.JSONObject("""{"status":"ok"}""")))
        val emptyChecks = parseBackendHealth(org.json.JSONObject("""{"status":"ok","checks":{}}"""))
        assertTrue(emptyChecks != null && emptyChecks.checks.isEmpty())
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> ApiResult<T>.successValue(): T {
        assertTrue("expected Success but was $this", this is ApiResult.Success)
        return (this as ApiResult.Success<T>).value
    }

    private fun ApiResult<*>.failureValue(): ApiResult.Failure {
        assertTrue("expected Failure but was $this", this is ApiResult.Failure)
        return this as ApiResult.Failure
    }
}
