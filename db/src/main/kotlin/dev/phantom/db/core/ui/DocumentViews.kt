// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.ui

import com.intellij.icons.AllIcons
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.table.JBTable
import com.intellij.ui.treeStructure.Tree
import dev.phantom.db.core.PhantomDbBundle
import java.awt.BorderLayout
import java.awt.Font
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.table.DefaultTableModel
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel

/** The result of a MongoDB or Elasticsearch console run: a table of flattened fields and the raw JSON. */
class DocumentResultView : JBTabbedPane() {
  private val model = object : DefaultTableModel() {
    override fun isCellEditable(row: Int, column: Int) = false
  }
  private val raw = JBTextArea().apply {
    isEditable = false
    font = Font(Font.MONOSPACED, Font.PLAIN, font.size)
  }

  init {
    addTab(PhantomDbBundle.message("document.result.table"), JBScrollPane(JBTable(model).apply { autoResizeMode = JBTable.AUTO_RESIZE_OFF }))
    addTab(PhantomDbBundle.message("document.result.json"), JBScrollPane(raw))
  }

  fun show(columns: List<String>, rows: List<List<String>>, json: String) {
    model.setDataVector(rows.map { it.toTypedArray<Any>() }.toTypedArray(), columns.toTypedArray())
    raw.text = json
    raw.caretPosition = 0
  }
}

/**
 * A two-level tree (databases and collections, or indices with no children) filled only when the user presses
 * Refresh, because loading it connects to the server. [prepare] runs on the EDT and reads the selected connection; the
 * loader it returns runs in the background. Double-clicking a node passes its path to [open].
 */
class DocumentSchemaTree(
  private val project: Project,
  private val prepare: () -> (() -> Map<String, List<String>>)?,
  private val report: (String) -> Unit,
  private val open: (List<String>) -> Unit,
) : JPanel(BorderLayout()) {
  private val root = DefaultMutableTreeNode()
  private val tree = Tree(DefaultTreeModel(root)).apply { isRootVisible = false }

  init {
    val refresh = JButton(PhantomDbBundle.message("document.tree.refresh"), AllIcons.Actions.Refresh).apply { addActionListener { refresh() } }
    tree.addMouseListener(object : MouseAdapter() {
      override fun mouseClicked(e: MouseEvent) {
        if (e.clickCount != 2) return
        val path = tree.getPathForLocation(e.x, e.y) ?: return
        open(path.path.drop(1).map { (it as DefaultMutableTreeNode).userObject.toString() })
      }
    })
    add(refresh, BorderLayout.NORTH)
    add(JBScrollPane(tree), BorderLayout.CENTER)
  }

  private fun refresh() {
    val load = prepare() ?: return
    object : Task.Backgroundable(project, PhantomDbBundle.message("document.tree.loading"), true) {
      private var names: Map<String, List<String>> = emptyMap()

      override fun run(indicator: ProgressIndicator) {
        names = load()
      }

      override fun onSuccess() {
        root.removeAllChildren()
        for ((parent, children) in names) root.add(DefaultMutableTreeNode(parent).apply { children.forEach { add(DefaultMutableTreeNode(it)) } })
        (tree.model as DefaultTreeModel).reload()
      }

      override fun onThrowable(error: Throwable) {
        report(error.message ?: error.javaClass.simpleName)
      }
    }.queue()
  }
}
