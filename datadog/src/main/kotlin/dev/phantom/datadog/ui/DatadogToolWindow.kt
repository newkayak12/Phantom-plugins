// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.components.ActionLink
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.content.ContentFactory
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import dev.phantom.datadog.DatadogBundle
import dev.phantom.datadog.DatadogConfigurable
import dev.phantom.datadog.DatadogSettings
import dev.phantom.datadog.TimeRange
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.JComponent
import javax.swing.JPanel

class DatadogToolWindowFactory : ToolWindowFactory, DumbAware {
  override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
    toolWindow.contentManager.addContent(ContentFactory.getInstance().createContent(DatadogToolWindowPanel(project), null, false))
  }
}

/** The tabs under one time range picker; each tab reads the picked range when it asks Datadog. */
class DatadogToolWindowPanel(project: Project) : JPanel(BorderLayout()) {
  val tabs = JBTabbedPane()

  init {
    tabs.addTab(DatadogBundle.message("tab.dashboards"), DashboardsPanel(project))
    tabs.addTab(DatadogBundle.message("tab.logs"), LogsPanel(project))
    tabs.addTab(DatadogBundle.message("tab.apm"), SpansPanel(project))
    add(JPanel(FlowLayout(FlowLayout.LEFT, 6, 2)).apply {
      add(JBLabel(DatadogBundle.message("range.label")))
      add(rangeBox())
    }, BorderLayout.NORTH)
    add(tabs, BorderLayout.CENTER)
  }

  companion object {
    /** A picker of [TimeRange] that starts at and writes the range kept in the settings. */
    fun rangeBox(onChange: (TimeRange) -> Unit = {}): ComboBox<TimeRange> = ComboBox(TimeRange.entries.toTypedArray()).apply {
      selectedItem = DatadogSettings.getInstance().range
      addActionListener {
        val picked = selectedItem as? TimeRange ?: return@addActionListener
        DatadogSettings.getInstance().range = picked
        onChange(picked)
      }
    }
  }
}

/**
 * What the tabs share: a status line under the content, and [load], which runs a request on a pooled thread and gives
 * its result back on the EDT. Without keys it shows a link to the settings instead of asking.
 */
abstract class DatadogTab(protected val project: Project) : JPanel(BorderLayout()) {
  private val status = JBLabel().apply { foreground = UIUtil.getContextHelpForeground() }
  private val configure = ActionLink(DatadogBundle.message("status.configure")) {
    ShowSettingsUtil.getInstance().showSettingsDialog(project, DatadogConfigurable::class.java)
  }

  protected fun statusBar(): JComponent = JPanel(FlowLayout(FlowLayout.LEFT, 6, 2)).apply {
    border = JBUI.Borders.customLineTop(JBUI.CurrentTheme.ToolWindow.borderColor())
    add(status)
    add(configure)
  }

  protected fun say(text: String) {
    status.text = text
    configure.isVisible = !DatadogSettings.getInstance().isConfigured
  }

  /** [work] off the EDT, then [done] on it; a failure becomes the status line. */
  protected fun <T> load(work: () -> T, done: (T) -> Unit) {
    if (!DatadogSettings.getInstance().isConfigured) {
      say(DatadogBundle.message("status.not.configured"))
      return
    }
    say(DatadogBundle.message("status.loading"))
    ApplicationManager.getApplication().executeOnPooledThread {
      val result = runCatching(work)
      ApplicationManager.getApplication().invokeLater({
        result.fold(done) { say(it.message ?: it.toString()) }
      }, ModalityState.any()) { project.isDisposed }
    }
  }
}
