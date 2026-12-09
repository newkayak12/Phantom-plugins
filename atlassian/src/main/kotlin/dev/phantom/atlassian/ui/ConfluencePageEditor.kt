// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.ui

import com.intellij.ide.BrowserUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.LightVirtualFile
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.jcef.JBCefApp
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import dev.phantom.atlassian.AtlassianBundle
import dev.phantom.atlassian.AtlassianSettings
import dev.phantom.atlassian.AtlassianText
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.network.CefRequest
import java.awt.BorderLayout
import java.beans.PropertyChangeListener
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingConstants

/** A Confluence page opened as an editor tab; one tab per page id. */
class ConfluencePageFile(val pageId: String, title: String) : LightVirtualFile(title) {
  init {
    isWritable = false
  }

  override fun equals(other: Any?): Boolean = other is ConfluencePageFile && other.pageId == pageId

  override fun hashCode(): Int = pageId.hashCode()

  companion object {
    fun open(project: Project, pageId: String, title: String) {
      FileEditorManager.getInstance(project).openFile(ConfluencePageFile(pageId, title), true)
    }
  }
}

class ConfluencePageEditorProvider : FileEditorProvider, DumbAware {
  override fun accept(project: Project, file: VirtualFile): Boolean = file is ConfluencePageFile

  override fun createEditor(project: Project, file: VirtualFile): FileEditor = ConfluencePageEditor(project, file as ConfluencePageFile)

  override fun getEditorTypeId(): String = "dev.phantom.atlassian.confluence.page"

  override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.HIDE_DEFAULT_EDITOR
}

/**
 * The page as Confluence renders it. The JCEF browser is created when the tab is first shown, not when it is opened
 * (a restored tab in the background starts no browser), and the page is fetched then too. Without JCEF the page shows
 * as text. Links to other pages of the site open them in a tab; any other link opens in the system browser.
 */
class ConfluencePageEditor(private val project: Project, private val file: ConfluencePageFile) : UserDataHolderBase(), FileEditor {
  private val root = object : JPanel(BorderLayout()) {
    override fun addNotify() {
      super.addNotify()
      if (!started) {
        started = true
        load()
      }
    }
  }
  private var started = false
  private var browser: JBCefBrowser? = null

  init {
    root.add(JBLabel(AtlassianBundle.message("status.loading"), SwingConstants.CENTER).apply { foreground = UIUtil.getContextHelpForeground() })
  }

  private fun load() {
    val settings = AtlassianSettings.getInstance()
    if (!settings.isConfigured) return show(text = AtlassianBundle.message("status.not.configured"))
    ApplicationManager.getApplication().executeOnPooledThread {
      val result = runCatching {
        val client = settings.confluence()
        val (page, html) = client.rendered(file.pageId)
        page to client.inlineImages(html, site())
      }
      ApplicationManager.getApplication().invokeLater({
        result.fold({ (page, html) -> show(html = page(page.title, html), text = AtlassianText.fromHtml(html)) }) { show(text = it.message ?: it.toString()) }
      }, ModalityState.any()) { Disposer.isDisposed(this) || project.isDisposed }
    }
  }

  private fun show(html: String? = null, text: String) {
    root.removeAll()
    if (html != null && JBCefApp.isSupported()) {
      val created = JBCefBrowser.createBuilder().setOffScreenRendering(false).build()
      Disposer.register(this, created)
      created.jbCefClient.addRequestHandler(LinkHandler(), created.cefBrowser)
      created.loadHTML(html, site() + "/wiki/")
      browser = created
      root.add(created.component, BorderLayout.CENTER)
    } else {
      root.add(JBScrollPane(JBTextArea(text).apply { isEditable = false; lineWrap = true; wrapStyleWord = true; border = JBUI.Borders.empty(8) }))
    }
    root.revalidate()
    root.repaint()
  }

  /** Clicks on links: a page of this site in a new tab, anything else in the system browser; the view never navigates. */
  private inner class LinkHandler : CefRequestHandlerAdapter() {
    override fun onBeforeBrowse(browser: CefBrowser, frame: CefFrame, request: CefRequest, userGesture: Boolean, isRedirect: Boolean): Boolean {
      if (!userGesture) return false
      val url = request.url
      val pageId = ConfluenceLinks.pageId(url, site())
      ApplicationManager.getApplication().invokeLater({
        if (pageId != null) ConfluencePageFile.open(project, pageId, pageId) else BrowserUtil.browse(url)
      }, ModalityState.any()) { project.isDisposed }
      return true
    }
  }

  private fun site(): String = AtlassianSettings.getInstance().siteUrl().orEmpty()

  override fun getComponent(): JComponent = root
  override fun getPreferredFocusedComponent(): JComponent? = browser?.component
  override fun getName(): String = AtlassianBundle.message("tab.confluence")
  override fun getFile(): VirtualFile = file
  override fun setState(state: FileEditorState) = Unit
  override fun isModified(): Boolean = false
  override fun isValid(): Boolean = true
  override fun addPropertyChangeListener(listener: PropertyChangeListener) = Unit
  override fun removePropertyChangeListener(listener: PropertyChangeListener) = Unit
  // the browser is registered as a child of this editor and goes with it
  override fun dispose() = Unit

  companion object {
    /** The page wrapped in a document whose colors follow the IDE theme. */
    fun page(title: String, body: String): String {
      val bg = UIUtil.getPanelBackground()
      val fg = UIUtil.getLabelForeground()
      fun hex(c: java.awt.Color) = "#%02x%02x%02x".format(c.red, c.green, c.blue)
      val escaped = title.replace("&", "&amp;").replace("<", "&lt;")
      return """<!DOCTYPE html><html><head><meta charset="utf-8"><style>
        body{font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;background:${hex(bg)};color:${hex(fg)};max-width:960px;margin:24px auto;padding:0 24px;line-height:1.55}
        a{color:#589df6} img{max-width:100%} table{border-collapse:collapse} td,th{border:1px solid #8884;padding:4px 8px}
        pre,code{font-family:"JetBrains Mono",monospace;background:#8882;border-radius:3px} pre{padding:8px;overflow:auto}
        </style><title>$escaped</title></head><body><h1>$escaped</h1>$body</body></html>"""
    }
  }
}

/** Pure: the page id a link of the site points at, from `/wiki/spaces/<key>/pages/<id>/...` or `?pageId=<id>`. */
object ConfluenceLinks {
  private val PATH = Regex("""/wiki/spaces/[^/]+/pages/(\d+)""")
  private val QUERY = Regex("""[?&]pageId=(\d+)""")

  fun pageId(url: String, site: String): String? {
    if (site.isEmpty() || !(url.startsWith("$site/") || url.startsWith("/wiki/"))) return null
    return (PATH.find(url) ?: QUERY.find(url))?.groupValues?.get(1)
  }
}
