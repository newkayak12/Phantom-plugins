// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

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
import dev.phantom.rust.RustBundle
import java.io.File
import javax.swing.JComponent

class CargoSettingsEditor(project: Project) : SettingsEditor<CargoRunConfiguration>() {
  private val command = ComboBox(EnumComboBoxModel(CargoCommand::class.java))
  private val directory = TextFieldWithBrowseButton().apply {
    addBrowseFolderListener(project, FileChooserDescriptorFactory.createSingleFolderDescriptor())
  }
  private val packageName = ComboBox<String>().apply { isEditable = true }
  private val bin = ComboBox<String>().apply { isEditable = true }
  private val testFilter = JBTextField()
  private val arguments = JBTextField()

  override fun resetEditorFrom(configuration: CargoRunConfiguration) {
    val options = configuration.options
    command.selectedItem = options.command
    directory.text = options.directory.orEmpty()
    packageName.editor.item = options.packageName.orEmpty()
    bin.editor.item = options.bin.orEmpty()
    testFilter.text = options.testFilter.orEmpty()
    arguments.text = options.arguments.orEmpty()
    loadTargets(configuration.directory())
  }

  override fun applyEditorTo(configuration: CargoRunConfiguration) {
    val options = configuration.options
    options.command = command.selectedItem as CargoCommand
    options.directory = directory.text.trim().ifEmpty { null }
    options.packageName = (packageName.editor.item as? String)?.trim()?.ifEmpty { null }
    options.bin = (bin.editor.item as? String)?.trim()?.ifEmpty { null }
    options.testFilter = testFilter.text.trim().ifEmpty { null }
    options.arguments = arguments.text.trim().ifEmpty { null }
  }

  override fun createEditor(): JComponent = panel {
    row(RustBundle.message("run.command")) { cell(command) }
    row(RustBundle.message("run.directory")) { cell(directory).align(AlignX.FILL) }
    row(RustBundle.message("run.package")) { cell(packageName).align(AlignX.FILL).comment(RustBundle.message("run.package.comment")) }
    row(RustBundle.message("run.bin")) { cell(bin).align(AlignX.FILL).comment(RustBundle.message("run.bin.comment")) }
    row(RustBundle.message("run.testFilter")) { cell(testFilter).align(AlignX.FILL).comment(RustBundle.message("run.testFilter.comment")) }
    row(RustBundle.message("run.arguments")) { cell(arguments).align(AlignX.FILL) }
  }

  // The user opened this editor: cargo metadata runs cargo, off the EDT
  private fun loadTargets(directory: String) {
    ApplicationManager.getApplication().executeOnPooledThread {
      val packages = CargoMetadata.read(File(directory))
      ApplicationManager.getApplication().invokeLater({
        fill(packageName, packages.map { it.name })
        fill(bin, packages.flatMap { it.binaries }.distinct())
      }, ModalityState.any())
    }
  }

  private fun fill(combo: ComboBox<String>, items: List<String>) {
    val typed = combo.editor.item
    combo.removeAllItems()
    items.forEach(combo::addItem)
    combo.editor.item = typed
  }
}
