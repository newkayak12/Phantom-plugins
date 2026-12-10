// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Reading Datadog's JSON: missing and null fields are the same, and an error body becomes one line of text. */
object DatadogJson {
  fun parse(text: String): JsonObject =
    runCatching { JsonParser.parseString(text).asJsonObject }.getOrElse { throw DatadogError(DatadogBundle.message("error.unreadable")) }

  /** Datadog answers `{"errors":["..."]}` or `{"errors":[{"detail":"..."}]}`; else the status alone. */
  fun errorText(status: Int, body: String): String {
    val json = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
    val parts = json?.array("errors").orEmpty().mapNotNull { e ->
      when {
        e.isJsonPrimitive -> e.asString
        e is JsonObject -> e.string("detail") ?: e.string("title")
        else -> null
      }
    }
    val hint = when (status) {
      401 -> DatadogBundle.message("error.401")
      403 -> DatadogBundle.message("error.403")
      404 -> DatadogBundle.message("error.404")
      else -> null
    }
    return listOfNotNull("HTTP $status", hint, parts.joinToString("; ").ifEmpty { null }).joinToString(": ")
  }
}

internal fun JsonObject.obj(name: String): JsonObject? = get(name) as? JsonObject

internal fun JsonObject.string(name: String): String? = get(name)?.takeIf { it.isJsonPrimitive }?.asString

internal fun JsonObject.number(name: String): Double? =
  get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble

internal fun JsonObject.array(name: String): List<JsonElement> = (get(name) as? JsonArray)?.toList().orEmpty()

internal fun JsonObject.objects(name: String): List<JsonObject> = array(name).filterIsInstance<JsonObject>()

/** A JSON number or null as a Double; Datadog writes gaps in a series as null. */
internal fun JsonElement.doubleOrNull(): Double? = takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble
