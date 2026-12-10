// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Records the calls and answers each with the next canned body. */
class FakeTransport(vararg answers: String) : DatadogTransport {
  private val queue = ArrayDeque(answers.toList())
  val calls = ArrayList<Triple<String, String, String?>>()

  @Synchronized override fun send(method: String, path: String, body: String?): String {
    calls += Triple(method, path, body)
    return queue.removeFirstOrNull() ?: "{}"
  }
}

class DatadogClientTest {
  @Test fun onlyTheKnownSitesGetTheKeys() {
    assertEquals("https://api.datadoghq.com", DatadogSites.apiUrl("datadoghq.com"))
    assertEquals("https://api.us3.datadoghq.com", DatadogSites.apiUrl("us3.datadoghq.com"))
    assertEquals("https://api.ddog-gov.com", DatadogSites.apiUrl("ddog-gov.com"))
    assertNull(DatadogSites.apiUrl("evil.example"))
    assertEquals("https://app.datadoghq.eu", DatadogSites.appUrl("datadoghq.eu"))
    assertEquals("https://us5.datadoghq.com", DatadogSites.appUrl("us5.datadoghq.com"))
  }

  @Test fun validateReadsTheAnswer() {
    val transport = FakeTransport("""{"valid":true}""")
    assertTrue(DatadogClient(transport).validate())
    assertEquals(Triple("GET", "/api/v1/validate", null), transport.calls.single())
  }

  @Test fun tokenIsValidatedByListingOneDashboard() {
    val transport = FakeTransport("""{"dashboards":[{"id":"abc-123","title":"Web"}]}""")
    assertTrue(DatadogClient(transport, DatadogAuth.TOKEN).validate())
    assertEquals(Triple("GET", "/api/v1/dashboard?count=1", null), transport.calls.single())
  }

  @Test fun rejectedTokenFailsValidation() {
    val transport = DatadogTransport { _, _, _ -> throw DatadogError("forbidden", 403) }
    val error = assertThrows(DatadogError::class.java) { DatadogClient(transport, DatadogAuth.TOKEN).validate() }
    assertEquals(403, error.status)
  }

  @Test fun keysSendBothKeyHeaders() {
    assertEquals(
      mapOf("DD-API-KEY" to "api", "DD-APPLICATION-KEY" to "app"),
      HttpDatadogTransport.authHeaders(DatadogAuth.KEYS, listOf("api", "app")),
    )
    assertThrows(DatadogError::class.java) { HttpDatadogTransport.authHeaders(DatadogAuth.KEYS, listOf("api", "")) }
  }

  @Test fun tokenSendsOnlyTheBearerHeader() {
    assertEquals(mapOf("Authorization" to "Bearer pat"), HttpDatadogTransport.authHeaders(DatadogAuth.TOKEN, listOf("pat")))
    assertThrows(DatadogError::class.java) { HttpDatadogTransport.authHeaders(DatadogAuth.TOKEN, listOf("")) }
  }

  @Test fun dashboardsAreListed() {
    val transport = FakeTransport("""{"dashboards":[{"id":"abc-123","title":"Web","author_handle":"kim@example.com"},{"title":"no id"}]}""")
    assertEquals(listOf(DashboardSummary("abc-123", "Web", "kim@example.com", null)), DatadogClient(transport).dashboards())
  }

  @Test fun logSearchPostsTheFilterAndReadsTheRows() {
    val transport = FakeTransport(
      """{"data":[{"id":"L1","attributes":{"timestamp":"2026-12-01T10:00:00Z","status":"error","service":"web","message":"boom","attributes":{"http":{"status_code":500}}}}]}""",
    )
    val logs = DatadogClient(transport).logs("service:web", TimeRange.MINUTES_15)
    val (method, path, body) = transport.calls.single()
    assertEquals("POST" to "/api/v2/logs/events/search", method to path)
    val json = JsonParser.parseString(body).asJsonObject
    assertEquals("service:web", json.getAsJsonObject("filter").get("query").asString)
    assertEquals("now-15m", json.getAsJsonObject("filter").get("from").asString)
    assertEquals("-timestamp", json.get("sort").asString)
    assertEquals(100, json.getAsJsonObject("page").get("limit").asInt)
    val log = logs.single()
    assertEquals(listOf("2026-12-01T10:00:00Z", "error", "web", "boom"), listOf(log.timestamp, log.status, log.service, log.message))
    assertTrue(log.attributes, log.attributes.contains("\"status_code\": 500"))
  }

  @Test fun spanSearchWrapsTheRequestAndReadsDuration() {
    val transport = FakeTransport(
      """{"data":[
        {"id":"S1","attributes":{"service":"web","resource_name":"GET /","start_timestamp":"2026-12-01T10:00:00Z","trace_id":"777",
          "custom":{"duration":2500000},"status":"ok"}},
        {"id":"S2","attributes":{"service":"db","resource_name":"select","start_timestamp":"2026-12-01T10:00:00Z",
          "end_timestamp":"2026-12-01T10:00:00.004Z","custom":{"error":{"message":"x"}}}}]}""",
    )
    val spans = DatadogClient(transport).spans("service:web env:prod", TimeRange.HOUR)
    val body = JsonParser.parseString(transport.calls.single().third).asJsonObject.getAsJsonObject("data")
    assertEquals("search_request", body.get("type").asString)
    assertEquals("service:web env:prod", body.getAsJsonObject("attributes").getAsJsonObject("filter").get("query").asString)
    assertEquals(2.5, spans[0].durationMs!!, 0.001)
    assertEquals("777", spans[0].traceId)
    assertEquals("ok", spans[0].status)
    assertEquals(4.0, spans[1].durationMs!!, 0.001)
    assertEquals("error", spans[1].status)
  }

  @Test fun errorsBecomeOneLine() {
    assertEquals("HTTP 403: ${DatadogBundle.message("error.403")}: Forbidden", DatadogJson.errorText(403, """{"errors":["Forbidden"]}"""))
    assertEquals("HTTP 400: bad query", DatadogJson.errorText(400, """{"errors":[{"detail":"bad query"}]}"""))
    assertEquals("HTTP 500", DatadogJson.errorText(500, "oops"))
  }
}
