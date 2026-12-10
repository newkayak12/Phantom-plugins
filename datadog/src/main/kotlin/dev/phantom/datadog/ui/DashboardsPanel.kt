// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog.ui

import com.intellij.icons.AllIcons
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.testFramework.LightVirtualFile
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.SearchTextField
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import dev.phantom.datadog.DashboardSummary
import dev.phantom.datadog.DatadogBundle
import dev.phantom.datadog.DatadogSettings
import java.awt.BorderLayout
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import javax.swing.DefaultListModel
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.event.DocumentEvent

/** The dashboards of the organization, fetched when the tab is first shown or on Refresh, filtered by title as typed. */
class DashboardsPanel(project: Project) : DatadogTab(project) {
  private val search = SearchTextField(false)
  private val model = DefaultListModel<DashboardSummary>()
  val list = JBList(model).apply {
    cellRenderer = SimpleListCellRenderer.create("") { d: DashboardSummary -> d.title }
  }
  private var all: List<DashboardSummary> = emptyList()
  private var loaded = false

  init {
    val refresh = JButton(AllIcons.Actions.Refresh).apply {
      toolTipText = DatadogBundle.message("action.refresh")
      addActionListener { refresh() }
    }
    add(JPanel(BorderLayout()).apply {
      add(search, BorderLayout.CENTER)
      add(refresh, BorderLayout.EAST)
    }, BorderLayout.NORTH)
    add(JBScrollPane(list), BorderLayout.CENTER)
    add(statusBar(), BorderLayout.SOUTH)
    search.addDocumentListener(object : DocumentAdapter() {
      override fun textChanged(e: DocumentEvent) = showFiltered()
    })
    object : DoubleClickListener() {
      override fun onDoubleClick(event: MouseEvent): Boolean = openSelected()
    }.installOn(list)
    list.addKeyListener(object : KeyAdapter() {
      override fun keyPressed(e: KeyEvent) {
        if (e.keyCode == KeyEvent.VK_ENTER) openSelected()
      }
    })
  }

  // nothing is fetched when the tool window is created, only when this tab is first shown
  override fun addNotify() {
    super.addNotify()
    if (!loaded) {
      loaded = true
      refresh()
    }
  }

  fun refresh() {
    load({ DatadogSettings.getInstance().client().dashboards() }) {
      all = it.sortedBy { d -> d.title.lowercase() }
      showFiltered()
    }
  }

  private fun showFiltered() {
    val shown = filter(all, search.text)
    model.clear()
    model.addAll(shown)
    say(DatadogBundle.message("dashboards.count", shown.size, all.size))
  }

  private fun openSelected(): Boolean {
    val d = list.selectedValue ?: return false
    DashboardFile.open(project, d.id, d.title)
    return true
  }

  companion object {
    /** Pure: the dashboards whose title contains every word of [text], ignoring case. */
    fun filter(all: List<DashboardSummary>, text: String): List<DashboardSummary> {
      val words = text.lowercase().split(' ').filter { it.isNotBlank() }
      return all.filter { d -> words.all { it in d.title.lowercase() } }
    }
  }
}

/** A dashboard opened as an editor tab; one tab per dashboard. The JCEF view is in the `dev.phantom.datadog.jcef` module. */
class DashboardFile(val id: String, title: String) : LightVirtualFile(title.ifBlank { id }) {
  init {
    isWritable = false
  }

  override fun equals(other: Any?): Boolean = other is DashboardFile && other.id == id

  override fun hashCode(): Int = id.hashCode()

  companion object {
    fun open(project: Project, id: String, title: String) {
      FileEditorManager.getInstance(project).openFile(DashboardFile(id, title), true)
    }
  }
}
