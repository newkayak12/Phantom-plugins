// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.ui

import com.intellij.icons.AllIcons
import com.intellij.ide.BrowserUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.ui.JBSplitter
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.update.UiNotifyConnector
import dev.phantom.atlassian.AtlassianBundle
import dev.phantom.atlassian.AtlassianSettings
import dev.phantom.atlassian.JiraClient
import dev.phantom.atlassian.JiraIssue
import dev.phantom.atlassian.JiraIssueDetail
import dev.phantom.atlassian.JiraTransition
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.ListSelectionModel
import javax.swing.table.DefaultTableModel

/**
 * Issues by JQL above, the selected issue below: description, the history of its status, and Transition..., which
 * offers what its workflow allows. The list is asked for when the tab is first shown, on Enter and on Refresh.
 */
class JiraPanel(project: Project) : AtlassianTab(project) {
  private val settings get() = AtlassianSettings.getInstance()
  private val jql = JBTextField(settings.state.jql ?: JiraClient.DEFAULT_JQL)
  private val model = object : DefaultTableModel(COLUMNS.map { AtlassianBundle.message(it) }.toTypedArray(), 0) {
    override fun isCellEditable(row: Int, column: Int) = false
  }
  private val table = JBTable(model).apply { selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION; name = "jira.issues" }
  private val detail = JBTextArea().apply { isEditable = false; lineWrap = true; wrapStyleWord = true; border = JBUI.Borders.empty(6); name = "jira.detail" }
  private val transition = JButton(AtlassianBundle.message("jira.transition")).apply { isEnabled = false; name = "jira.transition" }
  private val open = JButton(AtlassianBundle.message("action.open.browser")).apply { isEnabled = false }
  private var issues = emptyList<JiraIssue>()

  init {
    val refresh = JButton(AllIcons.Actions.Refresh).apply { toolTipText = AtlassianBundle.message("action.refresh"); addActionListener { refresh() } }
    jql.addActionListener { refresh() }
    add(JPanel(BorderLayout(4, 0)).apply { border = JBUI.Borders.empty(4); add(jql, BorderLayout.CENTER); add(refresh, BorderLayout.EAST) }, BorderLayout.NORTH)
    val lower = JPanel(BorderLayout()).apply {
      add(JBScrollPane(detail), BorderLayout.CENTER)
      add(JPanel(FlowLayout(FlowLayout.LEFT, 4, 2)).apply { add(transition); add(open) }, BorderLayout.SOUTH)
    }
    add(JBSplitter(true, 0.5f).apply { firstComponent = JBScrollPane(table); secondComponent = lower }, BorderLayout.CENTER)
    add(statusBar(), BorderLayout.SOUTH)
    table.selectionModel.addListSelectionListener { if (!it.valueIsAdjusting) showSelected() }
    transition.addActionListener { chooseTransition() }
    open.addActionListener { selected()?.let { issue -> settings.siteUrl()?.let { BrowserUtil.browse("$it/browse/${issue.key}") } } }
    UiNotifyConnector.doWhenFirstShown(this) { refresh() }
  }

  private fun selected(): JiraIssue? = issues.getOrNull(table.selectedRow)

  fun refresh() {
    val query = jql.text.trim().ifEmpty { JiraClient.DEFAULT_JQL }
    settings.state.jql = query
    load(AtlassianBundle.message("status.loading"), { settings.jira().search(query) }) { show(it) }
  }

  internal fun show(found: List<JiraIssue>) {
    issues = found
    model.rowCount = 0
    found.forEach { model.addRow(arrayOf(it.key, it.summary, it.status, it.assignee.orEmpty(), it.updated?.take(16)?.replace('T', ' ').orEmpty())) }
    detail.text = ""
    say(AtlassianBundle.message("jira.count", found.size))
  }

  private fun showSelected() {
    val issue = selected()
    transition.isEnabled = issue != null
    open.isEnabled = issue != null
    if (issue == null) return
    load(AtlassianBundle.message("status.loading"), { settings.jira().issue(issue.key) }) {
      if (selected()?.key == it.issue.key) {
        detail.text = text(it)
        detail.caretPosition = 0
        say(issue.key)
      }
    }
  }

  private fun chooseTransition() {
    val issue = selected() ?: return
    load(AtlassianBundle.message("status.loading"), { settings.jira().transitions(issue.key) }) { list ->
      say(issue.key)
      JBPopupFactory.getInstance().createPopupChooserBuilder(list)
        .setTitle(AtlassianBundle.message("jira.transition.title", issue.key))
        .setRenderer(com.intellij.ui.SimpleListCellRenderer.create("") { t: JiraTransition -> "${t.name}  →  ${t.to.orEmpty()}" })
        .setItemChosenCallback { apply(issue, it) }
        .createPopup().showUnderneathOf(transition)
    }
  }

  private fun apply(issue: JiraIssue, t: JiraTransition) {
    load(AtlassianBundle.message("status.working"), { settings.jira().transition(issue.key, t.id) }) { refresh() }
  }

  companion object {
    private val COLUMNS = listOf("jira.column.key", "jira.column.summary", "jira.column.status", "jira.column.assignee", "jira.column.updated")

    /** Pure: what the lower pane shows of an issue. */
    fun text(d: JiraIssueDetail): String = buildString {
      appendLine("${d.issue.key}  ${d.issue.summary}")
      appendLine(listOfNotNull(d.issue.status, d.issue.type, d.issue.priority, d.issue.assignee).joinToString("  ·  "))
      if (d.description.isNotEmpty()) appendLine().appendLine(d.description)
      appendLine().appendLine(AtlassianBundle.message("jira.history"))
      if (d.statusHistory.isEmpty()) appendLine("  " + AtlassianBundle.message("jira.history.none"))
      d.statusHistory.forEach { appendLine("  ${it.at.take(16).replace('T', ' ')}  ${it.from.orEmpty()} → ${it.to.orEmpty()}  (${it.author.orEmpty()})") }
    }.trimEnd()
  }
}
