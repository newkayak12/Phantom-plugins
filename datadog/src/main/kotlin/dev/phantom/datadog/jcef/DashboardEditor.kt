// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog.jcef

import com.intellij.ide.BrowserUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.jcef.JBCefApp
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.util.concurrency.AppExecutorUtil
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import dev.phantom.datadog.Dashboard
import dev.phantom.datadog.DashboardData
import dev.phantom.datadog.DashboardRenderer
import dev.phantom.datadog.DashboardText
import dev.phantom.datadog.DatadogBundle
import dev.phantom.datadog.DatadogSettings
import dev.phantom.datadog.TimeRange
import dev.phantom.datadog.ui.DashboardFile
import dev.phantom.datadog.ui.DatadogToolWindowPanel
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.network.CefRequest
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.beans.PropertyChangeListener
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingConstants

class DashboardEditorProvider : FileEditorProvider, DumbAware {
  override fun accept(project: Project, file: VirtualFile): Boolean = file is DashboardFile

  override fun createEditor(project: Project, file: VirtualFile): FileEditor = DashboardEditor(project, file as DashboardFile)

  override fun getEditorTypeId(): String = "dev.phantom.datadog.dashboard"

  override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.HIDE_DEFAULT_EDITOR
}

/**
 * A dashboard drawn from the REST API: the JCEF browser is created and the data fetched when the tab is first shown,
 * not when it is opened, so a restored tab in the background asks nothing. Without JCEF the dashboard shows as text.
 * Links open in the system browser; the view itself never navigates.
 */
class DashboardEditor(private val project: Project, private val file: DashboardFile) : UserDataHolderBase(), FileEditor {
  private val content = JPanel(BorderLayout())
  private val root = object : JPanel(BorderLayout()) {
    override fun addNotify() {
      super.addNotify()
      if (!started) {
        started = true
        reload()
      }
    }
  }
  private var started = false
  private var browser: JBCefBrowser? = null
  val range: ComboBox<TimeRange> = DatadogToolWindowPanel.rangeBox { reload() }
  val refresh = JButton(DatadogBundle.message("action.refresh")).apply { addActionListener { reload() } }

  init {
    root.add(JPanel(FlowLayout(FlowLayout.LEFT, 4, 2)).apply {
      add(range)
      add(refresh)
      add(JButton(DatadogBundle.message("dashboard.open")).apply {
        addActionListener { BrowserUtil.browse("${DatadogSettings.getInstance().appUrl()}/dashboard/${file.id}") }
      })
    }, BorderLayout.NORTH)
    root.add(content, BorderLayout.CENTER)
    message(DatadogBundle.message("status.loading"))
  }

  fun reload() {
    val settings = DatadogSettings.getInstance()
    if (!settings.isConfigured) return message(DatadogBundle.message("status.not.configured"))
    val picked = range.selectedItem as? TimeRange ?: settings.range
    ApplicationManager.getApplication().executeOnPooledThread {
      val result = runCatching {
        val client = settings.client()
        val dashboard = Dashboard.parse(client.dashboard(file.id))
        val to = System.currentTimeMillis()
        val data = DashboardData(client, dashboard.variables, to - picked.millis, to).loadAll(dashboard, WIDGETS)
        val app = settings.appUrl()
        document(dashboard.title, DashboardRenderer.body(dashboard, data, app)) to DashboardText.of(dashboard, data, app)
      }
      ApplicationManager.getApplication().invokeLater({
        result.fold({ show(it.first, it.second) }) { message(it.message ?: it.toString()) }
      }, ModalityState.any()) { Disposer.isDisposed(this) || project.isDisposed }
    }
  }

  private fun message(text: String) {
    content.removeAll()
    browser = null.also { browser?.let(Disposer::dispose) }
    content.add(JBLabel(text, SwingConstants.CENTER).apply { foreground = UIUtil.getContextHelpForeground() })
    content.revalidate()
    content.repaint()
  }

  private fun show(html: String, text: String) {
    browser?.let { return it.loadHTML(html) }
    content.removeAll()
    if (JBCefApp.isSupported()) {
      val created = JBCefBrowser.createBuilder().setOffScreenRendering(false).build()
      Disposer.register(this, created)
      created.jbCefClient.addRequestHandler(LinkHandler(), created.cefBrowser)
      created.loadHTML(html)
      browser = created
      content.add(created.component, BorderLayout.CENTER)
    } else {
      content.add(JBScrollPane(JBTextArea(text).apply { isEditable = false; border = JBUI.Borders.empty(8) }))
    }
    content.revalidate()
    content.repaint()
  }

  private class LinkHandler : CefRequestHandlerAdapter() {
    override fun onBeforeBrowse(browser: CefBrowser, frame: CefFrame, request: CefRequest, userGesture: Boolean, isRedirect: Boolean): Boolean {
      if (!userGesture) return false
      val url = request.url
      ApplicationManager.getApplication().invokeLater({ BrowserUtil.browse(url) }, ModalityState.any())
      return true
    }
  }

  override fun getComponent(): JComponent = root
  override fun getPreferredFocusedComponent(): JComponent? = browser?.component
  override fun getName(): String = DatadogBundle.message("tab.dashboards")
  override fun getFile(): VirtualFile = file
  override fun setState(state: FileEditorState) = Unit
  override fun isModified(): Boolean = false
  override fun isValid(): Boolean = true
  override fun addPropertyChangeListener(listener: PropertyChangeListener) = Unit
  override fun removePropertyChangeListener(listener: PropertyChangeListener) = Unit

  // the browser is registered as a child of this editor and goes with it
  override fun dispose() = Unit

  companion object {
    /** At most four widget queries at once, so a large dashboard does not run into Datadog's rate limits. */
    private val WIDGETS by lazy { AppExecutorUtil.createBoundedApplicationPoolExecutor("Datadog widgets", 4) }

    /** [body] wrapped in a document whose colors follow the IDE theme. */
    fun document(title: String, body: String): String {
      fun hex(c: java.awt.Color) = "#%02x%02x%02x".format(c.red, c.green, c.blue)
      val bg = hex(UIUtil.getPanelBackground())
      val fg = hex(UIUtil.getLabelForeground())
      return """<!DOCTYPE html><html><head><meta charset="utf-8"><style>
        body{font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;background:$bg;color:$fg;margin:16px 24px;line-height:1.45}
        a{color:#589df6} h1{font-size:20px} h2{font-size:16px;margin:8px 0} h3{font-size:13px;margin:0 0 8px}
        .grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(420px,1fr));gap:12px}
        .group{grid-column:1/-1;border-top:1px solid #8884;padding-top:8px}
        .card{border:1px solid #8884;border-radius:6px;padding:10px 12px;min-height:60px;overflow:hidden}
        .muted{opacity:.6} .error{color:#e05555;white-space:pre-wrap} .note{white-space:normal}
        .value{font-size:36px;font-weight:600;text-align:center;padding:12px 0}
        .chart text{font-size:10px;fill:currentColor;opacity:.6} .chart .axis{stroke:#8886}
        .legend span{margin-right:10px;font-size:11px;white-space:nowrap} .legend i{display:inline-block;width:8px;height:8px;margin-right:4px;border-radius:2px}
        .bar{display:flex;align-items:center;gap:8px;font-size:12px;margin:2px 0} .bar .label{flex:0 0 40%;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
        .bar .track{flex:1;background:#8882;height:10px;border-radius:2px} .bar .track span{display:block;height:100%;background:#3d8fe0;border-radius:2px}
        .bar .num{flex:0 0 60px;text-align:right}
        </style><title>${DashboardRenderer.escape(title)}</title></head><body>$body</body></html>"""
    }
  }
}
