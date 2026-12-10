// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.jcef

/**
 * Pure: a page body in storage format turned into HTML a browser can edit, and back.
 *
 * Plain XHTML (paragraphs, headings, lists, tables) is edited as it is. Confluence's own elements (`ac:` and `ri:`:
 * macros, images, links to pages, mentions) are not HTML and would be lost or mangled by the browser, so each becomes a
 * placeholder holding its index, and its original text is kept here. Layouts and macros with a rich-text body (panels,
 * expands) become editable wrappers: only their own tags are kept, their content is edited like the rest. The edit
 * script serializes the edited body as XHTML with the placeholders as comments (`<!--ph:N-->`, `<!--phs:N-->` and
 * `<!--phe:N-->`), which [restore] replaces with the kept text.
 */
class EditableStorage private constructor(private val kept: List<String>) {
  /** [edited] (the serialized body) with Confluence's elements put back. */
  fun restore(edited: String): String = COMMENT.replace(edited) { m ->
    val i = m.groupValues[2].toInt()
    when (m.groupValues[1]) {
      "ph" -> kept.getOrNull(i)
      "phs" -> kept.getOrNull(i)?.substringBefore(SPLIT)
      else -> kept.getOrNull(i)?.substringAfter(SPLIT)
    } ?: ""
  }

  companion object {
    private val COMMENT = Regex("""<!--(ph|phs|phe):(\d+)-->""")
    private val NAME = Regex("""ac:name="([^"]*)"""")
    private val TITLE = Regex("""ri:(?:content-title|filename|value)="([^"]*)"""")
    private val LAYOUT = setOf("ac:layout", "ac:layout-section", "ac:layout-cell")
    private const val SPLIT = "\u0000"
    private const val BODY = "<ac:rich-text-body>"
    private const val BODY_END = "</ac:rich-text-body>"

    /** The editable HTML for [storage], and what turns the edited body back into storage format. */
    fun of(storage: String): Pair<String, EditableStorage> {
      val kept = ArrayList<String>()
      return convert(storage, kept) to EditableStorage(kept)
    }

    private fun convert(s: String, kept: MutableList<String>): String {
      val out = StringBuilder()
      var i = 0
      while (i < s.length) {
        val start = nextElement(s, i)
        if (start < 0) {
          out.append(s, i, s.length)
          break
        }
        out.append(s, i, start)
        val openEnd = s.indexOf('>', start)
        if (openEnd < 0) {
          out.append(s, start, s.length)
          break
        }
        val end = elementEnd(s, openEnd)
        out.append(element(s.substring(start, end), s.substring(start + 1, openEnd).substringBefore(' ').trimEnd('/'), kept))
        i = end
      }
      return out.toString()
    }

    private fun element(text: String, tag: String, kept: MutableList<String>): String {
      val openEnd = text.indexOf('>') + 1
      val selfClosing = text.endsWith("/>") && openEnd == text.length
      val index = kept.size
      if (tag in LAYOUT && !selfClosing) {
        val close = text.lastIndexOf("</")
        kept.add(text.substring(0, openEnd) + SPLIT + text.substring(close))
        return """<div class="ph-wrap ph-${tag.removePrefix("ac:")}" data-ph="$index">${convert(text.substring(openEnd, close), kept)}</div>"""
      }
      val body = if (tag == "ac:structured-macro") text.indexOf(BODY) else -1
      val bodyEnd = text.lastIndexOf(BODY_END)
      if (body >= 0 && bodyEnd > body) {
        kept.add(text.substring(0, body + BODY.length) + SPLIT + text.substring(bodyEnd))
        val name = escape(NAME.find(text)?.groupValues?.get(1).orEmpty())
        return """<div class="ph-wrap ph-macro-body" data-ph="$index" data-label="$name">${convert(text.substring(body + BODY.length, bodyEnd), kept)}</div>"""
      }
      kept.add(text)
      return """<span class="ph-keep" contenteditable="false" data-ph="$index">${escape(label(text, tag))}</span>"""
    }

    /** What a placeholder shows: the macro's name, or the page, file or user an element points at. */
    private fun label(text: String, tag: String): String {
      val name = NAME.find(text)?.groupValues?.get(1)
      val title = TITLE.find(text)?.groupValues?.get(1)
      return when {
        tag == "ac:image" -> "🖼 ${title.orEmpty()}"
        tag == "ac:link" -> "🔗 ${title ?: plain(text)}"
        name != null -> "⚙ $name"
        else -> tag.substringAfter(':')
      }.trim()
    }

    private fun plain(text: String) = text.replace(Regex("<!\\[CDATA\\[|]]>|<[^>]*>"), "").trim()

    private fun escape(t: String) = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun nextElement(s: String, from: Int): Int {
      val ac = s.indexOf("<ac:", from)
      val ri = s.indexOf("<ri:", from)
      return if (ac < 0) ri else if (ri < 0) ac else minOf(ac, ri)
    }

    /** The end of the element whose start tag ends at [openEnd], counting nested `ac:` and `ri:` tags and skipping CDATA. */
    private fun elementEnd(s: String, openEnd: Int): Int {
      if (s[openEnd - 1] == '/') return openEnd + 1
      var depth = 1
      var i = openEnd + 1
      while (i < s.length && depth > 0) {
        val step = step(s, i)
        depth += step.first
        i = step.second
      }
      return i
    }

    /** At [i]: the change in depth and where to continue. */
    private fun step(s: String, i: Int): Pair<Int, Int> {
      fun after(token: String) = s.indexOf(token, i).let { if (it < 0) s.length else it + token.length }
      return when {
        s.startsWith("<![CDATA[", i) -> 0 to after("]]>")
        s.startsWith("</ac:", i) || s.startsWith("</ri:", i) -> -1 to after(">")
        s.startsWith("<ac:", i) || s.startsWith("<ri:", i) -> {
          val end = after(">")
          (if (s[end - 2] == '/') 0 else 1) to end
        }
        else -> 0 to i + 1
      }
    }
  }
}
