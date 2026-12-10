// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog.ui

import com.intellij.ide.BrowserUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import dev.phantom.datadog.DatadogBundle
import dev.phantom.datadog.DatadogSettings
import dev.phantom.datadog.LogEvent
import dev.phantom.datadog.SpanEvent
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.event.MouseEvent
import java.util.Locale
import javax.swing.Action
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.table.AbstractTableModel

/**
 * A query field, Search, a table of the newest 100 results in the tool window's time range, and a dialog with the
 * full result on double click. Nothing is asked until Search (or Enter in the field).
 */
abstract class EventSearchPanel<T>(project: Project, private val columns: List<String>) : DatadogTab(project) {
  val query = JBTextField()
  private var rows: List<T> = emptyList()
  val model = object : AbstractTableModel() {
    override fun getRowCount() = rows.size
    override fun getColumnCount() = columns.size
    override fun getColumnName(column: Int) = columns[column]
    override fun getValueAt(row: Int, column: Int): Any = cells(rows[row])[column]
  }
  private val table = JBTable(model)

  init {
    query.text = savedQuery()
    query.emptyText.text = DatadogBundle.message("search.hint")
    query.addActionListener { search() }
    add(JPanel(BorderLayout()).apply {
      add(query, BorderLayout.CENTER)
      add(JButton(DatadogBundle.message("action.search")).apply { addActionListener { search() } }, BorderLayout.EAST)
    }, BorderLayout.NORTH)
    add(JBScrollPane(table), BorderLayout.CENTER)
    add(statusBar(), BorderLayout.SOUTH)
    object : DoubleClickListener() {
      override fun onDoubleClick(event: MouseEvent): Boolean {
        val row = table.selectedRow.takeIf { it >= 0 } ?: return false
        details(rows[table.convertRowIndexToModel(row)])
        return true
      }
    }.installOn(table)
  }

  fun search() {
    val text = query.text.trim()
    saveQuery(text)
    val range = DatadogSettings.getInstance().range
    load({ fetch(text, range) }) {
      rows = it
      model.fireTableDataChanged()
      say(DatadogBundle.message("search.count", it.size))
    }
  }

  protected abstract fun fetch(query: String, range: dev.phantom.datadog.TimeRange): List<T>
  protected abstract fun cells(row: T): List<String>
  protected abstract fun details(row: T)
  protected abstract fun savedQuery(): String
  protected abstract fun saveQuery(text: String)

  /** A dialog with [text]; [trace] adds Open Trace in Browser. */
  protected fun showText(title: String, text: String, trace: String? = null) {
    object : DialogWrapper(project) {
      init {
        this.title = title
        isModal = false
        init()
      }

      override fun createCenterPanel(): JComponent = JBScrollPane(JBTextArea(text).apply {
        isEditable = false
        border = JBUI.Borders.empty(8)
      }).apply { preferredSize = Dimension(JBUI.scale(640), JBUI.scale(480)) }

      override fun createLeftSideActions(): Array<Action> = if (trace == null) emptyArray() else arrayOf(
        object : DialogWrapperAction(DatadogBundle.message("apm.open.trace")) {
          override fun doAction(e: java.awt.event.ActionEvent) = BrowserUtil.browse(trace)
        },
      )

      override fun createActions(): Array<Action> = arrayOf(okAction)
    }.show()
  }

  protected fun time(iso: String): String = iso.take(19).replace('T', ' ')
}

class LogsPanel(project: Project) : EventSearchPanel<LogEvent>(
  project,
  listOf("logs.time", "logs.status", "logs.service", "logs.message").map { DatadogBundle.message(it) },
) {
  override fun fetch(query: String, range: dev.phantom.datadog.TimeRange) = DatadogSettings.getInstance().client().logs(query, range)
  override fun cells(row: LogEvent) = listOf(time(row.timestamp), row.status, row.service, row.message.lineSequence().firstOrNull().orEmpty())
  override fun details(row: LogEvent) = showText(DatadogBundle.message("logs.event", row.service), row.attributes)
  override fun savedQuery() = DatadogSettings.getInstance().state.logQuery.orEmpty()
  override fun saveQuery(text: String) {
    DatadogSettings.getInstance().state.logQuery = text
  }
}

class SpansPanel(project: Project) : EventSearchPanel<SpanEvent>(
  project,
  listOf("apm.time", "apm.service", "apm.resource", "apm.duration", "apm.status").map { DatadogBundle.message(it) },
) {
  override fun fetch(query: String, range: dev.phantom.datadog.TimeRange) = DatadogSettings.getInstance().client().spans(query, range)
  override fun cells(row: SpanEvent) =
    listOf(time(row.timestamp), row.service, row.resource, row.durationMs?.let { "%.2f ms".format(Locale.ROOT, it) }.orEmpty(), row.status)
  override fun details(row: SpanEvent) = showText(DatadogBundle.message("apm.span", row.resource), row.attributes, traceUrl(row))
  override fun savedQuery() = DatadogSettings.getInstance().state.spanQuery.orEmpty()
  override fun saveQuery(text: String) {
    DatadogSettings.getInstance().state.spanQuery = text
  }

  private fun traceUrl(row: SpanEvent): String? = row.traceId?.let { "${DatadogSettings.getInstance().appUrl()}/apm/trace/$it" }
}
