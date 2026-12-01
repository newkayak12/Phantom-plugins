// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.elastic

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException

/** A response laid out as a table: one column per field, in the order the fields first appear. */
data class ElasticTable(val columns: List<String>, val rows: List<List<String>>)

object ElasticResult {
  private val pretty = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

  /**
   * Search hits become one row each (`_id`, `_index`, then the flattened `_source`), an array such as a `_cat`
   * response one row per element, and any other object one row. Nested objects become dotted columns; arrays stay one JSON cell.
   */
  fun table(body: String): ElasticTable {
    val json = parse(body) ?: return ElasticTable(listOf("response"), listOf(listOf(body)))
    val hits = (json as? JsonObject)?.getAsJsonObject("hits")?.getAsJsonArray("hits")
    val rows: List<Map<String, String>> = when {
      hits != null -> hits.map { hit ->
        val o = hit.asJsonObject
        LinkedHashMap<String, String>().apply {
          o.get("_id")?.let { put("_id", text(it)) }
          o.get("_index")?.let { put("_index", text(it)) }
          o.getAsJsonObject("_source")?.let { flatten("", it, this) }
        }
      }
      json.isJsonArray -> json.asJsonArray.map { e ->
        LinkedHashMap<String, String>().apply { if (e.isJsonObject) flatten("", e.asJsonObject, this) else put("value", text(e)) }
      }
      json.isJsonObject -> listOf(LinkedHashMap<String, String>().apply { flatten("", json.asJsonObject, this) })
      else -> listOf(mapOf("value" to text(json)))
    }
    val columns = LinkedHashSet<String>()
    rows.forEach { columns.addAll(it.keys) }
    return ElasticTable(columns.toList(), rows.map { row -> columns.map { row[it].orEmpty() } })
  }

  /** The response indented for the raw view; a body that is not JSON is returned as it is. */
  fun raw(body: String): String = parse(body)?.let(pretty::toJson) ?: body

  private fun parse(body: String): JsonElement? = try {
    if (body.isBlank()) null else JsonParser.parseString(body)
  }
  catch (_: JsonSyntaxException) {
    null
  }

  private fun flatten(prefix: String, o: JsonObject, into: MutableMap<String, String>) {
    for ((key, value) in o.entrySet()) {
      if (value.isJsonObject && value.asJsonObject.size() > 0) flatten("$prefix$key.", value.asJsonObject, into) else into["$prefix$key"] = text(value)
    }
  }

  private fun text(e: JsonElement): String = when {
    e.isJsonNull -> "null"
    e.isJsonPrimitive -> e.asString
    else -> e.toString()
  }
}
