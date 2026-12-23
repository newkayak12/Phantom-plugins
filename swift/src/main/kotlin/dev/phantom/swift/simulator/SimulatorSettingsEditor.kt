// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.xcode.XcodeBuildServer
import java.io.File
import javax.swing.JComponent

class SimulatorSettingsEditor(private val project: Project) : SettingsEditor<SimulatorRunConfiguration>() {
  private val container = TextFieldWithBrowseButton().apply {
    val descriptor = FileChooserDescriptor(false, true, false, false, false, false)
      .withFileFilter { it.extension == "xcodeproj" || it.extension == "xcworkspace" }
    addBrowseFolderListener(project, descriptor)
  }
  // Editable: xcodebuild -list needs Xcode, and a scheme can still be typed when it finds none
  private val scheme = ComboBox<String>().apply { isEditable = true }
  private val buildOnly = JBCheckBox(SwiftBundle.message("simulator.run.buildOnly"))
  private val test = JBCheckBox(SwiftBundle.message("simulator.run.test"))
  private val onlyTesting = JBTextField()
  private val device = ComboBox<SimDevice>().apply {
    renderer = SimpleListCellRenderer.create("") {
      if (it.physical) SwiftBundle.message("device.destination", it.name, it.runtime) else it.name + " (" + it.runtime + ")"
    }
  }
  private var savedUdid: String? = null
  private var savedPhysical = false

  override fun resetEditorFrom(configuration: SimulatorRunConfiguration) {
    container.text = configuration.options.container.orEmpty()
    scheme.selectedItem = configuration.options.scheme.orEmpty()
    buildOnly.isSelected = configuration.options.buildOnly
    test.isSelected = configuration.options.test
    onlyTesting.text = configuration.options.onlyTesting.orEmpty()
    savedUdid = configuration.options.deviceUdid
    savedPhysical = configuration.options.physicalDevice
    loadDevices()
    loadSchemes()
  }

  override fun applyEditorTo(configuration: SimulatorRunConfiguration) {
    configuration.options.container = container.text.trim().ifEmpty { null }
    configuration.options.scheme = (scheme.editor.item as? String ?: scheme.selectedItem as? String)?.trim()?.ifEmpty { null }
    configuration.options.buildOnly = buildOnly.isSelected
    configuration.options.test = test.isSelected
    configuration.options.onlyTesting = onlyTesting.text.trim().ifEmpty { null }
    val selected = device.selectedItem as? SimDevice
    configuration.options.deviceUdid = selected?.udid ?: savedUdid
    configuration.options.physicalDevice = selected?.physical ?: savedPhysical
  }

  override fun createEditor(): JComponent = panel {
    row(SwiftBundle.message("simulator.run.container")) { cell(container).align(AlignX.FILL) }
    row(SwiftBundle.message("simulator.run.scheme")) { cell(scheme).align(AlignX.FILL) }
    row(SwiftBundle.message("simulator.run.device")) { cell(device).align(AlignX.FILL) }
    row { cell(buildOnly) }
    row { cell(test) }
    row(SwiftBundle.message("simulator.run.onlyTesting")) {
      cell(onlyTesting).align(AlignX.FILL).comment(SwiftBundle.message("simulator.run.onlyTesting.comment"))
    }
  }

  // The user opened this editor: simctl and devicectl run off the EDT. Simulators first, then connected devices, as Xcode's destination menu
  private fun loadDevices() {
    ApplicationManager.getApplication().executeOnPooledThread {
      val devices = runCatching { Simctl.devices() }.getOrDefault(emptyList()) + runCatching { Devicectl.devices() }.getOrDefault(emptyList())
      ApplicationManager.getApplication().invokeLater({
        device.removeAllItems()
        devices.forEach(device::addItem)
        devices.firstOrNull { it.udid == savedUdid }?.let { device.selectedItem = it }
      }, ModalityState.any())
    }
  }

  // The schemes of the chosen project or workspace, or of the one in the project directory, as Xcode's scheme menu lists them
  private fun loadSchemes() {
    val basePath = project.basePath ?: return
    val chosen = container.text.trim()
    ApplicationManager.getApplication().executeOnPooledThread {
      val path = chosen.ifEmpty {
        LocalFileSystem.getInstance().findFileByPath(basePath)?.let(XcodeBuildServer::container)?.path.orEmpty()
      }
      val schemes = if (path.isEmpty()) {
        emptyList()
      } else {
        runCatching {
          XcodeBuildServer.parseSchemes(ExecUtil.execAndGetOutput(XcodeBuildServer.listCommand(File(basePath).toPath(), path), 60_000).stdout)
        }.getOrDefault(emptyList())
      }
      ApplicationManager.getApplication().invokeLater({
        val typed = scheme.editor.item as? String
        scheme.removeAllItems()
        schemes.forEach(scheme::addItem)
        scheme.selectedItem = typed?.takeIf { it.isNotBlank() } ?: schemes.firstOrNull().orEmpty()
      }, ModalityState.any())
    }
  }
}
