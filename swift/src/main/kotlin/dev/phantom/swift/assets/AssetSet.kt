// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.assets

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.awt.Color

/** One image or color entry of an asset catalog set's Contents.json, as Xcode's asset editor lays them out. */
internal data class AssetImage(val filename: String?, val label: String)

internal data class AssetColor(val color: Color, val label: String)

internal data class AssetSet(val images: List<AssetImage>, val colors: List<AssetColor>)

/** Reads the Contents.json of an .imageset, .colorset or .appiconset; unknown or broken entries are left out. */
internal object AssetSets {
  private val SET_EXTENSIONS = setOf("imageset", "colorset", "appiconset")

  fun isSetFolder(name: String): Boolean = name.substringAfterLast('.', "") in SET_EXTENSIONS

  fun parse(text: String): AssetSet {
    val root = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull() ?: return AssetSet(emptyList(), emptyList())
    val images = root.array("images").map { AssetImage(it.string("filename"), label(it)) }
    val colors = root.array("colors").mapNotNull { entry -> entry.obj("color")?.let(::color)?.let { AssetColor(it, label(entry)) } }
    return AssetSet(images, colors)
  }

  /** "iphone 60pt @2x dark": idiom, size, scale and appearances, the way Xcode labels each slot. */
  private fun label(entry: JsonObject): String {
    val appearances = entry.array("appearances").mapNotNull { it.string("value") }
    return (listOf(entry.string("idiom"), entry.string("size")?.let { it.substringBefore('x') + "pt" }, entry.string("scale")) + appearances)
      .filterNotNull()
      .joinToString(" ")
  }

  /**
   * Components are floats from 0 to 1 ("0.5"), integers from 0 to 255 ("128") or hex bytes ("0x80"), as Xcode writes
   * them. display-p3 is shown with the same numbers in sRGB, which is close but not exact for saturated colors.
   */
  private fun color(color: JsonObject): Color? {
    val components = color.obj("components") ?: return null
    fun component(name: String): Float? {
      val value = components.get(name)?.takeIf { it.isJsonPrimitive }?.asString?.trim() ?: return null
      return when {
        value.startsWith("0x", ignoreCase = true) -> value.substring(2).toIntOrNull(16)?.div(255f)
        '.' in value -> value.toFloatOrNull()
        else -> value.toIntOrNull()?.div(255f)
      }?.coerceIn(0f, 1f)
    }
    val alpha = component("alpha") ?: 1f
    component("white")?.let { return Color(it, it, it, alpha) }
    return Color(component("red") ?: return null, component("green") ?: return null, component("blue") ?: return null, alpha)
  }

  private fun JsonObject.array(name: String): List<JsonObject> =
    get(name)?.takeIf(JsonElement::isJsonArray)?.asJsonArray?.filter(JsonElement::isJsonObject)?.map(JsonElement::getAsJsonObject).orEmpty()

  private fun JsonObject.obj(name: String): JsonObject? = get(name)?.takeIf(JsonElement::isJsonObject)?.asJsonObject

  private fun JsonObject.string(name: String): String? = get(name)?.takeIf(JsonElement::isJsonPrimitive)?.asString
}
