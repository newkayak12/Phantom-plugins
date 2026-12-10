// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces.core

import com.intellij.ide.impl.OpenProjectTask
import com.intellij.ide.impl.ProjectUtil
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionPlaces
import com.intellij.openapi.actionSystem.ActionUiKind
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.ex.ActionUtil
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.EDT
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.asContextElement
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.components.serviceIfCreated
import com.intellij.openapi.options.advanced.AdvancedSettings
import com.intellij.openapi.options.advanced.AdvancedSettingsChangeListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.project.ProjectCloseListener
import com.intellij.openapi.project.ProjectNameListener
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.openapi.wm.IdeFrame
import com.intellij.openapi.wm.ex.WelcomeScreenProjectProvider
import com.intellij.util.SystemProperties
import com.intellij.util.concurrency.annotations.RequiresEdt
import com.intellij.util.messages.MessageBusConnection
import org.jetbrains.annotations.TestOnly
import java.awt.AWTEvent
import java.awt.Component
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.event.AWTEventListener
import java.awt.event.HierarchyEvent
import java.nio.file.Path
import javax.swing.JFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The open project windows: their (hidden) tab strips and the [WindowStack] that keeps the windows on top of each other.
 * A project window joins when its strip is added to the frame and leaves when the strip is removed. The Projects and
 * Files lists ([addListener]) show the open projects. EDT only.
 *
 * The platform shows a new project frame at its own saved bounds and adds the strip only after that, once the project
 * is set. So a project frame about to be shown is put where the stack is when it gets its native window, right before
 * it is shown ([placeNewFrame]); it joins later, with its strip.
 *
 * A [detachProject]ed project leaves the stack and the tabs: its window is free (never hidden, moved or resized by the
 * stack), until [attachProject] puts it back as the last tab.
 *
 * [openSideBySide] shows two project windows side by side over the stack's area ([WindowStack.split]); both of their
 * tabs are marked side by side until it ends.
 *
 * The git checkout of each open project is read off the EDT ([readCheckouts]) when it opens, when a project window is
 * activated and when the HEAD file of one changes in the VFS: tabs of one repository are titled by their branch, and a
 * project that opens is put next to the other tabs of its repository.
 */
@Service(Service.Level.APP)
class ProjectTabsService(internal val scope: CoroutineScope) : Disposable {
  private val stack = WindowStack()
  private val strips = ArrayList<ProjectTabStrip>()
  private val openOrder = ArrayList<Project>()

  // projects taken out of the stack into a window of their own, until attached again or closed (not kept on restart)
  private val detached = ArrayList<Project>()

  private val checkouts = HashMap<Project, GitCheckout>()

  // the Projects and Files lists, told whenever the strips are refreshed (projects opened, closed, reordered, renamed)
  private val listeners = ArrayList<() -> Unit>()

  // projects opened whose checkout is not read yet: they move next to their repository's tabs once it is
  private val placing = ArrayList<Project>()
  private var reading = false
  // projects whose checkout is read next, once the read under way ends
  private val toRead = ArrayList<Project>()

  // the open and recent projects with their checkouts, shared by the lists of every frame while they reload together
  private var knownInput: Any? = null
  private var known: Deferred<List<KnownProject>>? = null

  // the HEAD files of the open checkouts, read by the VFS listener off the EDT
  @Volatile
  private var heads: Set<String> = emptySet()

  // Window.show() makes the frame displayable (addNotify) and only then shows it; the event comes in between.
  // Registered only while the setting is on: a toolkit listener for HIERARCHY_EVENT_MASK makes AWT create a HierarchyEvent
  // for every subtree change of every IDE window (Component.createHierarchyEvents checks Toolkit.enabledOnToolkit).
  private val newFrameListener = AWTEventListener { e ->
    if (e is HierarchyEvent && e.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong() != 0L) placeNewFrame(e.component)
  }

  // A branch switched in the IDE; one switched in a terminal is read when a project window is activated. Connected only
  // while the setting is on: an application VFS listener is called for every batch of file events in the IDE.
  private var headsConnection: MessageBusConnection? = null

  init {
    listenForNewFrames(isEnabled)
    listenForHeads(isEnabled)
    stack.single = isEnabled
  }

  override fun dispose() {
    Toolkit.getDefaultToolkit().removeAWTEventListener(newFrameListener)
    // the plugin is unloaded: no window stays hidden
    stack.single = false
  }

  val isEnabled: Boolean get() = AdvancedSettings.getBoolean(ProjectTabs.SETTING_ID)

  private fun listenForHeads(on: Boolean) {
    if (on == (headsConnection != null)) return
    if (!on) {
      headsConnection?.disconnect()
      headsConnection = null
      return
    }
    headsConnection = ApplicationManager.getApplication().messageBus.connect(this).apply {
      subscribe(VirtualFileManager.VFS_CHANGES, object : BulkFileListener {
        override fun after(events: List<VFileEvent>) {
          val watched = heads
          if (watched.isNotEmpty() && events.any { it.path in watched }) {
            ApplicationManager.getApplication().invokeLater({ readCheckouts() }, ModalityState.any())
          }
        }
      })
    }
  }

  @get:TestOnly
  internal val isListeningForHeads: Boolean get() = headsConnection != null

  private fun listenForNewFrames(on: Boolean) {
    // Removed first: the toolkit keeps one entry per add, and settingChanged may run while the setting stays on.
    val toolkit = Toolkit.getDefaultToolkit()
    toolkit.removeAWTEventListener(newFrameListener)
    if (on) toolkit.addAWTEventListener(newFrameListener, AWTEvent.HIERARCHY_EVENT_MASK)
  }

  private fun placeNewFrame(component: Component) {
    // a project frame, not a detached editor window; not shown yet
    if (component !is JFrame || component !is IdeFrame || component is IdeFrame.Child) return
    if (!component.isDisplayable || component.isVisible || !ApplicationManager.getApplication().isDispatchThread) return
    if (isEnabled) stack.place(FrameWindow(component, null))
  }

  @RequiresEdt
  internal fun attach(strip: ProjectTabStrip) {
    if (strips.any { it === strip }) return
    strips += strip
    if (openOrder.none { it === strip.project }) {
      openOrder += strip.project
      placing += strip.project
      readCheckouts()
    }
    strip.window?.let { stack.add(it, align = isEnabled) }
    refresh()
  }

  @RequiresEdt
  internal fun detach(strip: ProjectTabStrip) {
    if (!strips.removeIf { it === strip }) return
    if (strips.none { it.project === strip.project }) detached.removeIf { it === strip.project }
    val next = strip.window?.let(stack::remove)
    // the window in front closed: the one before it comes back in its place, unless the IDE is quitting
    if (next != null && !ApplicationManager.getApplication().isExitInProgress) {
      ApplicationManager.getApplication().invokeLater({
        if (strips.any { it.window === next }) stack.switchTo(next)
      }, ModalityState.any())
    }
    refresh()
  }

  /** Also when a hidden project window is shown by someone else than the stack: it comes to front in place. */
  @RequiresEdt
  internal fun windowActivated(window: StackedWindow) {
    if (isEnabled) {
      refreshAfter { stack.activated(window) }
      // a branch switched outside the IDE shows on the window activated; the other windows are read when they are
      strips.firstOrNull { it.window === window }?.project?.let(::readCheckouts)
    }
  }

  /**
   * Reads the git checkout of [only], else of every open project, on the IO dispatcher. Tabs are refreshed when one
   * changed (another branch), and a project that just opened moves next to the other tabs of its repository.
   */
  @RequiresEdt
  private fun readCheckouts(only: Project? = null) {
    for (project in only?.let(::listOf) ?: openOrder) if (toRead.none { it === project }) toRead += project
    if (!reading) startReading()
  }

  @RequiresEdt
  private fun startReading() {
    reading = true
    val projects = toRead.filter { !it.isDisposed }
    toRead.clear()
    scope.launch(Dispatchers.IO) {
      val read = projects.map { p -> p to p.basePath?.let { GitCheckouts.read(Path.of(it)) } }
      withContext(Dispatchers.EDT + ModalityState.any().asContextElement()) { checkoutsRead(read) }
    }
  }

  @RequiresEdt
  private fun checkoutsRead(read: List<Pair<Project, GitCheckout?>>) {
    reading = false
    var changed = false
    for ((project, checkout) in read) {
      if (openOrder.none { it === project } || checkouts[project] == checkout) continue
      changed = true
      if (checkout == null) checkouts.remove(project) else checkouts[project] = checkout
    }
    for ((project, _) in read) {
      if (!placing.removeIf { it === project }) continue
      val order = ProjectTabs.placed(openOrder, project) { checkouts[it]?.commonDir }
      if (order == openOrder) continue
      openOrder.clear()
      openOrder += order
      changed = true
    }
    heads = checkouts.values.mapTo(HashSet()) { FileUtil.toSystemIndependentName(it.head) }
    if (toRead.isNotEmpty()) startReading()
    if (changed) refresh()
  }

  /** Records a move of [window] when it happens; true when it leads and [flushMoves] should follow (debounced). */
  @RequiresEdt
  internal fun windowMoved(window: StackedWindow): Boolean = isEnabled && stack.moved(window)

  /** Pushes the pending move; true when it is still pending (the window in front may be entering full screen). */
  @RequiresEdt
  internal fun flushMoves(): Boolean {
    if (!isEnabled) return false
    // maximizing or full screen of a window side by side ends side by side
    refreshAfter { stack.flush() }
    return stack.hasPendingMove
  }

  /** Runs [change] and refreshes the strips when it ended side by side. */
  private fun refreshAfter(change: () -> Unit) {
    val before = stack.splitPair
    change()
    if (stack.splitPair != before) refresh()
  }

  @RequiresEdt
  internal fun settingChanged() {
    listenForNewFrames(isEnabled)
    listenForHeads(isEnabled)
    if (!isEnabled) stack.unsplit()
    stack.single = isEnabled
    if (isEnabled) {
      val windows = strips.filter { !isDetached(it.project) }.mapNotNull { it.window }
      val leader = windows.firstOrNull { it.isActive } ?: windows.firstOrNull { it === stack.front } ?: windows.firstOrNull()
      leader?.let(stack::lead)
    }
    refresh()
  }

  /** Brings the window of [project] to front, in place. False when the project has no window here. */
  @RequiresEdt
  fun switchTo(project: Project): Boolean {
    val window = strips.firstOrNull { it.project === project }?.window ?: return false
    if (isEnabled && !isDetached(project)) {
      // before the window comes to front, so it shows with the layout already; not to a window already on screen beside it
      if (!stack.isInSplit(window)) strips.firstOrNull { it.window === stack.front }?.project?.let { ToolWindowLayoutSync.copy(it, project) }
      refreshAfter { stack.switchTo(window) }
    }
    else {
      window.activate()
    }
    return true
  }

  /** Switches to the open project at [path] (its presentable URL or base path). False when none is open here. */
  @RequiresEdt
  fun switchTo(path: String): Boolean {
    val wanted = FileUtil.toSystemIndependentName(path).trimEnd('/')
    val project = openOrder.firstOrNull { p ->
      !p.isDisposed && listOfNotNull(p.presentableUrl, p.basePath).any { FileUtil.toSystemIndependentName(it).trimEnd('/') == wanted }
    } ?: return false
    return switchTo(project)
  }

  /** Switches to the project [offset] tabs away from [project], wrapping around. */
  @RequiresEdt
  fun switchBy(project: Project?, offset: Int) {
    val open = openTabs()
    if (open.size < 2) return
    val index = open.indexOfFirst { it === project }.coerceAtLeast(0)
    switchTo(open[Math.floorMod(index + offset, open.size)])
  }

  /** Whether Next/Previous Project Window has another tab to go to. */
  fun canSwitch(): Boolean = openTabs().size > 1

  private fun openTabs(): List<Project> =
    openOrder.filter { p -> !p.isDisposed && strips.any { it.project === p } && !isDetached(p) }

  fun isDetached(project: Project): Boolean = detached.any { it === project }

  /** Whether [project] is one of the project tabs and another tab is left when it is detached. */
  fun canDetach(project: Project): Boolean = isEnabled && openTabs().let { tabs -> tabs.size > 1 && tabs.any { it === project } }

  /**
   * Takes [project] out of the tabs into a window of its own: the stack lets go of its window, which is shown, put
   * [DETACH_STEP][WindowStack.DETACH_STEP] apart from the stack (moved by [moveBy] instead when a tab is dragged out) and
   * brought to front. When it was the tab in front, the next tab comes to front in the stack.
   */
  @RequiresEdt
  fun detachProject(project: Project, moveBy: Point? = null) {
    if (!canDetach(project)) return
    val tabs = openTabs()
    val window = strips.firstOrNull { it.project === project }?.window
    val wasFront = window != null && window === stack.front
    // side by side, the other one of the pair takes the place
    val partner = window?.takeIf(stack::isInSplit)?.let { w -> stack.splitPair?.toList()?.firstOrNull { it !== w } }
    detached += project
    if (window != null) {
      stack.remove(window)
      val state = window.state
      if (!state.fullScreen && !window.isInTransition) {
        val bounds = if (moveBy != null) Rectangle(state.bounds).apply { translate(moveBy.x, moveBy.y) }
        else WindowStack.cascaded(state.bounds, WindowStack.DETACH_STEP * detached.size, window.screen)
        window.apply(WindowState(bounds, maximized = false, fullScreen = false))
      }
      // Shown only once it is in place, as WindowStack.switchTo does, so it never appears on the stack first
      if (!window.isShown) window.show(true)
    }
    val next = partner?.let { p -> strips.firstOrNull { it.window === p }?.project } ?: if (wasFront) ProjectTabs.neighbor(tabs, project) else null
    next?.let(::switchTo)
    window?.activate()
    refresh()
  }

  /** The projects side by side, left first; empty when there are none. */
  fun sideBySide(): List<Project> =
    stack.splitPair?.toList()?.mapNotNull { w -> strips.firstOrNull { it.window === w }?.project } ?: emptyList()

  /** Whether [partner] can be shown side by side with [current]: two different project tabs with a window each. */
  fun canOpenSideBySide(current: Project, partner: Project): Boolean {
    if (!isEnabled || current === partner) return false
    val tabs = openTabs()
    if (tabs.none { it === current } || tabs.none { it === partner }) return false
    val pair = sideBySide()
    if (pair.any { it === current } && pair.any { it === partner }) return false
    return windowOf(current) != null && windowOf(partner) != null
  }

  /** Shows [current] on the left half of the stack's area and [partner] on the right half. */
  @RequiresEdt
  fun openSideBySide(current: Project, partner: Project) {
    if (!canOpenSideBySide(current, partner)) return
    val left = windowOf(current) ?: return
    val right = windowOf(partner) ?: return
    if (stack.split(left, right)) refresh()
  }

  /** Ends side by side: [keep] (else the one in front of the two) takes the whole stack again. */
  @RequiresEdt
  fun exitSideBySide(keep: Project? = null) {
    refreshAfter { stack.unsplit(keep?.let(::windowOf)) }
  }

  private fun windowOf(project: Project): FrameWindow? = strips.firstOrNull { it.project === project }?.window

  /** Puts a detached [project] back into the tabs, as the last one, and brings it to front in the stack. */
  @RequiresEdt
  fun attachProject(project: Project) {
    if (!isEnabled || !detached.removeIf { it === project }) return
    placing.removeIf { it === project }
    val order = ProjectTabs.attached(openOrder, project)
    openOrder.clear()
    openOrder += order
    val window = strips.firstOrNull { it.project === project }?.window
    if (window != null) {
      // the layout of the tab in front, before the window joins and becomes the front itself
      strips.firstOrNull { it.window === stack.front }?.project?.let { ToolWindowLayoutSync.copy(it, project) }
      stack.add(window)
      stack.switchTo(window)
    }
    refresh()
  }

  /** Calls [listener] on the EDT whenever the open projects change, until [parent] is disposed. */
  @RequiresEdt
  internal fun addListener(parent: Disposable, listener: () -> Unit) {
    listeners += listener
    Disposer.register(parent) { listeners.remove(listener) }
  }

  /**
   * The open and recent projects with their checkouts ([ProjectsList.known]), read off the EDT. The list of every frame
   * reloads on the same events, so calls with the same projects during one EDT event share one read; the next event reads
   * again, as a branch may have changed by then.
   */
  @RequiresEdt
  internal fun knownProjects(open: List<Triple<Any, String, String>>, recent: List<Pair<String, String>>): Deferred<List<KnownProject>> {
    val input = open to recent
    known?.takeIf { knownInput == input }?.let { return it }
    val read = scope.async(Dispatchers.IO) { ProjectsList.known(open, recent) }
    knownInput = input
    known = read
    ApplicationManager.getApplication().invokeLater({
      if (known === read) {
        known = null
        knownInput = null
      }
    }, ModalityState.any())
    return read
  }

  /** The open projects in tab order, detached ones included; not Home, the welcome screen project. */
  internal fun openProjects(): List<Project> =
    openOrder.filter { !it.isDisposed && !WelcomeScreenProjectProvider.isWelcomeScreenProject(it) }

  /**
   * Opens the project at [path] as a tab of the window. From Home ([from] is the welcome screen project) the platform
   * closes Home and the project takes its frame, as it does for every project opened from a welcome screen project.
   */
  fun open(path: Path, from: Project?) {
    val home = from?.takeIf { WelcomeScreenProjectProvider.isWelcomeScreenProject(it) }
    scope.launch {
      ProjectUtil.openOrImportAsync(path, OpenProjectTask {
        projectToClose = home
        forceOpenInNewFrame = home == null
      })
    }
  }

  /** Closes [project] the way File | Close Project does (the welcome screen comes back after the last one). */
  @RequiresEdt
  fun close(project: Project) {
    val action = ActionManager.getInstance().getAction(ProjectTabs.CLOSE_PROJECT_ACTION_ID) ?: return
    val context = SimpleDataContext.getProjectContext(project)
    val event = AnActionEvent.createEvent(action, context, null, ActionPlaces.UNKNOWN, ActionUiKind.NONE, null)
    ActionUtil.updateAction(action, event)
    if (event.presentation.isEnabled) ActionUtil.performAction(action, event)
  }

  internal fun projectClosed(project: Project) {
    refreshLater {
      openOrder.removeIf { it === project }
      detached.removeIf { it === project }
      placing.removeIf { it === project }
      toRead.removeIf { it === project }
      checkouts.remove(project)
    }
  }

  internal fun refreshLater(before: () -> Unit = {}) {
    ApplicationManager.getApplication().invokeLater({ before(); refresh() }, ModalityState.any())
  }

  @RequiresEdt
  private fun refresh() {
    val open = openTabs().map { OpenProject(it, it.name, it.presentableUrl, checkouts[it]) }
    val sideBySide = sideBySide()
    val home = SystemProperties.getUserHome()
    for (strip in strips) {
      if (isDetached(strip.project)) {
        // a window of its own, its only tab; Window | Attach to Project Tabs takes it back
        strip.display(ProjectTabs.tabs(listOf(OpenProject(strip.project, strip.project.name, strip.project.presentableUrl)), strip.project, home))
      }
      else {
        strip.display(ProjectTabs.tabs(open, strip.project, home, sideBySide))
      }
    }
    listeners.toList().forEach { it() }
  }

  companion object {
    fun getInstance(): ProjectTabsService = service()
  }
}

internal class ProjectTabsCloseListener : ProjectCloseListener {
  override fun projectClosed(project: Project) {
    serviceIfCreated<ProjectTabsService>()?.projectClosed(project)
  }
}

internal class ProjectTabsRenameListener : ProjectNameListener {
  override fun nameChanged(newName: String?) {
    serviceIfCreated<ProjectTabsService>()?.refreshLater()
  }
}

internal class ProjectTabsSettingListener : AdvancedSettingsChangeListener {
  override fun advancedSettingChanged(id: String, oldValue: Any, newValue: Any) {
    if (id != ProjectTabs.SETTING_ID) return
    val service = serviceIfCreated<ProjectTabsService>() ?: return
    ApplicationManager.getApplication().invokeLater({ service.settingChanged() }, ModalityState.any())
  }
}
