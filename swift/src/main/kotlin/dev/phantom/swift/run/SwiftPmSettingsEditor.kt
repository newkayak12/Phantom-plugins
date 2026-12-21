// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.EnumComboBoxModel
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import dev.phantom.swift.SwiftBundle
import java.io.File
import javax.swing.JComponent

class SwiftPmSettingsEditor(private val project: Project) : SettingsEditor<SwiftPmRunConfiguration>() {
  private val command = ComboBox(EnumComboBoxModel(SwiftPmCommand::class.java))
  private val product = ComboBox<String>().apply { isEditable = true }
  private val packageDirectory = TextFieldWithBrowseButton().apply {
    addBrowseFolderListener(project, FileChooserDescriptorFactory.createSingleFolderDescriptor())
  }
  private val arguments = JBTextField()

  override fun resetEditorFrom(configuration: SwiftPmRunConfiguration) {
    val options = configuration.options
    command.selectedItem = options.command
    product.editor.item = options.product.orEmpty()
    packageDirectory.text = options.packageDirectory.orEmpty()
    arguments.text = options.arguments.orEmpty()
    loadProducts(configuration.packageDirectory())
  }

  override fun applyEditorTo(configuration: SwiftPmRunConfiguration) {
    val options = configuration.options
    options.command = command.selectedItem as SwiftPmCommand
    options.product = (product.editor.item as? String)?.trim()?.ifEmpty { null }
    options.packageDirectory = packageDirectory.text.trim().ifEmpty { null }
    options.arguments = arguments.text.trim().ifEmpty { null }
  }

  override fun createEditor(): JComponent = panel {
    row(SwiftBundle.message("run.command")) { cell(command) }
    row(SwiftBundle.message("run.product")) { cell(product).align(AlignX.FILL).comment(SwiftBundle.message("run.product.comment")) }
    row(SwiftBundle.message("run.packageDirectory")) { cell(packageDirectory).align(AlignX.FILL) }
    row(SwiftBundle.message("run.arguments")) { cell(arguments).align(AlignX.FILL) }
  }

  // The user opened this editor: reading the manifest runs swift, off the EDT
  private fun loadProducts(directory: String) {
    ApplicationManager.getApplication().executeOnPooledThread {
      val products = SwiftPackage.executableProducts(File(directory))
      ApplicationManager.getApplication().invokeLater({
        val typed = product.editor.item
        product.removeAllItems()
        products.forEach(product::addItem)
        product.editor.item = typed
      }, ModalityState.any())
    }
  }
}
