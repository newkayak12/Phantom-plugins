// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** A widget of a dashboard; [key] is its position (`2`, `2.0` for the first child of the third), unique in the dashboard. */
data class Widget(val key: String, val type: String, val title: String, val definition: JsonObject, val children: List<Widget>)

/** A dashboard as `GET /api/v1/dashboard/{id}` returns it; [variables] are the template variables with their defaults. */
data class Dashboard(val id: String, val title: String, val description: String, val widgets: List<Widget>, val variables: Map<String, String>) {
  /** Every widget, groups and their children too, in order. */
  fun allWidgets(): List<Widget> = flatten(widgets)

  private fun flatten(list: List<Widget>): List<Widget> = list.flatMap { listOf(it) + flatten(it.children) }

  companion object {
    /** Pure: the dashboard of [json]; a template variable without a default stands for every value, `*`. */
    fun parse(json: JsonObject): Dashboard {
      val variables = json.objects("template_variables").mapNotNull { v ->
        val name = v.string("name") ?: return@mapNotNull null
        name to (v.array("defaults").firstOrNull()?.takeIf { it.isJsonPrimitive }?.asString ?: v.string("default") ?: "*")
      }.toMap()
      return Dashboard(json.string("id").orEmpty(), json.string("title").orEmpty(), json.string("description").orEmpty(),
        widgets(json.objects("widgets"), ""), variables)
    }

    private fun widgets(list: List<JsonObject>, prefix: String): List<Widget> = list.mapIndexed { i, w ->
      val key = "$prefix$i"
      val definition = w.obj("definition") ?: JsonObject()
      Widget(key, definition.string("type").orEmpty(), definition.string("title").orEmpty(), definition,
        widgets(definition.objects("widgets"), "$key."))
    }

    private val VARIABLE = Regex("""\$([A-Za-z0-9_-]+)(\.value)?""")

    /** Pure: [query] with each known `$name` (or `$name.value`) replaced by its default. */
    fun substitute(query: String, variables: Map<String, String>): String =
      VARIABLE.replace(query) { m -> variables[m.groupValues[1]] ?: m.value }
  }
}

/** One line of a timeseries widget; null values are gaps. */
data class Line(val name: String, val points: List<Pair<Long, Double?>>)

/** What a widget draws. */
sealed interface WidgetData {
  data class Series(val lines: List<Line>) : WidgetData
  data class Value(val value: Double?) : WidgetData
  data class Bars(val bars: List<Pair<String, Double>>) : WidgetData
}

/**
 * The data of a dashboard's widgets for a time range. A request with `queries` and `formulas` goes to
 * `/api/v2/query/timeseries` or `/scalar`; a legacy request with `q` to `/api/v1/query`.
 */
class DashboardData(private val client: DatadogClient, private val variables: Map<String, String>, private val from: Long, private val to: Long) {
  /**
   * Pure apart from [client]: the data of every widget that draws data, fetched on [executor]. A widget that fails
   * has its error as the result; the others are not affected.
   */
  fun loadAll(dashboard: Dashboard, executor: Executor): Map<String, Result<WidgetData>> {
    val futures = dashboard.allWidgets().filter { it.type in DATA_TYPES }.associate { w ->
      w.key to CompletableFuture.supplyAsync({ runCatching { load(w) } }, executor)
    }
    return futures.mapValues { it.value.join() }
  }

  fun load(widget: Widget): WidgetData {
    val requests = widget.definition.objects("requests")
    return when (widget.type) {
      "timeseries" -> WidgetData.Series(requests.flatMap { r -> if (r.has("queries")) formulaSeries(r) else legacySeries(r) })
      "query_value" -> WidgetData.Value(requests.firstNotNullOfOrNull { r -> if (r.has("queries")) scalarRows(r).firstOrNull()?.second else legacyValue(r) })
      "toplist" -> WidgetData.Bars(
        requests.flatMap { r -> if (r.has("queries")) scalarRows(r) else legacySeries(r).map { it.name to aggregate(it.points, "avg") } }
          .filter { !it.second.isNaN() }.sortedByDescending { it.second }.take(TOP),
      )
      else -> error("No data for ${widget.type}")
    }
  }

  private fun formulaBody(type: String, r: JsonObject): JsonObject {
    val queries = JsonArray()
    r.objects("queries").forEach { q ->
      val copy = q.deepCopy()
      copy.string("query")?.let { copy.addProperty("query", Dashboard.substitute(it, variables)) }
      queries.add(copy)
    }
    val formulas = (r.get("formulas") as? JsonArray)?.deepCopy() ?: JsonArray().apply {
      r.objects("queries").mapNotNull { it.string("name") }.forEach { add(JsonObject().apply { addProperty("formula", it) }) }
    }
    return JsonObject().apply {
      add("data", JsonObject().apply {
        addProperty("type", type)
        add("attributes", JsonObject().apply {
          addProperty("from", from)
          addProperty("to", to)
          add("queries", queries)
          add("formulas", formulas)
        })
      })
    }
  }

  private fun formulaSeries(r: JsonObject): List<Line> {
    val a = client.post("/api/v2/query/timeseries", formulaBody("timeseries_request", r)).obj("data")?.obj("attributes") ?: return emptyList()
    val times = a.array("times").map { it.asLong }
    val values = a.array("values")
    val formulas = r.objects("formulas")
    return a.objects("series").mapIndexed { i, s ->
      val row = (values.getOrNull(i) as? JsonArray)?.map { it.doubleOrNull() }.orEmpty()
      val tags = s.array("group_tags").joinToString(",") { it.asString }
      val formula = s.number("query_index")?.toInt()?.let { formulas.getOrNull(it) }
      val name = tags.ifEmpty { formula?.string("alias") ?: formula?.string("formula") ?: "series ${i + 1}" }
      Line(name, times.zip(row))
    }
  }

  /** The label and value of each row of a scalar answer (one row without groups). */
  private fun scalarRows(r: JsonObject): List<Pair<String, Double>> {
    val a = client.post("/api/v2/query/scalar", formulaBody("scalar_request", r)).obj("data")?.obj("attributes") ?: return emptyList()
    val columns = a.objects("columns")
    val numbers = columns.firstOrNull { it.string("type") == "number" }?.array("values").orEmpty()
    val groups = columns.firstOrNull { it.string("type") == "group" }?.array("values").orEmpty()
    return numbers.mapIndexedNotNull { i, v ->
      val value = v.doubleOrNull() ?: return@mapIndexedNotNull null
      label(groups.getOrNull(i)) to value
    }
  }

  private fun label(group: JsonElement?): String = when (group) {
    is JsonArray -> group.joinToString(",") { it.asString }
    is JsonPrimitive -> group.asString
    else -> ""
  }

  private fun legacySeries(r: JsonObject): List<Line> {
    val q = r.string("q") ?: return emptyList()
    val path = "/api/v1/query?from=${from / 1000}&to=${to / 1000}&query=${DatadogClient.encode(Dashboard.substitute(q, variables))}"
    return client.get(path).objects("series").map { s ->
      val points = s.array("pointlist").mapNotNull { p -> (p as? JsonArray)?.let { it[0].asDouble.toLong() to it[1].doubleOrNull() } }
      Line(s.string("scope")?.takeIf { it != "*" } ?: s.string("display_name") ?: s.string("expression").orEmpty(), points)
    }
  }

  private fun legacyValue(r: JsonObject): Double? =
    legacySeries(r).firstOrNull()?.let { aggregate(it.points, r.string("aggregator") ?: "avg") }?.takeIf { !it.isNaN() }

  companion object {
    val DATA_TYPES = setOf("timeseries", "query_value", "toplist")
    private const val TOP = 10

    /** Pure: [points] reduced as a query value widget's `aggregator` says; NaN without values. */
    fun aggregate(points: List<Pair<Long, Double?>>, aggregator: String): Double {
      val values = points.mapNotNull { it.second }
      if (values.isEmpty()) return Double.NaN
      return when (aggregator) {
        "last" -> values.last()
        "sum" -> values.sum()
        "min" -> values.min()
        "max" -> values.max()
        else -> values.average()
      }
    }
  }
}
