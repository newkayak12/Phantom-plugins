// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.jcef

import com.intellij.ide.BrowserUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.jcef.JBCefApp
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import dev.phantom.atlassian.AtlassianBundle
import dev.phantom.atlassian.AtlassianSettings
import dev.phantom.atlassian.ui.ConfluenceLinks
import dev.phantom.atlassian.ui.ConfluencePageFile
import dev.phantom.atlassian.ui.JiraIssueFile
import dev.phantom.atlassian.ui.JiraLinks
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.network.CefRequest
import java.awt.BorderLayout
import java.beans.PropertyChangeListener
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingConstants

/** What a tab shows: an HTML document, and the same as text for when JCEF is not available. */
class Rendered(val html: String, val text: String)

/**
 * An editor tab showing rendered Jira or Confluence HTML. The JCEF browser is created when the tab is first shown, not
 * when it is opened (a restored tab in the background starts no browser), and the content is fetched then too. Without
 * JCEF the content shows as text. Links to the site's issues and pages open them in a tab; other links open in the
 * system browser; the view itself never navigates.
 */
abstract class AtlassianHtmlEditor(protected val project: Project, private val file: VirtualFile) : UserDataHolderBase(), FileEditor {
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

  init {
    toolbar()?.let { root.add(it, BorderLayout.NORTH) }
    root.add(content, BorderLayout.CENTER)
    content.add(JBLabel(AtlassianBundle.message("status.loading"), SwingConstants.CENTER).apply { foreground = UIUtil.getContextHelpForeground() })
  }

  /** The content, fetched off the EDT. */
  protected abstract fun fetch(): Rendered

  /** Buttons above the content, or null. */
  protected open fun toolbar(): JComponent? = null

  /** Called once the browser exists, before it loads anything: the place to create a JS query. */
  protected open fun browserCreated(browser: JBCefBrowser) = Unit

  /** Fetches the content again if the tab has been shown; otherwise the first show fetches it. */
  protected fun refresh() {
    if (started) reload()
  }

  /** Fetches the content again and shows it in the same browser. */
  protected fun reload() {
    val settings = AtlassianSettings.getInstance()
    if (!settings.isConfigured) return show(null, AtlassianBundle.message("status.not.configured"))
    ApplicationManager.getApplication().executeOnPooledThread {
      val result = runCatching(::fetch)
      ApplicationManager.getApplication().invokeLater({
        result.fold({ show(it.html, it.text) }) { show(null, it.message ?: it.toString()) }
      }, ModalityState.any()) { Disposer.isDisposed(this) || project.isDisposed }
    }
  }

  /** Runs [script] in the page shown now. */
  protected fun run(script: String) {
    browser?.cefBrowser?.let { it.executeJavaScript(script, it.url, 0) }
  }

  private fun show(html: String?, text: String) {
    val existing = browser
    if (html != null && existing != null) return existing.loadHTML(html, site() + "/")
    content.removeAll()
    if (html != null && JBCefApp.isSupported()) {
      val created = JBCefBrowser.createBuilder().setOffScreenRendering(false).build()
      Disposer.register(this, created)
      created.jbCefClient.addRequestHandler(LinkHandler(), created.cefBrowser)
      browserCreated(created)
      created.loadHTML(html, site() + "/")
      browser = created
      content.add(created.component, BorderLayout.CENTER)
    } else {
      content.add(JBScrollPane(JBTextArea(text).apply { isEditable = false; lineWrap = true; wrapStyleWord = true; border = JBUI.Borders.empty(8) }))
    }
    content.revalidate()
    content.repaint()
  }

  private inner class LinkHandler : CefRequestHandlerAdapter() {
    override fun onBeforeBrowse(browser: CefBrowser, frame: CefFrame, request: CefRequest, userGesture: Boolean, isRedirect: Boolean): Boolean {
      if (!userGesture) return false
      val url = request.url
      val site = site()
      val issue = JiraLinks.issueKey(url, site)
      val page = ConfluenceLinks.pageId(url, site)
      ApplicationManager.getApplication().invokeLater({
        when {
          page != null -> ConfluencePageFile.open(project, page, page)
          issue != null -> JiraIssueFile.open(project, issue)
          else -> BrowserUtil.browse(url)
        }
      }, ModalityState.any()) { project.isDisposed }
      return true
    }
  }

  protected fun site(): String = AtlassianSettings.getInstance().siteUrl().orEmpty()

  override fun getComponent(): JComponent = root
  override fun getPreferredFocusedComponent(): JComponent? = browser?.component
  override fun getFile(): VirtualFile = file
  override fun setState(state: FileEditorState) = Unit
  override fun isModified(): Boolean = false
  override fun isValid(): Boolean = true
  override fun addPropertyChangeListener(listener: PropertyChangeListener) = Unit
  override fun removePropertyChangeListener(listener: PropertyChangeListener) = Unit

  // the browser is registered as a child of this editor and goes with it
  override fun dispose() = Unit

  companion object {
    /** Styles and the expand script for the macros Confluence and Jira render (panels, expands, status...). */
    private val PAGE_CSS by lazy { resource("page.css") }
    private val PAGE_JS by lazy { resource("page.js") }
    private val EDIT_CSS by lazy { resource("edit.css") }
    private val EDIT_JS by lazy { resource("edit.js") }
    private val ADF_JS by lazy { resource("adf.js") }

    /** A toolbar button: bundle key suffix, editing command, its value and the button text. */
    private class Tool(val key: String, val cmd: String, val value: String, val text: String)

    private val TOOLS = listOf(
      Tool("bold", "bold", "", "<b>B</b>"),
      Tool("italic", "italic", "", "<i>I</i>"),
      Tool("underline", "underline", "", "<u>U</u>"),
      Tool("strike", "strikeThrough", "", "<s>S</s>"),
      Tool("h1", "formatBlock", "h1", "H1"),
      Tool("h2", "formatBlock", "h2", "H2"),
      Tool("h3", "formatBlock", "h3", "H3"),
      Tool("paragraph", "formatBlock", "p", "\u00B6"),
      Tool("bullets", "insertUnorderedList", "", "\u2022"),
      Tool("numbers", "insertOrderedList", "", "1."),
      Tool("quote", "formatBlock", "blockquote", "\u275D"),
      Tool("code", "formatBlock", "pre", "&lt;/&gt;"),
      Tool("link", "link", "", "\uD83D\uDD17"),
      Tool("table", "table", "", "\u229E"),
      Tool("undo", "undo", "", "\u21B6"),
      Tool("redo", "redo", "", "\u21B7"),
    )

    private fun resource(name: String): String =
      AtlassianHtmlEditor::class.java.getResource(name)?.readText().orEmpty()

    /**
     * The body of an editing document: the formatting toolbar, the editable [title] (none when null) and the editable
     * [html]. With [adf] the page also gets phantomAdf(), which returns the body as an ADF document for Jira.
     */
    fun editor(title: String?, html: String, adf: Boolean = false): String {
      val tools = TOOLS.joinToString("") { tool ->
        val label = escape(AtlassianBundle.message("confluence.tool.${tool.key}"))
        """<button type="button" data-cmd="${tool.cmd}" data-value="${tool.value}" title="$label">${tool.text}</button>"""
      }
      val url = escape(AtlassianBundle.message("confluence.tool.url"))
      val heading = title?.let { """<h1 id="ph-title" contenteditable="true">${escape(it)}</h1>""" }.orEmpty()
      return """<div id="ph-tools">$tools<input id="ph-url" placeholder="$url" hidden></div>
        $heading<div id="ph-body" contenteditable="true">$html</div>
        <style>$EDIT_CSS</style><script>$EDIT_JS</script>${if (adf) "<script>$ADF_JS</script>" else ""}"""
    }

    fun escape(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** [body] wrapped in a document whose colors follow the IDE theme. */
    fun document(title: String, body: String): String {
      val bg = UIUtil.getPanelBackground()
      val fg = UIUtil.getLabelForeground()
      fun hex(c: java.awt.Color) = "#%02x%02x%02x".format(c.red, c.green, c.blue)
      return """<!DOCTYPE html><html><head><meta charset="utf-8"><style>
        body{font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;background:${hex(bg)};color:${hex(fg)};max-width:960px;margin:24px auto;padding:0 24px;line-height:1.55}
        a{color:#589df6} img{max-width:100%} table{border-collapse:collapse} td,th{border:1px solid #8884;padding:4px 8px}
        pre,code{font-family:"JetBrains Mono",monospace;background:#8882;border-radius:3px} pre{padding:8px;overflow:auto}
        .meta td{border:none;padding:2px 12px 2px 0} .meta td:first-child{opacity:.65}
        .comment{border-top:1px solid #8884;padding:8px 0} .who{font-weight:600} .when{opacity:.6;margin-left:8px;font-size:90%}
        .lozenge{display:inline-block;padding:0 6px;border-radius:3px;background:#8883;font-size:85%;font-weight:600;text-transform:uppercase}
        </style><style>$PAGE_CSS</style><title>${escape(title)}</title></head><body>$body<script>$PAGE_JS</script></body></html>"""
    }
  }
}
