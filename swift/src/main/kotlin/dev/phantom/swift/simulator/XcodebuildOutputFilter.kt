// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.execution.filters.Filter
import com.intellij.execution.filters.LazyFileHyperlinkInfo
import com.intellij.openapi.editor.markup.EffectType
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor

/**
 * Turns the compiler diagnostics xcodebuild prints (`/path/File.swift:12:5: error: message`, also warning and note) into
 * links that open the file at that line and column, as Xcode's issue navigator does.
 */
class XcodebuildOutputFilter(private val project: Project) : Filter {
  override fun applyFilter(line: String, entireLength: Int): Filter.Result? {
    val diagnostic = parse(line) ?: return null
    val lineStart = entireLength - line.length
    val end = lineStart + diagnostic.locationEnd
    val link = LazyFileHyperlinkInfo(project, diagnostic.path, diagnostic.line - 1, diagnostic.column - 1)
    val attributes = if (diagnostic.severity == "error") ERROR_LINK else null
    return Filter.Result(lineStart, end, link, attributes)
  }

  data class Diagnostic(val path: String, val line: Int, val column: Int, val severity: String, val message: String, val locationEnd: Int)

  companion object {
    private val PATTERN = Regex("""^(/[^:]+):(\d+):(?:(\d+):)? (error|warning|note): (.*)$""")
    private val ERROR_LINK = TextAttributes(JBColor.RED, null, JBColor.RED, EffectType.LINE_UNDERSCORE, 0)

    /** 1-based line and column (1 when xcodebuild gives none); null for any other line. */
    internal fun parse(line: String): Diagnostic? {
      val match = PATTERN.find(line.trimEnd('\n', '\r')) ?: return null
      val groups = match.groupValues
      // The link covers path:line:column, the part Xcode's own log makes clickable
      val locationEnd = (match.groups[3] ?: match.groups[2])!!.range.last + 1
      return Diagnostic(groups[1], groups[2].toInt(), groups[3].toIntOrNull() ?: 1, groups[4], groups[5], locationEnd)
    }
  }
}
