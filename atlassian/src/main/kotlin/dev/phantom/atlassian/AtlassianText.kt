// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.intellij.openapi.util.text.StringUtil

/** Plain text of what Atlassian stores as documents, for lists, the agent and the description pane. */
object AtlassianText {
  private val BLOCKS = setOf("paragraph", "heading", "blockquote", "codeBlock", "rule", "listItem", "tableRow", "mediaSingle", "panel")

  /** Jira's Atlassian Document Format ([node] is a `doc`, or null) as text: one line per block, list items dashed. */
  fun fromAdf(node: JsonElement?): String {
    val out = StringBuilder()
    append(node as? JsonObject ?: return "", out)
    return out.toString().lines().joinToString("\n") { it.trimEnd() }.replace(Regex("\n{3,}"), "\n\n").trim()
  }

  private fun append(node: JsonObject, out: StringBuilder) {
    val type = node.string("type")
    when (type) {
      "text" -> out.append(node.string("text").orEmpty())
      "hardBreak" -> out.append('\n')
      "mention", "emoji", "status", "date" -> out.append(node.obj("attrs")?.let { it.string("text") ?: it.string("shortName") ?: it.string("timestamp") }.orEmpty())
      "inlineCard", "blockCard" -> out.append(node.obj("attrs")?.string("url").orEmpty())
      "listItem" -> out.append("- ")
    }
    node.objects("content").forEach { append(it, out) }
    if (type == "tableCell" || type == "tableHeader") out.append('\t')
    if (type in BLOCKS && !out.endsWith("\n")) out.append('\n')
  }

  /** Storage format or an excerpt as text: tags dropped, block ends as line breaks, entities decoded. */
  fun fromHtml(html: String): String {
    val lines = html
      .replace(Regex("(?i)<br\\s*/?>|</(p|h[1-6]|li|tr|div|pre|blockquote|table)>"), "\n")
      .replace(Regex("(?i)<li[^>]*>"), "- ")
      .replace(Regex("(?i)</t[dh]>"), "\t")
      .replace(Regex("(?s)<!\\[CDATA\\[(.*?)]]>"), "$1")
      .replace(Regex("<[^>]+>"), "")
    return StringUtil.unescapeXmlEntities(lines.replace("&nbsp;", " ")).lines().joinToString("\n") { it.trimEnd() }
      .replace(Regex("\n{3,}"), "\n\n").trim()
  }
}
