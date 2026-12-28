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
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.xcode.XcodeBuildServer
import java.io.File
import javax.swing.JComponent
import javax.swing.Timer
import javax.swing.event.DocumentEvent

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
    renderer = SimpleListCellRenderer.create { label, value, _ ->
      label.text = when {
        value == null -> ""
        value.physical -> SwiftBundle.message("device.destination", value.name, value.runtime)
        else -> value.name + " (" + value.runtime + ")"
      }
    }
  }
  private var savedUdid: String? = null
  private var savedPhysical = false
  private var products = emptyMap<String, SimulatorSchemes.Product>()
  private var schemeRequest = 0
  private var disposed = false
  private var fillingContainer = false
  private var suggestedScheme: String? = null
  private val schemeReload = Timer(350) { loadSchemes() }.apply { isRepeats = false }

  init {
    scheme.renderer = SimpleListCellRenderer.create { label, name, _ ->
      label.text = when (products[name]) {
        SimulatorSchemes.Product.APP -> SwiftBundle.message("simulator.run.scheme.app", name)
        SimulatorSchemes.Product.NON_APP -> SwiftBundle.message("simulator.run.scheme.nonApp", name)
        SimulatorSchemes.Product.UNKNOWN -> SwiftBundle.message("simulator.run.scheme.unknown", name)
        null -> name.orEmpty()
      }
    }
    container.textField.document.addDocumentListener(object : DocumentAdapter() {
      override fun textChanged(e: DocumentEvent) {
        if (fillingContainer) return
        schemeRequest++
        schemeReload.restart()
      }
    })
  }

  override fun resetEditorFrom(configuration: SimulatorRunConfiguration) {
    container.text = configuration.options.container.orEmpty()
    scheme.selectedItem = configuration.options.scheme.orEmpty()
    buildOnly.isSelected = configuration.options.buildOnly
    test.isSelected = configuration.options.test
    onlyTesting.text = configuration.options.onlyTesting.orEmpty()
    savedUdid = configuration.options.deviceUdid
    savedPhysical = configuration.options.physicalDevice
    suggestedScheme = null
    schemeReload.stop()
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
    row(SwiftBundle.message("simulator.run.scheme")) {
      cell(scheme).align(AlignX.FILL).comment(SwiftBundle.message("simulator.run.scheme.comment"))
    }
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
        if (disposed || project.isDisposed) return@invokeLater
        device.removeAllItems()
        devices.forEach(device::addItem)
        devices.firstOrNull { it.udid == savedUdid }?.let { device.selectedItem = it }
      }, ModalityState.any())
    }
  }

  private fun loadSchemes() {
    val base = project.basePath?.let(::File) ?: return
    val chosen = container.text.trim()
    val request = ++schemeRequest
    ApplicationManager.getApplication().executeOnPooledThread {
      val path = if (chosen.isEmpty()) SimulatorSchemes.findContainer(base) else base.resolve(chosen)
      val found = path?.let { xcodeContainer ->
        runCatching {
          val output = ExecUtil.execAndGetOutput(XcodeBuildServer.listCommand(base.toPath(), xcodeContainer.path), 60_000)
          XcodeBuildServer.parseSchemes(output.stdout).associateWith { SimulatorSchemes.product(xcodeContainer, it) }
        }.getOrDefault(emptyMap())
      }.orEmpty()
      ApplicationManager.getApplication().invokeLater({
        if (disposed || project.isDisposed || request != schemeRequest) return@invokeLater
        val typed = (scheme.editor.item as? String)?.takeIf { it.isNotBlank() && it != suggestedScheme }
        suggestedScheme = if (typed == null) SimulatorSchemes.defaultScheme(found) else null
        products = found
        bulkUpdate {
          if (chosen.isEmpty() && path != null) {
            fillingContainer = true
            try {
              container.text = path.path
            }
            finally {
              fillingContainer = false
            }
          }
          scheme.removeAllItems()
          found.keys.sortedBy { found[it] != SimulatorSchemes.Product.APP }.forEach(scheme::addItem)
          scheme.selectedItem = typed ?: suggestedScheme.orEmpty()
        }
        fireEditorStateChanged()
      }, ModalityState.any())
    }
  }

  override fun disposeEditor() {
    disposed = true
    schemeReload.stop()
  }
}
