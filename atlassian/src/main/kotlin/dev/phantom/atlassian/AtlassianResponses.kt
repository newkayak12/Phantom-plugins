// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Reading Atlassian's JSON: missing and null fields are the same, and an error body becomes one line of text. */
object AtlassianResponses {
  fun parse(text: String): JsonObject =
    runCatching { JsonParser.parseString(text).asJsonObject }.getOrElse { throw AtlassianError(AtlassianBundle.message("error.unreadable")) }

  /** Jira answers `errorMessages` and `errors`, Confluence `message` or `errors[].title`; else the status alone. */
  fun errorText(status: Int, body: String): String {
    val json = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
    val parts = ArrayList<String>()
    if (json != null) {
      json.array("errorMessages").forEach { parts += it.asString }
      (json.get("errors") as? JsonObject)?.entrySet()?.forEach { parts += "${it.key}: ${it.value.asString}" }
      (json.get("errors") as? JsonArray)?.forEach { e -> (e as? JsonObject)?.string("title")?.let { parts += it } }
      json.string("message")?.let { parts += it }
    }
    val hint = when (status) {
      401 -> AtlassianBundle.message("error.401")
      403 -> AtlassianBundle.message("error.403")
      404 -> AtlassianBundle.message("error.404")
      else -> null
    }
    return listOfNotNull("HTTP $status", hint, parts.joinToString("; ").ifEmpty { null }).joinToString(": ")
  }
}

internal fun JsonObject.obj(name: String): JsonObject? = get(name) as? JsonObject

internal fun JsonObject.string(name: String): String? = get(name)?.takeIf { it.isJsonPrimitive }?.asString

internal fun JsonObject.array(name: String): List<JsonElement> = (get(name) as? JsonArray)?.toList().orEmpty()

internal fun JsonObject.objects(name: String): List<JsonObject> = array(name).filterIsInstance<JsonObject>()
