// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import dev.phantom.swift.SwiftBundle
import javax.swing.JComponent

class SimulatorSettingsEditor(project: Project) : SettingsEditor<SimulatorRunConfiguration>() {
  private val container = TextFieldWithBrowseButton().apply {
    val descriptor = FileChooserDescriptor(false, true, false, false, false, false)
      .withFileFilter { it.extension == "xcodeproj" || it.extension == "xcworkspace" }
    addBrowseFolderListener(project, descriptor)
  }
  private val scheme = JBTextField()
  private val device = ComboBox<SimDevice>().apply {
    renderer = SimpleListCellRenderer.create("") { it.name + " (" + it.runtime + ")" }
  }
  private var savedUdid: String? = null

  override fun resetEditorFrom(configuration: SimulatorRunConfiguration) {
    container.text = configuration.options.container.orEmpty()
    scheme.text = configuration.options.scheme.orEmpty()
    savedUdid = configuration.options.deviceUdid
    loadDevices()
  }

  override fun applyEditorTo(configuration: SimulatorRunConfiguration) {
    configuration.options.container = container.text.trim().ifEmpty { null }
    configuration.options.scheme = scheme.text.trim().ifEmpty { null }
    configuration.options.deviceUdid = (device.selectedItem as? SimDevice)?.udid ?: savedUdid
  }

  override fun createEditor(): JComponent = panel {
    row(SwiftBundle.message("simulator.run.container")) { cell(container).align(AlignX.FILL) }
    row(SwiftBundle.message("simulator.run.scheme")) { cell(scheme).align(AlignX.FILL) }
    row(SwiftBundle.message("simulator.run.device")) { cell(device).align(AlignX.FILL) }
  }

  // The user opened this editor: simctl runs off the EDT
  private fun loadDevices() {
    ApplicationManager.getApplication().executeOnPooledThread {
      val devices = runCatching { Simctl.devices() }.getOrDefault(emptyList())
      ApplicationManager.getApplication().invokeLater({
        device.removeAllItems()
        devices.forEach(device::addItem)
        devices.firstOrNull { it.udid == savedUdid }?.let { device.selectedItem = it }
      }, ModalityState.any())
    }
  }
}
