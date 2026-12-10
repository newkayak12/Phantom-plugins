// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import java.time.Duration
import java.time.Instant

/** The time ranges the tabs offer; [key] is Datadog's date math (`now-15m`). */
enum class TimeRange(val key: String, val millis: Long) {
  MINUTES_15("15m", Duration.ofMinutes(15).toMillis()),
  HOUR("1h", Duration.ofHours(1).toMillis()),
  HOURS_4("4h", Duration.ofHours(4).toMillis()),
  DAY("1d", Duration.ofDays(1).toMillis()),
  WEEK("7d", Duration.ofDays(7).toMillis());

  val label: String get() = DatadogBundle.message("range.$key")

  override fun toString(): String = label
}

data class DashboardSummary(val id: String, val title: String, val author: String?, val modified: String?)

/** One log event; [attributes] is everything Datadog returned for it, pretty-printed. */
data class LogEvent(val id: String, val timestamp: String, val status: String, val service: String, val message: String, val attributes: String)

/** One span; [durationMs] is null when Datadog gave neither a duration nor both timestamps. */
data class SpanEvent(
  val id: String,
  val timestamp: String,
  val service: String,
  val resource: String,
  val durationMs: Double?,
  val status: String,
  val traceId: String?,
  val attributes: String,
)

/** The Datadog REST API calls of the plugin; every call goes through [transport], so never on the EDT. */
class DatadogClient(private val transport: DatadogTransport, private val auth: DatadogAuth = DatadogAuth.KEYS) {
  /**
   * Whether the credentials are valid. Keys: `GET /api/v1/validate`. That endpoint needs an API key, so a token is checked
   * by listing one dashboard instead; a rejected token comes back as a [DatadogError].
   */
  fun validate(): Boolean = when (auth) {
    DatadogAuth.KEYS -> DatadogJson.parse(transport.send("GET", "/api/v1/validate", null)).get("valid")?.asBoolean == true
    DatadogAuth.TOKEN -> DatadogJson.parse(transport.send("GET", "/api/v1/dashboard?count=1", null)).has("dashboards")
  }

  fun dashboards(): List<DashboardSummary> =
    DatadogJson.parse(transport.send("GET", "/api/v1/dashboard", null)).objects("dashboards").mapNotNull { d ->
      val id = d.string("id") ?: return@mapNotNull null
      DashboardSummary(id, d.string("title").orEmpty(), d.string("author_handle"), d.string("modified_at"))
    }

  fun dashboard(id: String): JsonObject = DatadogJson.parse(transport.send("GET", "/api/v1/dashboard/${encode(id)}", null))

  fun post(path: String, body: JsonObject): JsonObject = DatadogJson.parse(transport.send("POST", path, body.toString()))

  fun get(path: String): JsonObject = DatadogJson.parse(transport.send("GET", path, null))

  /** The newest 100 log events matching [query] in [range]. */
  fun logs(query: String, range: TimeRange): List<LogEvent> =
    DatadogJson.parse(transport.send("POST", "/api/v2/logs/events/search", searchBody(query, range).toString())).objects("data").map { e ->
      val a = e.obj("attributes") ?: JsonObject()
      LogEvent(e.string("id").orEmpty(), a.string("timestamp").orEmpty(), a.string("status").orEmpty(), a.string("service").orEmpty(),
        a.string("message").orEmpty(), PRETTY.toJson(e))
    }

  /** The newest 100 spans matching [query] in [range]. */
  fun spans(query: String, range: TimeRange): List<SpanEvent> {
    val body = JsonObject().apply {
      add("data", JsonObject().apply {
        addProperty("type", "search_request")
        add("attributes", searchBody(query, range))
      })
    }
    return DatadogJson.parse(transport.send("POST", "/api/v2/spans/events/search", body.toString())).objects("data").map { e ->
      val a = e.obj("attributes") ?: JsonObject()
      val start = a.string("start_timestamp")
      SpanEvent(
        e.string("id").orEmpty(), start.orEmpty(), a.string("service").orEmpty(), a.string("resource_name").orEmpty(),
        durationMs(a), spanStatus(a), a.string("trace_id"), PRETTY.toJson(e),
      )
    }
  }

  companion object {
    private val PRETTY = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun encode(text: String): String = java.net.URLEncoder.encode(text, Charsets.UTF_8).replace("+", "%20")

    /** Pure: the filter, sort and page both search APIs take. */
    fun searchBody(query: String, range: TimeRange): JsonObject = JsonObject().apply {
      add("filter", JsonObject().apply {
        addProperty("query", query.ifBlank { "*" })
        addProperty("from", "now-${range.key}")
        addProperty("to", "now")
      })
      addProperty("sort", "-timestamp")
      add("page", JsonObject().apply { addProperty("limit", 100) })
    }

    /** `custom.duration` is in nanoseconds; without it the span's two timestamps. */
    private fun durationMs(a: JsonObject): Double? {
      a.obj("custom")?.number("duration")?.let { return it / 1_000_000 }
      val start = a.string("start_timestamp")?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
      val end = a.string("end_timestamp")?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
      return Duration.between(start, end).toNanos() / 1_000_000.0
    }

    private fun spanStatus(a: JsonObject): String =
      a.string("status") ?: a.obj("attributes")?.string("status") ?: a.obj("custom")?.string("status")
        ?: if (a.obj("custom")?.get("error") != null) "error" else ""
  }
}
