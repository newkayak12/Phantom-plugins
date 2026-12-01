// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jsontools.dto

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

enum class DtoLanguage(val extension: String) { JAVA("java"), KOTLIN("kt") }

/**
 * Turns a JSON sample into Java records or Kotlin data classes. Keys missing from some array elements or holding null become
 * nullable; a key that is not already a camelCase identifier keeps its JSON name through Jackson's @JsonProperty.
 */
object DtoGenerator {
  private const val JSON_PROPERTY = "com.fasterxml.jackson.annotation.JsonProperty"
  private const val JAVA_LIST = "java.util.List"

  /**
   * [standalone] renders a whole file with package and imports; otherwise only the declarations, with qualified names, for
   * pasting into an existing file.
   */
  fun generate(json: String, rootName: String, language: DtoLanguage, packageName: String? = null, standalone: Boolean = true): String {
    val root = JsonParser.parseString(json)
    val samples = when {
      root.isJsonObject -> listOf(root)
      root.isJsonArray && root.asJsonArray.any { it.isJsonObject } -> root.asJsonArray.filter { it.isJsonObject }
      else -> throw IllegalArgumentException("JSON must be an object or an array of objects")
    }
    val model = Model()
    model.shape(typeName(rootName), samples.map { it.asJsonObject })
    return Renderer(language, standalone).render(model.shapes, packageName)
  }

  private sealed interface Type
  private enum class Scalar(val java: String, val boxed: String, val kotlin: String) : Type {
    INT("int", "Integer", "Int"), LONG("long", "Long", "Long"), DOUBLE("double", "Double", "Double"),
    BOOLEAN("boolean", "Boolean", "Boolean"), STRING("String", "String", "String"),
  }
  private object Unknown : Type
  private data class Ref(val name: String) : Type
  private data class ListOf(val element: Type) : Type

  private class Field(val key: String, val name: String, val type: Type, val nullable: Boolean)
  private class Shape(val name: String) { val fields = mutableListOf<Field>() }

  private class Model {
    val shapes = mutableListOf<Shape>()

    fun shape(wanted: String, objects: List<JsonObject>): Shape {
      var name = wanted
      var n = 2
      while (shapes.any { it.name == name }) name = wanted + n++
      // Registered before the fields, so the root comes first and nested types follow in key order.
      val shape = Shape(name).also { shapes += it }
      val keys = LinkedHashSet<String>().apply { objects.forEach { addAll(it.keySet()) } }
      for (key in keys) {
        val present = objects.filter { it.has(key) }.map { it.get(key) }
        val values = present.filterNot { it.isJsonNull }
        val type = infer(values, key)
        val nullable = type == Unknown || present.size < objects.size || values.size < present.size
        shape.fields += Field(key, fieldName(key), type, nullable)
      }
      return shape
    }

    private fun infer(values: List<JsonElement>, key: String): Type = when {
      values.isEmpty() -> Unknown
      values.all { it.isJsonObject } -> Ref(shape(typeName(key), values.map { it.asJsonObject }).name)
      values.all { it.isJsonArray } ->
        ListOf(infer(values.flatMap { (it as JsonArray).filterNot(JsonElement::isJsonNull) }, singular(key)))
      values.all { it.isJsonPrimitive } -> scalar(values.map { it.asJsonPrimitive })
      else -> Unknown
    }

    private fun scalar(values: List<com.google.gson.JsonPrimitive>): Type = when {
      values.all { it.isString } -> Scalar.STRING
      values.all { it.isBoolean } -> Scalar.BOOLEAN
      values.all { it.isNumber } -> values.maxOf { numberKind(it.asString) }
      else -> Unknown
    }

    private fun numberKind(text: String): Scalar = when {
      text.any { it == '.' || it == 'e' || it == 'E' } -> Scalar.DOUBLE
      text.toIntOrNull() != null -> Scalar.INT
      text.toLongOrNull() != null -> Scalar.LONG
      else -> Scalar.DOUBLE
    }
  }

  private class Renderer(val language: DtoLanguage, val standalone: Boolean) {
    var usesJsonProperty = false
    var usesList = false

    fun render(shapes: List<Shape>, packageName: String?): String {
      val body = if (language == DtoLanguage.JAVA) java(shapes) else shapes.joinToString("\n") { kotlin(it) }
      if (!standalone) return body
      val header = StringBuilder()
      if (!packageName.isNullOrEmpty()) header.append("package ").append(packageName).append(if (language == DtoLanguage.JAVA) ";" else "").append("\n\n")
      val imports = buildList {
        if (usesJsonProperty) add(JSON_PROPERTY)
        if (usesList && language == DtoLanguage.JAVA) add(JAVA_LIST)
      }
      if (imports.isNotEmpty()) {
        imports.forEach { header.append("import ").append(it).append(if (language == DtoLanguage.JAVA) ";\n" else "\n") }
        header.append("\n")
      }
      return header.toString() + body
    }

    private fun annotation(field: Field): String {
      if (field.name == field.key) return ""
      usesJsonProperty = true
      val name = if (standalone) "JsonProperty" else JSON_PROPERTY
      return "@$name(\"" + field.key.replace("\\", "\\\\").replace("\"", "\\\"") + "\") "
    }

    private fun java(shapes: List<Shape>): String {
      val root = shapes.first()
      val nested = shapes.drop(1).joinToString("") { "\n" + javaRecord(it, "  ") }
      return javaRecord(root, "", nested)
    }

    private fun javaRecord(shape: Shape, indent: String, nested: String = ""): String {
      val components = shape.fields.joinToString(",\n") { "$indent    " + annotation(it) + javaType(it.type, it.nullable) + " " + it.name }
      val head = if (components.isEmpty()) "${indent}public record ${shape.name}()" else "${indent}public record ${shape.name}(\n$components\n$indent)"
      return if (nested.isEmpty()) "$head {\n$indent}\n" else "$head {$nested}\n"
    }

    private fun javaType(type: Type, nullable: Boolean): String = when (type) {
      is Scalar -> if (nullable) type.boxed else type.java
      Unknown -> "Object"
      is Ref -> type.name
      is ListOf -> {
        usesList = true
        (if (standalone) "List" else JAVA_LIST) + "<" + javaType(type.element, true) + ">"
      }
    }

    private fun kotlin(shape: Shape): String {
      if (shape.fields.isEmpty()) return "class ${shape.name}\n"
      val params = shape.fields.joinToString("") { "  " + annotation(it) + "val " + it.name + ": " + kotlinType(it.type) + (if (it.nullable) "?" else "") + ",\n" }
      return "data class ${shape.name}(\n$params)\n"
    }

    private fun kotlinType(type: Type): String = when (type) {
      is Scalar -> type.kotlin
      Unknown -> "Any"
      is Ref -> type.name
      is ListOf -> "List<" + kotlinType(type.element) + (if (type.element == Unknown) "?" else "") + ">"
    }
  }

  private val KEYWORDS = setOf(
    "abstract", "as", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue", "default", "do",
    "double", "else", "enum", "extends", "false", "final", "finally", "float", "for", "fun", "goto", "if", "implements", "import",
    "in", "instanceof", "int", "interface", "is", "long", "native", "new", "null", "object", "package", "private", "protected",
    "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this", "throw", "throws", "transient",
    "true", "try", "typealias", "typeof", "val", "var", "void", "volatile", "when", "while", "record", "yield",
  )

  private fun words(key: String): List<String> = key.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }

  internal fun fieldName(key: String): String {
    val words = words(key)
    if (words.isEmpty()) return "field"
    var name = words.first().let { if (it.all(Char::isUpperCase)) it.lowercase() else it.replaceFirstChar(Char::lowercaseChar) } +
      words.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
    if (name.first().isDigit()) name = "_$name"
    return if (name in KEYWORDS) name + "_" else name
  }

  internal fun typeName(key: String): String {
    val name = words(key).joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
    return when {
      name.isEmpty() -> "Item"
      name.first().isDigit() -> "_$name"
      else -> name
    }
  }

  private fun singular(key: String): String = when {
    key.endsWith("ies") && key.length > 3 -> key.dropLast(3) + "y"
    key.endsWith("s") && !key.endsWith("ss") && key.length > 1 -> key.dropLast(1)
    else -> key + "Item"
  }
}
