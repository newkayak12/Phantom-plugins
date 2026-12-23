// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.CollectionListModel
import com.intellij.ui.ColoredListCellRenderer
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.TitledSeparator
import com.intellij.ui.components.JBList
import com.intellij.ui.content.ContentFactory
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.SwiftProjects
import com.intellij.ui.components.panels.VerticalLayout
import javax.swing.JList
import javax.swing.JPanel

/** Simulators of the installed Xcode, with Boot and Shutdown, and the connected devices. Only on macOS, in a Swift project. */
class SimulatorToolWindowFactory : ToolWindowFactory {
  override suspend fun isApplicableAsync(project: Project): Boolean = SystemInfo.isMac && SwiftProjects.isSwiftProject(project)

  override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
    val panel = SimulatorPanel()
    toolWindow.contentManager.addContent(ContentFactory.getInstance().createContent(panel, null, false))
    panel.refresh()
  }
}

internal class SimulatorPanel : SimpleToolWindowPanel(true, true) {
  val model = CollectionListModel<SimDevice>()
  val deviceModel = CollectionListModel<SimDevice>()
  private val renderer = object : ColoredListCellRenderer<SimDevice>() {
    override fun customizeCellRenderer(list: JList<out SimDevice>, value: SimDevice, index: Int, selected: Boolean, hasFocus: Boolean) {
      icon = if (value.physical) AllIcons.Nodes.Deploy else if (value.booted) AllIcons.Actions.Execute else AllIcons.Nodes.EmptyNode
      append(value.name)
      append("  " + value.runtime + "  " + value.state, SimpleTextAttributes.GRAYED_ATTRIBUTES)
    }
  }
  private val list = JBList(model).apply {
    emptyText.text = SwiftBundle.message("simulator.empty")
    cellRenderer = renderer
  }

  // Read-only: devices are chosen in the run configuration, and Xcode's Devices window manages pairing
  private val deviceList = JBList(deviceModel).apply {
    emptyText.text = SwiftBundle.message("device.empty")
    cellRenderer = renderer
  }

  init {
    val lists = JPanel(VerticalLayout(0)).apply {
      add(list)
      add(TitledSeparator(SwiftBundle.message("device.section")))
      add(deviceList)
    }
    setContent(ScrollPaneFactory.createScrollPane(lists))
    val actions = DefaultActionGroup(
      action("simulator.refresh", AllIcons.Actions.Refresh, { true }) { },
      action("simulator.boot", AllIcons.Actions.Execute, { !it.booted }) { Simctl.boot(it!!.udid) },
      action("simulator.shutdown", AllIcons.Actions.Suspend, { it.booted }) { Simctl.shutdown(it!!.udid) },
    )
    toolbar = com.intellij.openapi.actionSystem.ActionManager.getInstance().createActionToolbar("PhantomSwiftSimulators", actions, true)
      .apply { targetComponent = this@SimulatorPanel }.component
  }

  private fun action(key: String, icon: javax.swing.Icon, enabled: (SimDevice) -> Boolean, run: (SimDevice?) -> Unit) =
    object : DumbAwareAction(SwiftBundle.message(key), null, icon) {
      override fun getActionUpdateThread() = ActionUpdateThread.EDT

      override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = key == "simulator.refresh" || list.selectedValue?.let(enabled) == true
      }

      override fun actionPerformed(e: AnActionEvent) {
        val device = list.selectedValue
        refresh { run(device) }
      }
    }

  /** Runs [before] (a simctl command) and lists simulators and devices again, off the EDT. Errors show as the lists' empty text. */
  fun refresh(before: () -> Unit = {}) {
    list.setPaintBusy(true)
    ApplicationManager.getApplication().executeOnPooledThread {
      val result = runCatching {
        before()
        Simctl.devices()
      }
      val devices = runCatching { Devicectl.devices() }
      ApplicationManager.getApplication().invokeLater({
        list.setPaintBusy(false)
        model.replaceAll(result.getOrDefault(emptyList()))
        list.emptyText.text = result.exceptionOrNull()?.message ?: SwiftBundle.message("simulator.empty")
        deviceModel.replaceAll(devices.getOrDefault(emptyList()))
        deviceList.emptyText.text = devices.exceptionOrNull()?.message ?: SwiftBundle.message("device.empty")
      }, ModalityState.any())
    }
  }
}
