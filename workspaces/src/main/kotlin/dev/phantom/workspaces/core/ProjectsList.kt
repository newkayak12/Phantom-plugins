// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces.core

import com.intellij.icons.AllIcons
import com.intellij.ide.RecentProjectsManager
import com.intellij.ide.RecentProjectsManagerBase
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionGroup
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.DataKey
import com.intellij.openapi.actionSystem.DataSink
import com.intellij.openapi.actionSystem.UiDataProvider
import com.intellij.openapi.application.ApplicationActivationListener
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.EDT
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.asContextElement
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.wm.IdeFrame
import com.intellij.openapi.wm.ex.WelcomeScreenProjectProvider
import com.intellij.ui.CollectionListModel
import com.intellij.ui.ColoredListCellRenderer
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.SearchTextField
import com.intellij.ui.SimpleColoredComponent
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.panels.HorizontalLayout
import com.intellij.ui.hover.ListHoverListener
import com.intellij.util.SystemProperties
import com.intellij.util.concurrency.annotations.RequiresEdt
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Point
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CLOSE_WIDTH = 24
private const val INDENT = 20
private const val GAP = 8

/**
 * The list in the Projects and Files view of [project]'s frame: the open projects and the recent ones, grouped by
 * repository with every worktree of it ([WorkspaceList]). A click switches to an open project, or opens one as a tab of
 * the window (in Home's place when [project] is Home); the × of an open project closes it; its context menu ([MENU_GROUP])
 * detaches it, shows it side by side, renames or deletes it. [searchField] filters by name, location and branch. Reloaded when projects open, close, are
 * reordered or switch branch ([ProjectTabsService]), when the recent projects change and when the IDE comes back to front.
 */
class ProjectsList(internal val project: Project, parent: Disposable) {
  val searchField: SearchTextField = SearchTextField(false)
  val list: JBList<WorkspaceRow> = object : JBList<WorkspaceRow>(), UiDataProvider {
    override fun uiDataSnapshot(sink: DataSink) {
      sink[KEY] = this@ProjectsList
    }
  }

  private val model = CollectionListModel<WorkspaceRow>()
  private val service: ProjectTabsService get() = ProjectTabsService.getInstance()
  private var rows: List<WorkspaceRow> = emptyList()

  // repositories whose main checkout has worktrees under it in the list: its row gets the home icon
  private var withWorktrees: Set<String> = emptySet()
  private var loading: Job? = null
  private var checking: Job? = null

  // GitCheckouts.stamp of each listed repository when the list was read
  private var stamps: Map<String, Long> = emptyMap()

  // the open project Select In asked for before the list was read: selected once it is
  private var pendingSelect: Any? = null

  // the row whose × is under the mouse, -1 for none
  private var closeHovered = -1
  private var disposed = false

  init {
    list.model = model
    list.cellRenderer = Renderer()
    list.selectionMode = ListSelectionModel.SINGLE_SELECTION
    list.emptyText.text = PhantomWorkspacesBundle.message("projects.list.empty")
    searchField.addDocumentListener(object : DocumentAdapter() {
      override fun textChanged(e: DocumentEvent) = show()
    })
    list.addMouseListener(object : MouseAdapter() {
      override fun mousePressed(e: MouseEvent) {
        if (e.isPopupTrigger) showMenu(e.point)
      }

      override fun mouseReleased(e: MouseEvent) {
        if (e.isPopupTrigger) {
          showMenu(e.point)
          return
        }
        val index = indexAt(e.point) ?: return
        val row = model.getElementAt(index)
        val close = row.isOpen && (SwingUtilities.isMiddleMouseButton(e) || SwingUtilities.isLeftMouseButton(e) && isOnClose(e.point, index))
        when {
          close -> service.close(row.key as Project)
          SwingUtilities.isLeftMouseButton(e) && e.clickCount == 1 -> activate(row)
        }
      }
    })
    // the × of an open project shows only on the row under the mouse and the selected one, as on editor tabs, and turns
    // into its hovered form under the mouse; ListHoverListener repaints the rows the mouse enters and leaves
    ListHoverListener.DEFAULT.addTo(list)
    list.addMouseMotionListener(object : MouseMotionAdapter() {
      override fun mouseMoved(e: MouseEvent) = hoverClose(indexAt(e.point)?.takeIf { isOnClose(e.point, it) } ?: -1)
    })
    list.addMouseListener(object : MouseAdapter() {
      override fun mouseExited(e: MouseEvent) = hoverClose(-1)
    })
    list.addKeyListener(object : KeyAdapter() {
      override fun keyPressed(e: KeyEvent) {
        when {
          e.keyCode == KeyEvent.VK_ENTER -> list.selectedValue?.let(::activate)
          e.keyCode == KeyEvent.VK_CONTEXT_MENU || e.keyCode == KeyEvent.VK_F10 && e.isShiftDown -> {
            val index = list.selectedIndex.takeIf { it >= 0 } ?: return
            val bounds = list.getCellBounds(index, index) ?: return
            showMenu(Point(bounds.x + JBUI.scale(INDENT), bounds.y + bounds.height))
            e.consume()
          }
        }
      }

      // like the Recent Projects list of the Welcome screen: typing in the list filters it, so the list needs no speed
      // search of its own that would disagree with the filter
      override fun keyTyped(e: KeyEvent) {
        val c = e.keyChar
        val typed = c != KeyEvent.CHAR_UNDEFINED && !Character.isISOControl(c)
        if (!typed || e.isControlDown || e.isMetaDown) return
        searchField.text += c
        searchField.textEditor.requestFocusInWindow()
        e.consume()
      }
    })
    service.addListener(parent) { reload() }
    ApplicationManager.getApplication().messageBus.connect(parent).subscribe(RecentProjectsManager.RECENT_PROJECTS_CHANGE_TOPIC, object : RecentProjectsManager.RecentProjectsChange {
      override fun change() = reload()
    })
    // worktrees made, moved or removed and branches switched outside the IDE show once it is back in front; the list is
    // read again only when the .git of a listed repository changed or a listed folder came or went
    ApplicationManager.getApplication().messageBus.connect(parent).subscribe(ApplicationActivationListener.TOPIC, object : ApplicationActivationListener {
      override fun applicationActivated(ideFrame: IdeFrame) = reloadIfChanged()
    })
    Disposer.register(parent) {
      disposed = true
      loading?.cancel()
      checking?.cancel()
    }
    reload()
  }

  /** The rows shown now, filtered by the search. */
  val shownRows: List<WorkspaceRow> get() = model.items

  /** Reads the git checkouts and worktrees of the open and recent projects off the EDT, then shows them. */
  @RequiresEdt
  fun reload() {
    if (disposed) return
    val open = service.openProjects().mapNotNull { p -> p.basePath?.let { Triple<Any, String, String>(p, it, p.name) } }
    val manager = RecentProjectsManagerBase.getInstanceEx()
    val home = WelcomeScreenProjectProvider.getWelcomeScreenProjectPath()
    val recent = manager.getRecentPaths().filter { home == null || Path.of(it) != home }.map { it to manager.getProjectName(it) }
    loading?.cancel()
    val read = service.knownProjects(open, recent)
    loading = service.scope.launch {
      val known = read.await()
      val repositories = withContext(Dispatchers.IO) { stamps(known) }
      withContext(Dispatchers.EDT + ModalityState.any().asContextElement()) {
        if (!disposed) {
          stamps = repositories
          rows = WorkspaceList.rows(known, project, SystemProperties.getUserHome())
          withWorktrees = rows.filter { it.isIndented }.mapNotNullTo(HashSet()) { it.repository }
          show()
          pendingSelect?.let {
            pendingSelect = null
            select(it)
          }
        }
      }
    }
  }

  /**
   * Selects the row of the open project [key] and scrolls to it, clearing a search that hides it. Before the list is read,
   * selects it once it is.
   */
  @RequiresEdt
  fun select(key: Any) {
    if (rows.none { it.key === key }) {
      pendingSelect = key
      return
    }
    if (model.items.none { it.key === key }) searchField.text = ""
    val index = model.items.indexOfFirst { it.key === key }
    if (index < 0) return
    list.selectedIndex = index
    list.ensureIndexIsVisible(index)
  }

  /** Reads the list again ([reload]) if a listed repository or folder changed on disk since it was read ([changed]). */
  @RequiresEdt
  private fun reloadIfChanged() {
    if (disposed || loading?.isActive == true || checking?.isActive == true) return
    val read = stamps
    val shown = rows
    checking = service.scope.launch {
      if (withContext(Dispatchers.IO) { changed(read, shown) }) {
        withContext(Dispatchers.EDT + ModalityState.any().asContextElement()) { reload() }
      }
    }
  }

  private fun show() {
    val shown = WorkspaceList.filtered(rows, searchField.text)
    val selected = list.selectedValue?.path
    if (shown != model.items) model.replaceAll(shown)
    val index = WorkspaceList.selectionAfterReload(shown, selected)
    if (index < 0) {
      list.clearSelection()
    }
    else if (index != list.selectedIndex) {
      list.selectedIndex = index
      list.ensureIndexIsVisible(index)
    }
  }

  private fun activate(row: WorkspaceRow) {
    val open = row.key as? Project
    when {
      open == null -> WorktreeActions.open(row.path, project)
      !row.isCurrent -> service.switchTo(open)
    }
  }

  private fun indexAt(point: Point): Int? =
    list.locationToIndex(point).takeIf { it >= 0 && list.getCellBounds(it, it)?.contains(point) == true }

  private fun isOnClose(point: Point, index: Int): Boolean {
    val bounds = list.getCellBounds(index, index) ?: return false
    return point.x >= bounds.x + bounds.width - JBUI.scale(CLOSE_WIDTH)
  }

  private fun hoverClose(index: Int) {
    if (index == closeHovered) return
    closeHovered = index
    list.repaint()
  }

  private fun showMenu(point: Point) {
    val index = indexAt(point) ?: return
    list.selectedIndex = index
    val group = ActionManager.getInstance().getAction(MENU_GROUP) as? ActionGroup ?: return
    val menu = ActionManager.getInstance().createActionPopupMenu(MENU_PLACE, group)
    menu.setTargetComponent(list)
    menu.component.show(list, point.x, point.y)
  }

  /** The selected row, which the actions of [MENU_GROUP] act on. */
  internal val selectedRow: WorkspaceRow? get() = list.selectedValue

  /** How [row]'s folder would be deleted; whether it exists was read with the list, not on the EDT. */
  internal fun deletion(row: WorkspaceRow): FolderDeletion =
    FolderDeletion.of(row, row.repository in withWorktrees, row.exists)

  private inner class Renderer : ListCellRenderer<WorkspaceRow> {
    private val text = object : ColoredListCellRenderer<WorkspaceRow>() {
      override fun customizeCellRenderer(list: JList<out WorkspaceRow>, row: WorkspaceRow, index: Int, selected: Boolean, focus: Boolean) {
        icon = when {
          row.isIndented -> AllIcons.Vcs.Branch
          row.isMain && row.repository in withWorktrees -> AllIcons.Nodes.HomeFolder
          else -> AllIcons.Nodes.Folder
        }
        ipad = JBUI.insetsLeft(if (row.isIndented) INDENT else 0)
        append(row.name, if (row.isOpen) SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES else SimpleTextAttributes.REGULAR_ATTRIBUTES)
      }
    }

    // branch and location in their own components, so the gaps between them are JBUI gaps and not spaces in the text
    private val branchText = SimpleColoredComponent().apply { isOpaque = false; ipad = JBUI.emptyInsets() }
    private val locationText = SimpleColoredComponent().apply { isOpaque = false; ipad = JBUI.emptyInsets() }
    private val line = JPanel(HorizontalLayout(JBUI.scale(GAP))).apply {
      isOpaque = false
      add(branchText)
      add(locationText)
    }
    private val close = JBLabel(AllIcons.Actions.Close).apply { border = JBUI.Borders.emptyRight(4) }
    private val body = JPanel(BorderLayout()).apply { isOpaque = false }
    private val panel = JPanel(BorderLayout())

    override fun getListCellRendererComponent(
      list: JList<out WorkspaceRow>, row: WorkspaceRow, index: Int, selected: Boolean, focus: Boolean,
    ): Component {
      val content = text.getListCellRendererComponent(list, row, index, selected, focus)
      val hovered = index == ListHoverListener.getHoveredIndex(list)
      val background = if (hovered && !selected) JBUI.CurrentTheme.List.Hover.background(list.hasFocus()) else content.background
      text.isOpaque = false
      // on the focused selection the gray of secondary text is hard to read: it takes the selection foreground instead
      val gray = if (selected && list.hasFocus()) SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, list.selectionForeground)
      else SimpleTextAttributes.GRAYED_ATTRIBUTES
      branchText.clear()
      row.branch?.takeIf { it != row.name }?.let { branchText.append(it, gray) }
      branchText.isVisible = branchText.fragmentCount > 0
      locationText.clear()
      locationText.append(WorkspaceList.locationText(row.location), gray.derive(SimpleTextAttributes.STYLE_SMALLER, null, null, null))
      panel.removeAll()
      body.removeAll()
      body.add(content, BorderLayout.WEST)
      body.add(line, BorderLayout.CENTER)
      panel.add(body, BorderLayout.CENTER)
      if (WorkspaceList.showsClose(row, hovered, selected)) {
        close.icon = if (index == closeHovered) AllIcons.Actions.CloseHovered else AllIcons.Actions.Close
        panel.add(close, BorderLayout.EAST)
      }
      panel.background = background
      panel.toolTipText = listOfNotNull(row.path, row.branch).joinToString(" · ")
      return panel
    }
  }

  companion object {
    /** The list a row's action is invoked in. */
    internal val KEY: DataKey<ProjectsList> = DataKey.create("PhantomWorkspaces.ProjectsList")

    /** The list of the Projects and Files tool window's content, for Select In ([ProjectsSelectInTarget]). */
    internal val CONTENT_KEY: Key<ProjectsList> = Key.create("PhantomWorkspaces.ProjectsList")

    /** The row context menu's action group, registered in plugin.xml. */
    const val MENU_GROUP: String = "PhantomWorkspaces.ProjectsListPopup"
    private const val MENU_PLACE = "PhantomWorkspaces.ProjectsList"

    /**
     * The open projects ([open]: key, base path, name), the [recent] ones (path, name) and the other checkouts of the
     * repositories they belong to: the main checkout and every worktree git lists. Paths are real (a symbolic link
     * resolved), so a checkout reached two ways is one. Reads files: not on the EDT.
     */
    internal fun known(open: List<Triple<Any, String, String>>, recent: List<Pair<String, String>>): List<KnownProject> {
      val result = ArrayList<KnownProject>()
      val seen = HashSet<String>()
      fun add(path: String, name: String, key: Any?) {
        val real = real(path)
        if (!seen.add(real) && key == null) return
        val git = GitCheckouts.read(Path.of(real))
        result += KnownProject(real, name, git?.commonDir, git?.branch, git?.isMain == true, key, Files.isDirectory(Path.of(real)))
      }
      for ((key, path, name) in open) add(path, name, key)
      // a recent project or worktree whose folder is gone (deleted outside the IDE) is not listed
      for ((path, name) in recent) if (Files.isDirectory(Path.of(path))) add(path, name, null)
      for (repository in result.mapNotNull { it.repository }.distinct()) {
        val dir = Path.of(repository)
        GitCheckouts.mainRoot(dir)?.takeIf { Files.isDirectory(it) }?.let { add(it.toString(), it.fileName.toString(), null) }
        for (worktree in GitCheckouts.worktrees(dir)) if (Files.isDirectory(Path.of(worktree.root))) add(worktree.root, Path.of(worktree.root).fileName.toString(), null)
      }
      return result
    }

    /** [GitCheckouts.stamp] of each repository of [known]. Reads files: not on the EDT. */
    internal fun stamps(known: List<KnownProject>): Map<String, Long> =
      known.mapNotNull { it.repository }.distinct().associateWith { GitCheckouts.stamp(Path.of(it)) }

    /**
     * Whether the list read with [stamps] and shown as [rows] is out of date: a repository's stamp moved, or a row's folder
     * came or went. Reads files: not on the EDT.
     */
    internal fun changed(stamps: Map<String, Long>, rows: List<WorkspaceRow>): Boolean =
      stamps.any { (repository, stamp) -> GitCheckouts.stamp(Path.of(repository)) != stamp } ||
      rows.any { it.exists != Files.isDirectory(Path.of(it.path)) }

    private fun real(path: String): String = FileUtil.toSystemIndependentName(
      try {
        Path.of(path).toRealPath().toString()
      }
      catch (_: IOException) {
        path
      }
    )
  }
}
