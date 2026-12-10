// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.jcef

import com.google.gson.JsonParser
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.ui.jcef.JBCefJSQuery
import dev.phantom.atlassian.AtlassianBundle
import dev.phantom.atlassian.AtlassianSettings
import dev.phantom.atlassian.AtlassianText
import dev.phantom.atlassian.ui.ConfluencePageEditing
import dev.phantom.atlassian.ui.ConfluencePageFile
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel

class ConfluencePageEditorProvider : FileEditorProvider, DumbAware {
  override fun accept(project: Project, file: VirtualFile): Boolean = file is ConfluencePageFile

  override fun createEditor(project: Project, file: VirtualFile): FileEditor = ConfluencePageEditor(project, file as ConfluencePageFile)

  override fun getEditorTypeId(): String = "dev.phantom.atlassian.confluence.page"

  override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.HIDE_DEFAULT_EDITOR
}

/**
 * A Confluence page as Confluence renders it for export: macros (tables of contents, panels, code) are already HTML.
 * Edit turns the tab into an editor of the page's storage format ([EditableStorage]); Save writes it back unless someone
 * changed the page since it was opened for editing.
 */
class ConfluencePageEditor(project: Project, private val page: ConfluencePageFile) : AtlassianHtmlEditor(project, page), ConfluencePageEditing {
  private val settings get() = AtlassianSettings.getInstance()
  // set in toolbar(), which the base class calls from its constructor, before this class's initializers run
  private lateinit var edit: JButton
  private lateinit var save: JButton
  private lateinit var cancel: JButton
  private var editing = false
  private var query: JBCefJSQuery? = null

  /** The page as loaded for editing: what Save restores the edited body with, and the version it must still have. */
  @Volatile private var draft: Pair<EditableStorage, Int>? = null

  override fun fetch(): Rendered {
    val client = settings.confluence()
    if (editing) {
      val current = client.page(page.pageId)
      val (html, storage) = EditableStorage.of(current.storage)
      draft = storage to current.version
      return Rendered(document(current.title, editor(current.title, html)), AtlassianText.fromHtml(current.storage))
    }
    val (found, html) = client.rendered(page.pageId)
    val body = client.inlineImages(html, site())
    return Rendered(document(found.title, "<h1>${escape(found.title)}</h1>$body"), AtlassianText.fromHtml(body))
  }

  override fun toolbar(): JComponent = JPanel(FlowLayout(FlowLayout.LEFT, 4, 2)).apply {
    edit = JButton(AtlassianBundle.message("confluence.edit.start")).apply { addActionListener { startEditing() } }
    save = JButton(AtlassianBundle.message("confluence.edit.save")).apply { isVisible = false; addActionListener { requestSave() } }
    cancel = JButton(AtlassianBundle.message("confluence.edit.cancel")).apply { isVisible = false; addActionListener { stopEditing() } }
    add(edit)
    add(save)
    add(cancel)
  }

  override fun browserCreated(browser: JBCefBrowser) {
    // the query has to exist before the page loads, or the page gets no function to call it
    query = JBCefJSQuery.create(browser).also {
      Disposer.register(this, it)
      it.addHandler { json -> saved(json); null }
    }
  }

  override fun startEditing() {
    if (editing) return
    editing = true
    buttons()
    refresh()
  }

  private fun stopEditing() {
    editing = false
    draft = null
    buttons()
    refresh()
  }

  private fun buttons() {
    edit.isVisible = !editing
    save.isVisible = editing
    cancel.isVisible = editing
  }

  /** Asks the page for its title and body; [saved] gets them. */
  private fun requestSave() {
    val call = query?.inject("json") ?: return
    save.isEnabled = false
    run("(function(){ var json = window.phantomEdited(); $call })();")
  }

  private fun saved(json: String) {
    val (storage, version) = draft ?: return
    val edited = JsonParser.parseString(json).asJsonObject
    val title = edited.get("title").asString.trim().ifEmpty { page.name }
    val body = storage.restore(edited.get("body").asString)
    ApplicationManager.getApplication().executeOnPooledThread {
      val result = runCatching { settings.confluence().update(page.pageId, title, body, expectedVersion = version) }
      ApplicationManager.getApplication().invokeLater({
        save.isEnabled = true
        result.fold({ stopEditing() }) { Messages.showErrorDialog(project, it.message ?: it.toString(), AtlassianBundle.message("confluence.edit.save")) }
      }, ModalityState.any()) { Disposer.isDisposed(this) || project.isDisposed }
    }
  }

  override fun getName(): String = AtlassianBundle.message("tab.confluence")
}
