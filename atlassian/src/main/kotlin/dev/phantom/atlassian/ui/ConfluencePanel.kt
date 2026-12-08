// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.ui

import com.intellij.ide.BrowserUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.MessageDialogBuilder
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.ui.CollectionListModel
import com.intellij.ui.JBSplitter
import com.intellij.ui.SearchTextField
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.Align
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.intellij.util.ui.JBUI
import dev.phantom.atlassian.AtlassianBundle
import dev.phantom.atlassian.AtlassianSettings
import dev.phantom.atlassian.AtlassianText
import dev.phantom.atlassian.ConfluenceHit
import dev.phantom.atlassian.ConfluencePage
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.ListSelectionModel

/**
 * Pages found by words or CQL on top, the selected page's text below, and New..., Edit..., Delete. Pages are written in
 * storage format (Confluence's XHTML), the form that is saved back unchanged. Nothing is asked until Enter is pressed.
 */
class ConfluencePanel(project: Project) : AtlassianTab(project) {
  private val settings get() = AtlassianSettings.getInstance()
  private val search = SearchTextField(false).apply { textEditor.emptyText.text = AtlassianBundle.message("confluence.search.empty") }
  private val model = CollectionListModel<ConfluenceHit>()
  private val list = JBList(model).apply {
    selectionMode = ListSelectionModel.SINGLE_SELECTION
    cellRenderer = SimpleListCellRenderer.create("") { h: ConfluenceHit -> if (h.space == null) h.title else "${h.title}  —  ${h.space}" }
    name = "confluence.pages"
  }
  private val viewer = JBTextArea().apply { isEditable = false; lineWrap = true; wrapStyleWord = true; border = JBUI.Borders.empty(6) }
  private val edit = JButton(AtlassianBundle.message("confluence.edit")).apply { isEnabled = false }
  private val delete = JButton(AtlassianBundle.message("confluence.delete")).apply { isEnabled = false }
  private val open = JButton(AtlassianBundle.message("action.open.browser")).apply { isEnabled = false }
  private var page: ConfluencePage? = null

  init {
    val create = JButton(AtlassianBundle.message("confluence.new"))
    search.textEditor.addKeyListener(object : KeyAdapter() {
      override fun keyPressed(e: KeyEvent) {
        if (e.keyCode == KeyEvent.VK_ENTER) find()
      }
    })
    add(JPanel(BorderLayout()).apply { border = JBUI.Borders.empty(4); add(search, BorderLayout.CENTER) }, BorderLayout.NORTH)
    val lower = JPanel(BorderLayout()).apply {
      add(JBScrollPane(viewer), BorderLayout.CENTER)
      add(JPanel(FlowLayout(FlowLayout.LEFT, 4, 2)).apply { add(create); add(edit); add(delete); add(open) }, BorderLayout.SOUTH)
    }
    add(JBSplitter(true, 0.4f).apply { firstComponent = JBScrollPane(list); secondComponent = lower }, BorderLayout.CENTER)
    add(statusBar(), BorderLayout.SOUTH)
    list.addListSelectionListener { if (!it.valueIsAdjusting) showSelected() }
    create.addActionListener { create() }
    edit.addActionListener { edit() }
    delete.addActionListener { delete() }
    open.addActionListener { page?.webUrl?.let(BrowserUtil::browse) }
    say(AtlassianBundle.message("confluence.hint"))
  }

  private fun find() {
    val query = search.text
    load(AtlassianBundle.message("status.loading"), { settings.confluence().search(query) }) {
      model.replaceAll(it)
      show(null)
      say(AtlassianBundle.message("confluence.count", it.size))
    }
  }

  private fun showSelected() {
    val hit = list.selectedValue ?: return show(null)
    load(AtlassianBundle.message("status.loading"), { settings.confluence().page(hit.id) }) {
      if (list.selectedValue?.id == it.id) show(it)
    }
  }

  private fun show(next: ConfluencePage?) {
    page = next
    viewer.text = next?.let { AtlassianText.fromHtml(it.storage) }.orEmpty()
    viewer.caretPosition = 0
    listOf(edit, delete, open).forEach { it.isEnabled = next != null }
    if (next != null) say(AtlassianBundle.message("confluence.page.status", next.title, next.version))
  }

  private fun create() {
    val dialog = PageDialog(project, AtlassianBundle.message("confluence.new.title"), withSpace = true, title = "", body = "<p></p>", parent = page?.id.orEmpty())
    if (!dialog.showAndGet()) return
    load(AtlassianBundle.message("status.working"), { settings.confluence().create(dialog.space, dialog.pageTitle, dialog.body, dialog.parent.ifBlank { null }) }) {
      model.add(0, ConfluenceHit(it.id, it.title, null, ""))
      list.selectedIndex = 0
    }
  }

  private fun edit() {
    val current = page ?: return
    val dialog = PageDialog(project, AtlassianBundle.message("confluence.edit.title", current.title), withSpace = false, title = current.title, body = current.storage, parent = "")
    if (!dialog.showAndGet()) return
    load(AtlassianBundle.message("status.working"), { settings.confluence().update(current.id, dialog.pageTitle, dialog.body) }) { show(it) }
  }

  private fun delete() {
    val current = page ?: return
    if (!MessageDialogBuilder.yesNo(AtlassianBundle.message("confluence.delete"), AtlassianBundle.message("confluence.delete.confirm", current.title)).ask(project)) return
    load(AtlassianBundle.message("status.working"), { settings.confluence().delete(current.id) }) {
      model.items.firstOrNull { it.id == current.id }?.let(model::remove)
      show(null)
      say(AtlassianBundle.message("confluence.deleted", current.title))
    }
  }
}

/** Title and storage-format body of a page; for a new page also the space key and the page to put it under. */
private class PageDialog(project: Project, dialogTitle: String, private val withSpace: Boolean, title: String, body: String, parent: String) : DialogWrapper(project) {
  private val spaceField = JBTextField()
  private val titleField = JBTextField(title)
  private val parentField = JBTextField(parent)
  private val bodyArea = JBTextArea(body, 18, 70).apply { lineWrap = true; font = JBUI.Fonts.create(java.awt.Font.MONOSPACED, font.size) }

  val space: String get() = spaceField.text.trim()
  val pageTitle: String get() = titleField.text.trim()
  val parent: String get() = parentField.text.trim()
  val body: String get() = bodyArea.text

  init {
    this.title = dialogTitle
    init()
  }

  override fun createCenterPanel(): JComponent = panel {
    if (withSpace) {
      row(AtlassianBundle.message("confluence.field.space")) { cell(spaceField).align(AlignX.FILL) }
      row(AtlassianBundle.message("confluence.field.parent")) { cell(parentField).align(AlignX.FILL).comment(AtlassianBundle.message("confluence.field.parent.help")) }
    }
    row(AtlassianBundle.message("confluence.field.title")) { cell(titleField).align(AlignX.FILL) }
    row { cell(JBScrollPane(bodyArea)).align(Align.FILL).comment(AtlassianBundle.message("confluence.field.body.help")) }.resizableRow()
  }

  override fun doValidate(): ValidationInfo? = when {
    withSpace && space.isEmpty() -> ValidationInfo(AtlassianBundle.message("confluence.field.required"), spaceField)
    pageTitle.isEmpty() -> ValidationInfo(AtlassianBundle.message("confluence.field.required"), titleField)
    else -> null
  }
}
