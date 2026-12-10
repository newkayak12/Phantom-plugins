// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.jcef

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

/**
 * Pure: a Jira description in ADF (Atlassian Document Format) turned into HTML a browser can edit, and back.
 *
 * Text, headings, lists, quotes, code blocks, rules and tables become HTML; adf.js turns the edited HTML into ADF
 * again. Other nodes (mentions, emoji, images, panels...) would not survive that, so each becomes a placeholder
 * holding its index, which adf.js writes as `{"type":"ph","n":N}` and [restore] replaces with the original node.
 */
class EditableAdf private constructor(private val kept: List<JsonObject>) {
  /** [edited] (the document adf.js made) with the kept nodes put back. */
  fun restore(edited: JsonObject): JsonObject {
    fun fix(node: JsonObject): JsonObject {
      if (node.get("type")?.asString == "ph") return kept.getOrNull(node.get("n").asInt)?.deepCopy() ?: text(" ")
      val content = node.getAsJsonArray("content") ?: return node
      node.add("content", JsonArray().apply { content.filterIsInstance<JsonObject>().forEach { add(fix(it)) } })
      return node
    }
    return fix(edited.deepCopy())
  }

  companion object {
    private val BLOCK = mapOf("paragraph" to "p", "blockquote" to "blockquote", "bulletList" to "ul", "orderedList" to "ol", "listItem" to "li",
      "table" to "table", "tableRow" to "tr", "tableHeader" to "th", "tableCell" to "td")
    private val MARK = mapOf("strong" to "strong", "em" to "em", "underline" to "u", "strike" to "s", "code" to "code")

    /** The editable HTML for [doc] (null: an empty description), and what turns the edited document back. */
    fun of(doc: JsonObject?): Pair<String, EditableAdf> {
      val kept = ArrayList<JsonObject>()
      val html = StringBuilder()
      doc?.getAsJsonArray("content")?.forEach { node(it, html, kept) }
      return html.toString().ifEmpty { "<p><br></p>" } to EditableAdf(kept)
    }

    private fun node(element: JsonElement, out: StringBuilder, kept: MutableList<JsonObject>) {
      val n = element as? JsonObject ?: return
      val type = n.get("type")?.asString
      val children = { n.getAsJsonArray("content")?.forEach { node(it, out, kept) } }
      when {
        type == "text" -> text(n, out)
        type == "hardBreak" -> out.append("<br>")
        type == "rule" -> out.append("<hr>")
        type == "heading" -> {
          val level = n.getAsJsonObject("attrs")?.get("level")?.asInt?.coerceIn(1, 6) ?: 1
          out.append("<h$level>"); children(); out.append("</h$level>")
        }
        type == "codeBlock" -> {
          out.append("<pre>")
          n.getAsJsonArray("content")?.filterIsInstance<JsonObject>()?.forEach { out.append(escape(it.get("text")?.asString.orEmpty())) }
          out.append("</pre>")
        }
        type in BLOCK -> {
          val tag = BLOCK.getValue(type!!)
          out.append("<$tag>"); children(); out.append("</$tag>")
        }
        else -> {
          out.append("""<span class="ph-keep" contenteditable="false" data-ph="${kept.size}">${escape(label(n))}</span>""")
          kept.add(n)
        }
      }
    }

    private fun text(n: JsonObject, out: StringBuilder) {
      val marks = n.getAsJsonArray("marks")?.filterIsInstance<JsonObject>().orEmpty()
      val open = StringBuilder()
      val close = StringBuilder()
      marks.forEach { m ->
        val type = m.get("type")?.asString
        val href = m.getAsJsonObject("attrs")?.get("href")?.asString
        when {
          type == "link" && href != null -> { open.append("<a href=\"${escape(href)}\">"); close.insert(0, "</a>") }
          type in MARK -> { open.append("<${MARK[type]}>"); close.insert(0, "</${MARK[type]}>") }
        }
      }
      out.append(open).append(escape(n.get("text")?.asString.orEmpty())).append(close)
    }

    /** What a placeholder shows: the mention's name, the emoji, or the node's type. */
    private fun label(n: JsonObject): String {
      val attrs = n.getAsJsonObject("attrs")
      fun attr(name: String) = attrs?.get(name)?.takeIf { it.isJsonPrimitive }?.asString
      return when (n.get("type")?.asString) {
        "mention" -> attr("text") ?: "@"
        "emoji" -> attr("text") ?: attr("shortName") ?: "emoji"
        "inlineCard", "blockCard" -> "🔗 ${attr("url").orEmpty()}"
        "mediaSingle", "mediaGroup", "media" -> "🖼"
        else -> "⚙ ${n.get("type")?.asString.orEmpty()}"
      }.trim()
    }

    private fun text(t: String) = JsonObject().apply { addProperty("type", "text"); addProperty("text", t) }

    private fun escape(t: String) = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
  }
}
