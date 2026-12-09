// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.ui

import com.intellij.ide.BrowserUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.MessageDialogBuilder
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.ui.TreeUIHelper
import com.intellij.ui.treeStructure.Tree
import com.intellij.ui.JBSplitter
import com.intellij.ui.SearchTextField
import com.intellij.ui.ColoredTreeCellRenderer
import com.intellij.icons.AllIcons
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.Align
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.intellij.util.ui.JBUI
import dev.phantom.atlassian.AtlassianBundle
import dev.phantom.atlassian.AtlassianSettings
import dev.phantom.atlassian.ConfluenceHit
import dev.phantom.atlassian.ConfluenceNode
import dev.phantom.atlassian.ConfluencePage
import dev.phantom.atlassian.ConfluenceSpace
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import javax.swing.JTree
import javax.swing.event.TreeExpansionEvent
import javax.swing.event.TreeWillExpandListener
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath
import javax.swing.tree.TreeSelectionModel
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel

/**
 * Spaces and their page tree on the left, as in Confluence; Enter or a double click opens the page rendered in an editor
 * tab. A search (words or CQL, then Enter) replaces the tree with its hits; an empty search brings the spaces back.
 * Spaces load when the tab is first shown, children when a page is expanded. Pages are written in storage format.
 */
class ConfluencePanel(project: Project) : AtlassianTab(project) {
  private val settings get() = AtlassianSettings.getInstance()
  private val search = SearchTextField(false).apply { textEditor.emptyText.text = AtlassianBundle.message("confluence.search.empty") }
  private val rootNode = DefaultMutableTreeNode()
  private val model = DefaultTreeModel(rootNode)
  private val tree = Tree(model).apply {
    isRootVisible = false
    showsRootHandles = true
    selectionModel.selectionMode = TreeSelectionModel.SINGLE_TREE_SELECTION
    cellRenderer = object : ColoredTreeCellRenderer() {
      override fun customizeCellRenderer(tree: JTree, value: Any?, selected: Boolean, expanded: Boolean, leaf: Boolean, row: Int, hasFocus: Boolean) {
        when (val item = (value as? DefaultMutableTreeNode)?.userObject) {
          is ConfluenceSpace -> { icon = AllIcons.Nodes.Folder; append(item.name); append("  ${item.key}", com.intellij.ui.SimpleTextAttributes.GRAYED_ATTRIBUTES) }
          is ConfluenceNode -> { icon = AllIcons.FileTypes.Text; append(item.title) }
          is ConfluenceHit -> { icon = AllIcons.FileTypes.Text; append(item.title); item.space?.let { append("  $it", com.intellij.ui.SimpleTextAttributes.GRAYED_ATTRIBUTES) } }
          is String -> append(item, com.intellij.ui.SimpleTextAttributes.GRAYED_ATTRIBUTES)
        }
      }
    }
    name = "confluence.pages"
  }
  private val edit = JButton(AtlassianBundle.message("confluence.edit")).apply { isEnabled = false }
  private val delete = JButton(AtlassianBundle.message("confluence.delete")).apply { isEnabled = false }
  private val open = JButton(AtlassianBundle.message("action.open.browser")).apply { isEnabled = false }
  private var spacesLoaded = false

  init {
    val create = JButton(AtlassianBundle.message("confluence.new"))
    search.textEditor.addKeyListener(object : KeyAdapter() {
      override fun keyPressed(e: KeyEvent) {
        if (e.keyCode == KeyEvent.VK_ENTER) find()
      }
    })
    tree.addKeyListener(object : KeyAdapter() {
      override fun keyPressed(e: KeyEvent) {
        if (e.keyCode == KeyEvent.VK_ENTER) openSelected()
      }
    })
    object : DoubleClickListener() {
      override fun onDoubleClick(event: MouseEvent): Boolean = openSelected()
    }.installOn(tree)
    tree.addTreeWillExpandListener(object : TreeWillExpandListener {
      override fun treeWillExpand(event: TreeExpansionEvent) = expand(event.path.lastPathComponent as DefaultMutableTreeNode)
      override fun treeWillCollapse(event: TreeExpansionEvent) = Unit
    })
    tree.addTreeSelectionListener { selectionChanged() }
    TreeUIHelper.getInstance().installTreeSpeedSearch(tree)
    add(JPanel(BorderLayout()).apply { border = JBUI.Borders.empty(4); add(search, BorderLayout.CENTER) }, BorderLayout.NORTH)
    add(JBScrollPane(tree), BorderLayout.CENTER)
    add(JPanel(BorderLayout()).apply {
      add(JPanel(FlowLayout(FlowLayout.LEFT, 4, 2)).apply { add(create); add(edit); add(delete); add(open) }, BorderLayout.NORTH)
      add(statusBar(), BorderLayout.SOUTH)
    }, BorderLayout.SOUTH)
    create.addActionListener { create() }
    edit.addActionListener { edit() }
    delete.addActionListener { delete() }
    open.addActionListener { selectedId()?.let { id -> load(AtlassianBundle.message("status.loading"), { settings.confluence().page(id) }) { p -> p.webUrl?.let(BrowserUtil::browse) } } }
    say(AtlassianBundle.message("confluence.hint"))
  }

  override fun addNotify() {
    super.addNotify()
    if (!spacesLoaded) {
      spacesLoaded = true
      loadSpaces()
    }
  }

  private fun loadSpaces() {
    load(AtlassianBundle.message("status.loading"), { settings.confluence().spaces() }) { spaces ->
      rootNode.removeAllChildren()
      spaces.forEach { rootNode.add(lazyNode(it)) }
      model.reload()
      say(AtlassianBundle.message("confluence.spaces", spaces.size))
    }
  }

  /** A node whose children are asked for on its first expansion; until then it holds one placeholder. */
  private fun lazyNode(item: Any) = DefaultMutableTreeNode(item).apply { add(DefaultMutableTreeNode(PLACEHOLDER)) }

  private fun expand(node: DefaultMutableTreeNode) {
    val first = node.firstChild as? DefaultMutableTreeNode ?: return
    if (first.userObject != PLACEHOLDER) return
    first.userObject = AtlassianBundle.message("status.loading")
    model.nodeChanged(first)
    val item = node.userObject
    load(AtlassianBundle.message("status.loading"), {
      when (item) {
        is ConfluenceSpace -> settings.confluence().rootPages(item.id)
        is ConfluenceNode -> settings.confluence().children(item.id)
        else -> emptyList()
      }
    }) { pages ->
      node.removeAllChildren()
      pages.forEach { node.add(lazyNode(it)) }
      model.nodeStructureChanged(node)
      tree.expandPath(TreePath(node.path))
      say(AtlassianBundle.message("confluence.count", pages.size))
    }
  }

  private fun find() {
    val query = search.text.trim()
    if (query.isEmpty()) return loadSpaces()
    load(AtlassianBundle.message("status.loading"), { settings.confluence().search(query) }) { hits ->
      rootNode.removeAllChildren()
      hits.forEach { rootNode.add(DefaultMutableTreeNode(it, false)) }
      model.reload()
      say(AtlassianBundle.message("confluence.count", hits.size))
    }
  }

  private fun selectedItem(): Any? = (tree.lastSelectedPathComponent as? DefaultMutableTreeNode)?.userObject

  private fun selectedId(): String? = when (val item = selectedItem()) {
    is ConfluenceNode -> item.id
    is ConfluenceHit -> item.id
    else -> null
  }

  private fun selectedTitle(): String = when (val item = selectedItem()) {
    is ConfluenceNode -> item.title
    is ConfluenceHit -> item.title
    else -> ""
  }

  private fun selectionChanged() {
    val page = selectedId() != null
    listOf(edit, delete, open).forEach { it.isEnabled = page }
  }

  private fun openSelected(): Boolean {
    val id = selectedId() ?: return false
    ConfluencePageFile.open(project, id, selectedTitle())
    return true
  }

  private fun create() {
    val dialog = PageDialog(project, AtlassianBundle.message("confluence.new.title"), withSpace = true, title = "", body = "<p></p>", parent = selectedId().orEmpty())
    if (!dialog.showAndGet()) return
    load(AtlassianBundle.message("status.working"), { settings.confluence().create(dialog.space, dialog.pageTitle, dialog.body, dialog.parent.ifBlank { null }) }) {
      ConfluencePageFile.open(project, it.id, it.title)
      say(AtlassianBundle.message("confluence.page.status", it.title, it.version))
    }
  }

  private fun edit() {
    val id = selectedId() ?: return
    load(AtlassianBundle.message("status.loading"), { settings.confluence().page(id) }) { current: ConfluencePage ->
      val dialog = PageDialog(project, AtlassianBundle.message("confluence.edit.title", current.title), withSpace = false, title = current.title, body = current.storage, parent = "")
      if (!dialog.showAndGet()) return@load
      load(AtlassianBundle.message("status.working"), { settings.confluence().update(current.id, dialog.pageTitle, dialog.body) }) {
        say(AtlassianBundle.message("confluence.page.status", it.title, it.version))
      }
    }
  }

  private fun delete() {
    val id = selectedId() ?: return
    val title = selectedTitle()
    if (!MessageDialogBuilder.yesNo(AtlassianBundle.message("confluence.delete"), AtlassianBundle.message("confluence.delete.confirm", title)).ask(project)) return
    val node = tree.lastSelectedPathComponent as DefaultMutableTreeNode
    load(AtlassianBundle.message("status.working"), { settings.confluence().delete(id) }) {
      model.removeNodeFromParent(node)
      say(AtlassianBundle.message("confluence.deleted", title))
    }
  }

  private companion object {
    const val PLACEHOLDER = "\u0000"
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
