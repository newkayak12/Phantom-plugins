// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.ui

import com.intellij.icons.AllIcons
import com.intellij.ide.BrowserUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.SimpleListCellRenderer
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
import dev.phantom.atlassian.JiraProject
import dev.phantom.atlassian.JiraTransition
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.ListSelectionModel
import javax.swing.table.DefaultTableModel

/**
 * A project dropdown and a quick filter on top, which write the JQL below them (the JQL can still be typed); the issues
 * found, and the selected one below: description, status history and Transition.... Enter or a double click opens the
 * issue in an editor tab with its comments. The list and the projects are asked for when the tab is first shown.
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
  private val projects = ComboBox<JiraProject?>().apply {
    renderer = SimpleListCellRenderer.create(AtlassianBundle.message("jira.project.all")) { p: JiraProject? ->
      p?.let { "${it.name}  (${it.key})" } ?: AtlassianBundle.message("jira.project.all")
    }
    isSwingPopup = false // the IDE's popup has speed search
  }
  private val filter = ComboBox(FILTERS.toTypedArray()).apply {
    renderer = SimpleListCellRenderer.create("") { f: String -> AtlassianBundle.message("jira.filter.$f") }
    selectedItem = settings.state.jiraFilter?.takeIf { it in FILTERS } ?: "mine"
  }
  private var filling = false

  init {
    val refresh = JButton(AllIcons.Actions.Refresh).apply { toolTipText = AtlassianBundle.message("action.refresh"); addActionListener { refresh() } }
    jql.addActionListener { refresh() }
    projects.addActionListener { if (!filling) pick() }
    filter.addActionListener { if (!filling) pick() }
    add(JPanel(BorderLayout(0, 4)).apply {
      border = JBUI.Borders.empty(4)
      add(JPanel(BorderLayout(4, 0)).apply { add(projects, BorderLayout.CENTER); add(filter, BorderLayout.EAST) }, BorderLayout.NORTH)
      add(JPanel(BorderLayout(4, 0)).apply { add(jql, BorderLayout.CENTER); add(refresh, BorderLayout.EAST) }, BorderLayout.CENTER)
    }, BorderLayout.NORTH)
    object : DoubleClickListener() {
      override fun onDoubleClick(event: MouseEvent): Boolean = openSelected()
    }.installOn(table)
    table.addKeyListener(object : KeyAdapter() {
      override fun keyPressed(e: KeyEvent) {
        if (e.keyCode == KeyEvent.VK_ENTER && openSelected()) e.consume()
      }
    })
    val lower = JPanel(BorderLayout()).apply {
      add(JBScrollPane(detail), BorderLayout.CENTER)
      add(JPanel(FlowLayout(FlowLayout.LEFT, 4, 2)).apply { add(transition); add(open) }, BorderLayout.SOUTH)
    }
    add(JBSplitter(true, 0.5f).apply { firstComponent = JBScrollPane(table); secondComponent = lower }, BorderLayout.CENTER)
    add(statusBar(), BorderLayout.SOUTH)
    table.selectionModel.addListSelectionListener { if (!it.valueIsAdjusting) showSelected() }
    transition.addActionListener { chooseTransition() }
    open.addActionListener { selected()?.let { issue -> settings.siteUrl()?.let { BrowserUtil.browse("$it/browse/${issue.key}") } } }
    UiNotifyConnector.doWhenFirstShown(this) {
      refresh()
      loadProjects()
    }
  }

  private fun loadProjects() {
    load(AtlassianBundle.message("status.loading"), { settings.jira().projects() }) { list ->
      filling = true
      projects.removeAllItems()
      projects.addItem(null)
      list.forEach(projects::addItem)
      projects.selectedItem = list.firstOrNull { it.key == settings.state.jiraProject }
      filling = false
      say(AtlassianBundle.message("jira.count", issues.size))
    }
  }

  /** A project or quick filter was picked: its JQL replaces the typed one and runs. */
  private fun pick() {
    val key = (projects.selectedItem as? JiraProject)?.key
    val quick = filter.selectedItem as? String ?: "mine"
    settings.state.jiraProject = key
    settings.state.jiraFilter = quick
    jql.text = JiraClient.jql(key, quick)
    refresh()
  }

  private fun openSelected(): Boolean {
    val issue = selected() ?: return false
    JiraIssueFile.open(project, issue.key)
    return true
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
    private val FILTERS = listOf("mine", "open", "recent", "all")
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
