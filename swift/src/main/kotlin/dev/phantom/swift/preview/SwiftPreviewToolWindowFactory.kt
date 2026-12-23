// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.preview

import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.DumbAwareToggleAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileContentChangeEvent
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.content.ContentFactory
import com.intellij.util.Alarm
import com.intellij.util.concurrency.AppExecutorUtil
import com.intellij.util.ui.JBUI
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.SwiftFileType
import dev.phantom.swift.SwiftProjects
import com.intellij.openapi.project.guessProjectDir
import dev.phantom.swift.simulator.SimDevice
import dev.phantom.swift.simulator.Simctl
import java.awt.BorderLayout
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Point
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.image.BufferedImage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.JComponent
import javax.swing.JPanel

/** The SwiftUI Preview tool window, beside the editor. Only on macOS (it runs previews in the iOS Simulator), in a Swift project. */
class SwiftPreviewToolWindowFactory : ToolWindowFactory {
  override suspend fun isApplicableAsync(project: Project): Boolean = SystemInfo.isMac && SwiftProjects.isSwiftProject(project)

  override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
    val panel = SwiftPreviewPanel(project, toolWindow.disposable)
    toolWindow.contentManager.addContent(ContentFactory.getInstance().createContent(panel, null, false))
  }

  companion object {
    const val ID = "SwiftUI Preview"

    /** Opens the tool window on preview [index] of [file], from the gutter icon. */
    fun show(project: Project, file: VirtualFile, index: Int) {
      val toolWindow = ToolWindowManager.getInstance(project).getToolWindow(ID) ?: return
      toolWindow.activate {
        (toolWindow.contentManager.contents.firstOrNull()?.component as? SwiftPreviewPanel)?.show(file, index)
      }
    }
  }
}

/**
 * Runs the selected preview of the Swift file in the editor in an iOS Simulator and shows the simulator's screen, which
 * takes clicks, drags and the scroll wheel. Saving the file injects it again ([SwiftPreviewSession]). Builds run one at
 * a time on a pooled thread; a newer request cancels the running one.
 */
internal class SwiftPreviewPanel(private val project: Project, parent: Disposable) : SimpleToolWindowPanel(true, true), Disposable {
  private val session = SwiftPreviewSession()
  private val executor = AppExecutorUtil.createBoundedApplicationPoolExecutor("SwiftUI Preview", 1)
  private val input = AppExecutorUtil.createBoundedApplicationPoolExecutor("SwiftUI Preview input", 1)
  private val alarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)
  private val generation = AtomicInteger()
  private val saved = ConcurrentHashMap.newKeySet<String>()
  private val combo = ComboBox<SwiftPreview>().apply {
    renderer = SimpleListCellRenderer.create("") { it.name }
    addActionListener { if (!updating) select() }
  }
  private val devices = ComboBox<SimDevice>().apply {
    renderer = SimpleListCellRenderer.create(SwiftBundle.message("preview.noDevice")) { it.name + "  " + it.runtime }
    addActionListener { if (!updating) render() }
  }
  private val screen = ScreenView()
  private val message = JBTextArea().apply {
    isEditable = false
    lineWrap = true
    border = JBUI.Borders.empty(8)
  }
  private var file: VirtualFile? = null
  private var previews = emptyList<SwiftPreview>()
  private var updating = false
  private var autoRender = true
  private var liveFile: VirtualFile? = null
  private var streaming: ScheduledFuture<*>? = null

  // Without full Xcode there are no simulators: say why instead of "no simulator"
  private var deviceProblem: String? = null

  init {
    Disposer.register(parent, this)
    val actions = DefaultActionGroup(
      object : DumbAwareAction(SwiftBundle.message("preview.refresh"), null, AllIcons.Actions.Restart) {
        override fun actionPerformed(e: AnActionEvent) {
          session.reset()
          render()
        }
      },
      object : DumbAwareToggleAction(SwiftBundle.message("preview.onSave"), null, AllIcons.Actions.Lightning) {
        override fun getActionUpdateThread() = ActionUpdateThread.EDT

        override fun isSelected(e: AnActionEvent) = autoRender

        override fun setSelected(e: AnActionEvent, state: Boolean) {
          autoRender = state
        }
      },
    )
    val actionToolbar = ActionManager.getInstance().createActionToolbar("PhantomSwiftPreview", actions, true)
    actionToolbar.targetComponent = this
    toolbar = JPanel(BorderLayout()).apply {
      add(actionToolbar.component, BorderLayout.WEST)
      add(combo, BorderLayout.CENTER)
      add(devices, BorderLayout.EAST)
    }
    screen.onTap = { x, y -> input.execute { session.tap(x, y) } }
    screen.onScroll = { x, y, dx, dy -> input.execute { session.scroll(x, y, dx, dy) } }
    showMessage(SwiftBundle.message("preview.empty"))
    loadDevices()
    val connection = project.messageBus.connect(this)
    connection.subscribe(
      FileEditorManagerListener.FILE_EDITOR_MANAGER,
      object : FileEditorManagerListener {
        override fun selectionChanged(event: FileEditorManagerEvent) {
          event.newFile?.takeIf { it.fileType == SwiftFileType.INSTANCE && it != file }?.let { show(it, 0) }
        }
      },
    )
    // After the save is written to disk, so xcodebuild sees it; a burst of saves updates once
    connection.subscribe(
      VirtualFileManager.VFS_CHANGES,
      object : BulkFileListener {
        override fun after(events: List<VFileEvent>) {
          val current = file ?: return
          val swift = events.filter { it is VFileContentChangeEvent && it.file.fileType == SwiftFileType.INSTANCE && it.isFromSave }
          if (swift.isEmpty()) return
          saved += swift.map { it.path }
          if (autoRender) {
            alarm.cancelAllRequests()
            alarm.addRequest({ show(current, combo.selectedIndex.coerceAtLeast(0)) }, 300)
          }
        }
      },
    )
    FileEditorManager.getInstance(project).selectedFiles.firstOrNull { it.fileType == SwiftFileType.INSTANCE }?.let { show(it, 0) }
  }

  // iOS simulators only, the booted one first, as the previews run on an iPhone or iPad
  private fun loadDevices() {
    ApplicationManager.getApplication().executeOnPooledThread {
      val found = runCatching { Simctl.devices() }.getOrDefault(emptyList()).filter { it.runtime.startsWith("iOS") }
        .sortedBy { !it.booted }
      val problem = if (found.isEmpty()) SwiftPreviewSession.xcodeProblem() else null
      ApplicationManager.getApplication().invokeLater({
        deviceProblem = problem
        updating = true
        found.forEach(devices::addItem)
        updating = false
        if (found.isNotEmpty() && file != null) render()
      }, ModalityState.any()) { project.isDisposed }
    }
  }

  /** Lists [file]'s previews, selects [index] and runs it. */
  fun show(file: VirtualFile, index: Int) {
    val text = FileDocumentManager.getInstance().getDocument(file)?.immutableCharSequence ?: return
    this.file = file
    previews = SwiftPreviews.find(text)
    updating = true
    combo.removeAllItems()
    previews.forEach(combo::addItem)
    combo.selectedIndex = if (index in previews.indices) index else -1
    updating = false
    render()
  }

  // Another preview of the file already injected: the loaded library has it, so nothing is compiled
  private fun select() {
    val index = combo.selectedIndex
    if (liveFile == null || liveFile != file || index !in previews.indices) return render()
    val request = generation.incrementAndGet()
    executor.execute {
      if (request != generation.get()) return@execute
      val result = session.show(index)
      ApplicationManager.getApplication().invokeLater({ if (request == generation.get()) display(result, file) }, ModalityState.any()) { project.isDisposed }
    }
  }

  private fun render() {
    val file = file ?: return
    val index = combo.selectedIndex
    if (index !in previews.indices) return showMessage(SwiftBundle.message("preview.none"))
    val target = PreviewProject.of(file, project.guessProjectDir()) ?: return showMessage(SwiftBundle.message("preview.error.project"))
    val device = devices.selectedItem as? SimDevice
      ?: return showMessage(deviceProblem ?: SwiftBundle.message("preview.error.noDevice"))
    val text = FileDocumentManager.getInstance().getDocument(file)?.text ?: return
    val previews = previews
    val changed = saved.toSet().also { saved.removeAll(it) }
    val request = generation.incrementAndGet()
    session.cancel()
    screen.isBusy = true
    screen.repaint()
    executor.execute {
      if (request != generation.get()) {
        saved += changed
        return@execute
      }
      val result = runCatching { session.preview(SwiftPreviewSession.Request(target, file.path, text, previews, index, device.udid, changed)) }
        .getOrElse { PreviewResult.Failure(it.message ?: it.toString()) }
      // A cancelled run did not take these saves into account: the next one does
      if (result is PreviewResult.Failure && request != generation.get()) saved += changed
      ApplicationManager.getApplication().invokeLater({ if (request == generation.get()) display(result, file) }, ModalityState.any()) { project.isDisposed }
    }
  }

  private fun display(result: PreviewResult, file: VirtualFile?) {
    screen.isBusy = false
    when (result) {
      is PreviewResult.Live -> {
        liveFile = file
        setContent(screen)
        revalidate()
        stream()
      }
      is PreviewResult.Failure -> {
        liveFile = null
        showMessage(result.message)
      }
    }
  }

  /**
   * Shows the simulator screen through `simctl io screenshot` a few times a second while the tool window is visible.
   * Public tools have no video stream of a simulator (Simulator.app draws it through private CoreSimulator API).
   */
  private fun stream() {
    if (streaming != null) return
    streaming = AppExecutorUtil.getAppScheduledExecutorService().scheduleWithFixedDelay({
      if (!screen.isShowing || liveFile == null) return@scheduleWithFixedDelay
      val image = session.screenshot() ?: return@scheduleWithFixedDelay
      ApplicationManager.getApplication().invokeLater({
        screen.image = image
        screen.repaint()
      }, ModalityState.any()) { project.isDisposed }
    }, 0, FRAME_INTERVAL_MS, TimeUnit.MILLISECONDS)
  }

  private fun showMessage(text: String) {
    screen.isBusy = false
    message.text = text
    setContent(ScrollPaneFactory.createScrollPane(message))
    revalidate()
  }

  override fun dispose() {
    generation.incrementAndGet()
    streaming?.cancel(false)
    session.cancel()
  }

  private companion object {
    const val FRAME_INTERVAL_MS = 200L
  }

  /** The screenshot scaled to fit, centered. Clicks and drags are passed on in screenshot pixels. */
  private class ScreenView : JComponent() {
    var image: BufferedImage? = null
    var isBusy = false
    var onTap: (Int, Int) -> Unit = { _, _ -> }
    var onScroll: (Int, Int, Int, Int) -> Unit = { _, _, _, _ -> }
    private var drawn = Rectangle()
    private var pressed: Point? = null

    init {
      val mouse = object : MouseAdapter() {
        override fun mousePressed(e: MouseEvent) {
          pressed = e.point
        }

        override fun mouseReleased(e: MouseEvent) {
          val start = pressed ?: return
          pressed = null
          val (x, y) = pixel(start) ?: return
          if (start.distance(e.point) < DRAG_THRESHOLD) return onTap(x, y)
          val (endX, endY) = pixel(e.point) ?: return
          // Dragging content up scrolls down, as with a finger
          onScroll(x, y, x - endX, y - endY)
        }

        override fun mouseWheelMoved(e: MouseWheelEvent) {
          val (x, y) = pixel(e.point) ?: return
          val amount = (e.preciseWheelRotation * WHEEL_PIXELS).toInt()
          if (e.isShiftDown) onScroll(x, y, amount, 0) else onScroll(x, y, 0, amount)
        }
      }
      addMouseListener(mouse)
      addMouseWheelListener(mouse)
    }

    private fun pixel(point: Point): Pair<Int, Int>? {
      val image = image ?: return null
      if (!drawn.contains(point) || drawn.width == 0) return null
      return ((point.x - drawn.x) * image.width / drawn.width) to ((point.y - drawn.y) * image.height / drawn.height)
    }

    override fun paintComponent(g: Graphics) {
      val image = image
      if (image != null) {
        val scale = minOf((width - 2 * MARGIN).toDouble() / image.width, (height - 2 * MARGIN).toDouble() / image.height)
        val w = (image.width * scale).toInt().coerceAtLeast(1)
        val h = (image.height * scale).toInt().coerceAtLeast(1)
        drawn = Rectangle((width - w) / 2, (height - h) / 2, w, h)
        (g as? Graphics2D)?.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(image, drawn.x, drawn.y, w, h, null)
      }
      if (isBusy) AllIcons.Process.Step_1.paintIcon(this, g, 0, 0)
    }

    companion object {
      const val MARGIN = 8
      const val DRAG_THRESHOLD = 6.0
      const val WHEEL_PIXELS = 60.0
    }
  }
}
