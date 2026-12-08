// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.components.ActionLink
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.content.ContentFactory
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import dev.phantom.atlassian.AtlassianBundle
import dev.phantom.atlassian.AtlassianConfigurable
import dev.phantom.atlassian.AtlassianSettings
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.JComponent
import javax.swing.JPanel

class AtlassianToolWindowFactory : ToolWindowFactory, DumbAware {
  override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
    val tabs = JBTabbedPane().apply {
      addTab(AtlassianBundle.message("tab.jira"), JiraPanel(project))
      addTab(AtlassianBundle.message("tab.confluence"), ConfluencePanel(project))
    }
    toolWindow.contentManager.addContent(ContentFactory.getInstance().createContent(tabs, null, false))
  }
}

/**
 * What both tabs share: a status line under the content, and [load], which runs a request on a pooled thread and gives
 * its result back on the EDT. A request the settings cannot make shows a link to them instead of an error.
 */
abstract class AtlassianTab(protected val project: Project) : JPanel(BorderLayout()) {
  private val status = JBLabel().apply { foreground = UIUtil.getContextHelpForeground() }
  private val configure = ActionLink(AtlassianBundle.message("status.configure")) {
    ShowSettingsUtil.getInstance().showSettingsDialog(project, AtlassianConfigurable::class.java)
  }

  protected fun statusBar(): JComponent = JPanel(FlowLayout(FlowLayout.LEFT, 6, 2)).apply {
    border = JBUI.Borders.customLineTop(JBUI.CurrentTheme.ToolWindow.borderColor())
    add(status)
    add(configure)
  }

  protected fun say(text: String) {
    status.text = text
    configure.isVisible = !AtlassianSettings.getInstance().isConfigured
  }

  /** [work] off the EDT, then [done] on it; a failure becomes the status line. Nothing is asked until the site is set. */
  protected fun <T> load(progress: String, work: () -> T, done: (T) -> Unit) {
    if (!AtlassianSettings.getInstance().isConfigured) {
      say(AtlassianBundle.message("status.not.configured"))
      return
    }
    say(progress)
    ApplicationManager.getApplication().executeOnPooledThread {
      val result = runCatching(work)
      ApplicationManager.getApplication().invokeLater({
        result.fold(done) { say(it.message ?: it.toString()) }
      }, ModalityState.any()) { project.isDisposed }
    }
  }
}
