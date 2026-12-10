// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

import java.util.Locale

/**
 * Pure: a dashboard as HTML (charts as inline SVG) for the JCEF tab, and as text for when JCEF is not available.
 * Widgets the plugin does not draw are cards linking to the dashboard on the Datadog site.
 */
object DashboardRenderer {
  private val COLORS = listOf("#3d8fe0", "#e0803d", "#4caf50", "#c94f9e", "#9c7be0", "#d6b33a")
  private const val WIDTH = 560
  private const val HEIGHT = 160
  private const val LEFT = 48
  private const val LEGEND = 8

  fun escape(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

  fun body(d: Dashboard, data: Map<String, Result<WidgetData>>, appUrl: String): String = buildString {
    val link = "$appUrl/dashboard/${d.id}"
    append("<h1>").append(escape(d.title)).append("</h1>")
    if (d.description.isNotBlank()) append("<p class=\"muted\">").append(lines(d.description)).append("</p>")
    append("<div class=\"grid\">")
    d.widgets.forEach { append(widget(it, data, link)) }
    append("</div>")
  }

  private fun widget(w: Widget, data: Map<String, Result<WidgetData>>, link: String): String = when (w.type) {
    "group" -> buildString {
      append("<section class=\"group\"><h2>").append(escape(w.title)).append("</h2><div class=\"grid\">")
      w.children.forEach { append(widget(it, data, link)) }
      append("</div></section>")
    }
    "note" -> card(w.title, "<div class=\"note\">${lines(w.definition.string("content").orEmpty())}</div>")
    in DashboardData.DATA_TYPES -> {
      val result = data[w.key]
      val content = when {
        result == null -> "<p class=\"muted\">${escape(DatadogBundle.message("dashboard.loading"))}</p>"
        result.isFailure -> "<p class=\"error\">${escape(result.exceptionOrNull()?.message ?: "")}</p>"
        else -> draw(result.getOrThrow())
      }
      card(w.title, content)
    }
    else -> placeholder(w, link)
  }

  fun placeholder(w: Widget, link: String): String = card(
    w.title.ifBlank { w.type },
    "<p class=\"muted\">${escape(DatadogBundle.message("dashboard.unsupported", w.type))}</p>" +
      "<a href=\"${escape(link)}\">${escape(DatadogBundle.message("dashboard.open"))}</a>",
  )

  private fun card(title: String, content: String) = "<div class=\"card\"><h3>${escape(title)}</h3>$content</div>"

  private fun lines(text: String) = escape(text).replace("\n", "<br>")

  private fun draw(data: WidgetData): String = when (data) {
    is WidgetData.Series -> svg(data.lines)
    is WidgetData.Value -> "<div class=\"value\">${data.value?.let(::format) ?: "–"}</div>"
    is WidgetData.Bars -> bars(data.bars)
  }

  /** A line chart of [lines] scaled to their common range, with the highest and lowest value on the left and a legend. */
  fun svg(lines: List<Line>): String {
    val points = lines.flatMap { l -> l.points.mapNotNull { p -> p.second?.let { p.first to it } } }
    if (points.isEmpty()) return "<p class=\"muted\">${escape(DatadogBundle.message("dashboard.no.data"))}</p>"
    val minX = points.minOf { it.first }
    val maxX = points.maxOf { it.first }.coerceAtLeast(minX + 1)
    var minY = points.minOf { it.second }
    var maxY = points.maxOf { it.second }
    if (minY == maxY) {
      minY -= 1
      maxY += 1
    }
    fun x(t: Long) = LEFT + (t - minX).toDouble() / (maxX - minX) * (WIDTH - LEFT - 4)
    fun y(v: Double) = 4 + (maxY - v) / (maxY - minY) * (HEIGHT - 8)
    return buildString {
      append("<svg class=\"chart\" viewBox=\"0 0 $WIDTH $HEIGHT\" width=\"100%\" preserveAspectRatio=\"none\">")
      append("<text x=\"2\" y=\"12\">").append(format(maxY)).append("</text>")
      append("<text x=\"2\" y=\"${HEIGHT - 2}\">").append(format(minY)).append("</text>")
      append("<line x1=\"$LEFT\" y1=\"${HEIGHT - 4}\" x2=\"$WIDTH\" y2=\"${HEIGHT - 4}\" class=\"axis\"/>")
      lines.forEachIndexed { i, line ->
        segments(line.points).forEach { segment ->
          append("<polyline fill=\"none\" stroke-width=\"1.5\" stroke=\"").append(COLORS[i % COLORS.size]).append("\" points=\"")
          append(segment.joinToString(" ") { "%.1f,%.1f".format(Locale.ROOT, x(it.first), y(it.second)) })
          append("\"/>")
        }
      }
      append("</svg><div class=\"legend\">")
      lines.take(LEGEND).forEachIndexed { i, line ->
        append("<span><i style=\"background:").append(COLORS[i % COLORS.size]).append("\"></i>").append(escape(line.name)).append("</span>")
      }
      if (lines.size > LEGEND) append("<span>+").append(lines.size - LEGEND).append("</span>")
      append("</div>")
    }
  }

  /** The runs of [points] without gaps. */
  private fun segments(points: List<Pair<Long, Double?>>): List<List<Pair<Long, Double>>> {
    val result = ArrayList<List<Pair<Long, Double>>>()
    var current = ArrayList<Pair<Long, Double>>()
    for ((t, v) in points) {
      if (v == null) {
        if (current.isNotEmpty()) result += current
        current = ArrayList()
      } else current += t to v
    }
    if (current.isNotEmpty()) result += current
    return result
  }

  private fun bars(bars: List<Pair<String, Double>>): String {
    if (bars.isEmpty()) return "<p class=\"muted\">${escape(DatadogBundle.message("dashboard.no.data"))}</p>"
    val max = bars.maxOf { kotlin.math.abs(it.second) }.takeIf { it > 0 } ?: 1.0
    return bars.joinToString("", "<div class=\"bars\">", "</div>") { (name, value) ->
      val width = "%.1f".format(Locale.ROOT, kotlin.math.abs(value) / max * 100)
      "<div class=\"bar\"><span class=\"label\">${escape(name.ifEmpty { "–" })}</span>" +
        "<span class=\"track\"><span style=\"width:$width%\"></span></span><span class=\"num\">${format(value)}</span></div>"
    }
  }

  /** Pure: [v] short, as Datadog shows values: 1234567 is 1.23M, 0.5 is 0.5. */
  fun format(v: Double): String {
    val a = kotlin.math.abs(v)
    return when {
      a >= 1e9 -> "%.2fB".format(Locale.ROOT, v / 1e9)
      a >= 1e6 -> "%.2fM".format(Locale.ROOT, v / 1e6)
      a >= 1e4 -> "%.1fk".format(Locale.ROOT, v / 1e3)
      a == Math.floor(a) -> "%.0f".format(Locale.ROOT, v)
      else -> "%.2f".format(Locale.ROOT, v)
    }
  }
}

/** Pure: a dashboard as text, for when JCEF is not available. */
object DashboardText {
  /** The same dashboard as text: titles, values, the last value of each line, bars and notes. */
  fun of(d: Dashboard, data: Map<String, Result<WidgetData>>, appUrl: String): String = buildString {
    appendLine(d.title)
    if (d.description.isNotBlank()) appendLine(d.description)
    appendLine("$appUrl/dashboard/${d.id}")
    fun write(w: Widget, indent: String) {
      appendLine()
      appendLine(indent + w.title.ifBlank { w.type })
      val result = data[w.key]
      when {
        w.type == "group" -> w.children.forEach { write(it, "$indent  ") }
        w.type == "note" -> appendLine(indent + w.definition.string("content").orEmpty())
        result == null -> appendLine(indent + DatadogBundle.message("dashboard.unsupported", w.type))
        result.isFailure -> appendLine(indent + result.exceptionOrNull()?.message.orEmpty())
        else -> data(result.getOrThrow()).forEach { appendLine(indent + it) }
      }
    }
    d.widgets.forEach { write(it, "") }
  }

  /** The lines of a widget's data: its value, its bars, or the last value of each line. */
  private fun data(r: WidgetData): List<String> = when (r) {
    is WidgetData.Value -> listOf(r.value?.let(::format) ?: "–")
    is WidgetData.Bars -> r.bars.map { "${it.first}  ${format(it.second)}" }
    is WidgetData.Series -> r.lines.map { l -> "${l.name}  ${l.points.lastOrNull { it.second != null }?.second?.let(::format) ?: "–"}" }
  }

  private fun format(v: Double) = DashboardRenderer.format(v)
}
