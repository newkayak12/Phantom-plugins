// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.ui.JBSplitter
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.table.TableView
import com.intellij.util.ui.ColumnInfo
import com.intellij.util.ui.ListTableModel
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.nio.file.Path
import javax.swing.JButton
import javax.swing.JPanel

data class AvdRow(val name: String, val serial: String?)

/** Lists devices and AVDs when opened and on Refresh only; every SDK tool runs on a pooled thread. */
class DevicesPanel(private val project: Project) {
  val deviceModel = ListTableModel<AdbDevice>(
    column<AdbDevice>("column.serial") { it.serial },
    column<AdbDevice>("column.state") { it.state },
    column<AdbDevice>("column.model") { it.model.orEmpty() },
  )
  val avdModel = ListTableModel<AvdRow>(
    column<AvdRow>("column.avd") { it.name },
    column<AvdRow>("column.running") { it.serial.orEmpty() },
  )
  private val deviceTable = TableView(deviceModel).apply { emptyText.text = AndroidBundle.message("empty.devices") }
  private val avdTable = TableView(avdModel).apply { emptyText.text = AndroidBundle.message("empty.avds") }
  private val status = JBLabel()
  val component = JPanel(BorderLayout())

  init {
    val buttons = JPanel(FlowLayout(FlowLayout.LEFT))
    buttons.add(button("action.refresh") { refresh() })
    buttons.add(button("action.start.emulator") { avdTable.selectedObject?.let(::startEmulator) })
    buttons.add(button("action.stop.emulator") { stopEmulator() })
    buttons.add(button("action.connect") { connect() })
    buttons.add(status)
    val split = JBSplitter(false, 0.6f).apply {
      firstComponent = JBScrollPane(deviceTable)
      secondComponent = JBScrollPane(avdTable)
    }
    component.add(buttons, BorderLayout.NORTH)
    component.add(split, BorderLayout.CENTER)
    refresh()
  }

  fun selectedDevice(): AdbDevice? = deviceTable.selectedObject ?: deviceModel.items.singleOrNull()

  fun refresh() = withSdk { sdk ->
    val adb = AndroidSdk.adb(sdk)
    val devices = AdbOutput.parseDevices(SdkTools.run(adb, "devices", "-l").stdout)
    val running = devices.filter { it.isEmulator && it.state == "device" }
      .associateBy { AdbOutput.parseAvdName(SdkTools.run(adb, "-s", it.serial, "emu", "avd", "name").stdout) }
    val avds = AdbOutput.parseAvds(SdkTools.run(AndroidSdk.emulator(sdk), "-list-avds").stdout)
      .map { AvdRow(it, running[it]?.serial) }
    ui {
      deviceModel.items = devices
      avdModel.items = avds
      status.text = ""
    }
  }

  private fun startEmulator(avd: AvdRow) = withSdk { sdk ->
    SdkTools.startEmulator(sdk, avd.name)
    ui { status.text = AndroidBundle.message("status.emulator.starting", avd.name) }
  }

  private fun stopEmulator() {
    val serial = deviceTable.selectedObject?.serial?.takeIf { it.startsWith("emulator-") }
      ?: avdTable.selectedObject?.serial ?: return
    withSdk { sdk ->
      SdkTools.run(AndroidSdk.adb(sdk), "-s", serial, "emu", "kill")
      refresh()
    }
  }

  private fun connect() {
    val address = Messages.showInputDialog(
      project,
      AndroidBundle.message("dialog.connect.message"),
      AndroidBundle.message("dialog.connect.title"),
      null,
    )?.trim()?.takeIf { it.isNotEmpty() } ?: return
    withSdk { sdk ->
      val output = SdkTools.run(AndroidSdk.adb(sdk), "connect", address)
      refresh()
      ui { status.text = (output.stdout + output.stderr).trim() }
    }
  }

  private fun withSdk(work: (Path) -> Unit) {
    status.text = ""
    ApplicationManager.getApplication().executeOnPooledThread {
      val sdk = AndroidSettings.sdk(project)
      if (sdk == null) {
        ui { status.text = AndroidBundle.message("status.no.sdk") }
      } else {
        runCatching { work(sdk) }.onFailure { e -> ui { status.text = e.message.orEmpty() } }
      }
    }
  }

  private fun ui(block: () -> Unit) = ApplicationManager.getApplication().invokeLater(block, ModalityState.any())

  private fun button(key: String, action: () -> Unit) = JButton(AndroidBundle.message(key)).apply { addActionListener { action() } }
}

internal fun <T> column(key: String, value: (T) -> Any): ColumnInfo<T, Any> =
  object : ColumnInfo<T, Any>(AndroidBundle.message(key)) {
    override fun valueOf(item: T): Any = value(item)
  }
