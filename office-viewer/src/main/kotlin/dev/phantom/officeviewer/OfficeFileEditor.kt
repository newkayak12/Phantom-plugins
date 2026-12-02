// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.officeviewer

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.beans.PropertyChangeListener
import javax.swing.BoxLayout
import javax.swing.ImageIcon
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingConstants
import javax.swing.table.AbstractTableModel

private val LOG = logger<OfficeFileEditor>()

/** Read-only view of an Office file. The file is parsed on a pooled thread; the panel shows a label until then. */
class OfficeFileEditor(private val file: VirtualFile) : UserDataHolderBase(), FileEditor {
  private val root = JPanel(BorderLayout())

  @Volatile
  private var disposed = false

  init {
    root.add(JBLabel(OfficeViewerBundle.message("editor.loading"), SwingConstants.CENTER), BorderLayout.CENTER)
    ApplicationManager.getApplication().executeOnPooledThread {
      val content = try {
        file.inputStream.use { OfficeParser.parse(file.extension.orEmpty(), it) }
      } catch (e: Exception) {
        LOG.info("Cannot read ${file.path}", e)
        null
      }
      ApplicationManager.getApplication().invokeLater({ if (!disposed) show(content) }, ModalityState.any())
    }
  }

  private fun show(document: OfficeDocument?) {
    root.removeAll()
    root.add(
      when (document) {
        null -> JBLabel(OfficeViewerBundle.message("editor.error"), SwingConstants.CENTER)
        is OfficeDocument.Workbook -> workbook(document)
        is OfficeDocument.TextDocument -> scroll(column(document.blocks.map(::block)))
        is OfficeDocument.Presentation -> scroll(column(document.slides.mapIndexed(::slide)))
      },
      BorderLayout.CENTER,
    )
    root.revalidate()
    root.repaint()
  }

  private fun workbook(workbook: OfficeDocument.Workbook): JComponent {
    val tabs = JBTabbedPane(SwingConstants.BOTTOM)
    workbook.sheets.forEach { tabs.addTab(it.name, sheet(it)) }
    return tabs
  }

  private fun sheet(sheet: OfficeDocument.Sheet): JComponent {
    val scroll = JBScrollPane(table(sheet.rows))
    if (sheet.totalRows <= sheet.rows.size) return scroll
    val note = JBLabel(OfficeViewerBundle.message("editor.rows.truncated", sheet.rows.size, sheet.totalRows))
    note.border = JBUI.Borders.empty(4, 8)
    return JPanel(BorderLayout()).apply {
      add(note, BorderLayout.NORTH)
      add(scroll, BorderLayout.CENTER)
    }
  }

  private fun table(rows: List<List<String>>): JBTable {
    val columns = rows.maxOfOrNull { it.size } ?: 0
    val table = JBTable(
      object : AbstractTableModel() {
        override fun getRowCount(): Int = rows.size

        override fun getColumnCount(): Int = columns

        override fun getColumnName(column: Int): String = columnName(column)

        override fun getValueAt(row: Int, column: Int): Any = rows[row].getOrElse(column) { "" }
      },
    )
    table.autoResizeMode = JBTable.AUTO_RESIZE_OFF
    return table
  }

  private fun block(block: OfficeDocument.Block): JComponent = when (block) {
    is OfficeDocument.Block.Paragraph -> text(block.text)
    is OfficeDocument.Block.Table -> table(block.rows).apply { tableHeader = null }
    is OfficeDocument.Block.Image -> JBLabel(ImageIcon(block.bytes))
  }

  private fun slide(index: Int, slide: OfficeDocument.Slide): JComponent = JPanel(BorderLayout()).apply {
    border = JBUI.Borders.emptyBottom(16)
    add(JBLabel(OfficeViewerBundle.message("editor.slide", index + 1)), BorderLayout.NORTH)
    if (slide.image != null) add(JBLabel(ImageIcon(slide.image)), BorderLayout.CENTER)
    add(text(slide.texts.joinToString("\n")), BorderLayout.SOUTH)
  }

  private fun text(text: String): JComponent = JBTextArea(text).apply {
    isEditable = false
    lineWrap = true
    wrapStyleWord = true
  }

  private fun column(children: List<JComponent>): JComponent = JPanel().apply {
    layout = BoxLayout(this, BoxLayout.Y_AXIS)
    border = JBUI.Borders.empty(8)
    children.forEach {
      it.alignmentX = 0f
      add(it)
    }
  }

  private fun scroll(component: JComponent): JComponent = JBScrollPane(component).apply { verticalScrollBar.unitIncrement = 16 }

  override fun getComponent(): JComponent = root

  override fun getPreferredFocusedComponent(): JComponent? = null

  override fun getName(): String = OfficeViewerBundle.message("editor.name")

  override fun setState(state: FileEditorState) = Unit

  override fun isModified(): Boolean = false

  override fun isValid(): Boolean = file.isValid

  override fun addPropertyChangeListener(listener: PropertyChangeListener) = Unit

  override fun removePropertyChangeListener(listener: PropertyChangeListener) = Unit

  override fun getFile(): VirtualFile = file

  override fun dispose() {
    disposed = true
  }
}

/** Spreadsheet column letters: A … Z, AA … */
internal fun columnName(index: Int): String {
  var n = index + 1
  val name = StringBuilder()
  while (n > 0) {
    name.insert(0, 'A' + (n - 1) % 26)
    n = (n - 1) / 26
  }
  return name.toString()
}
