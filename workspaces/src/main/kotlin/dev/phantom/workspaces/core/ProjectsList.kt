// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces.core

import com.intellij.icons.AllIcons
import com.intellij.ide.RecentProjectsManager
import com.intellij.ide.RecentProjectsManagerBase
import com.intellij.openapi.Disposable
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
import com.intellij.ui.ColoredTreeCellRenderer
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.PopupHandler
import com.intellij.ui.SearchTextField
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.TreeSpeedSearch
import com.intellij.ui.components.JBLabel
import com.intellij.ui.hover.TreeHoverListener
import com.intellij.ui.render.RenderingHelper
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.SystemProperties
import com.intellij.util.concurrency.annotations.RequiresEdt
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.tree.TreeUtil
import org.jetbrains.annotations.TestOnly
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.Point
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import javax.swing.JPanel
import javax.swing.JTree
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.TreeExpansionEvent
import javax.swing.event.TreeExpansionListener
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreeCellRenderer
import javax.swing.tree.TreePath
import javax.swing.tree.TreeSelectionModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CLOSE_WIDTH = 24

private fun rowOf(path: TreePath?): WorkspaceRow? = (path?.lastPathComponent as? DefaultMutableTreeNode)?.userObject as? WorkspaceRow

// the size of the project avatars in the Project view's tree rows; Recent Projects of the Welcome screen uses 20 on two lines
private const val AVATAR_SIZE = 16

/**
 * The tree in the Projects and Files view of [project]'s frame: the open projects and the recent ones, each repository with
 * its worktrees as children ([WorkspaceList]), drawn like Recent Projects of the Welcome screen (project avatar, open ones
 * bold, branch and location gray). Double-click or Enter switches to an open project, or opens one as a tab of the window
 * (in Home's place when [project] is Home); the × of an open project, shown on hover, closes it; its context menu
 * ([MENU_GROUP]) detaches it, shows it side by side, renames or deletes it. [searchField] filters by name, location and
 * branch; typing in the tree is its speed search. Reloaded when projects open, close, are reordered or switch branch
 * ([ProjectTabsService]), when the recent projects change and when the IDE comes back to front.
 */
class ProjectsList(internal val project: Project, parent: Disposable) {
  val searchField: SearchTextField = SearchTextField(false)
  private val root = DefaultMutableTreeNode()
  private val model = DefaultTreeModel(root)
  val tree: Tree = object : Tree(model), UiDataProvider {
    override fun uiDataSnapshot(sink: DataSink) {
      sink[KEY] = this@ProjectsList
    }

    // as wide as the view, so the × of a row sits at its right edge like the remove button of Recent Projects
    override fun getScrollableTracksViewportWidth(): Boolean = true
  }

  private var shown: List<WorkspaceRow> = emptyList()

  // repositories the user collapsed; the others are expanded whenever the tree is rebuilt
  private val collapsed = HashSet<String>()
  private var rebuilding = false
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
    tree.isRootVisible = false
    tree.showsRootHandles = true
    // a double-click opens a repository's project instead of folding it; the arrow still folds it
    tree.toggleClickCount = 0
    // the rows are as wide as the view (Renderer); the selection stays inside it
    tree.putClientProperty(RenderingHelper.SHRINK_LONG_SELECTION, true)
    tree.selectionModel.selectionMode = TreeSelectionModel.SINGLE_TREE_SELECTION
    tree.cellRenderer = Renderer()
    tree.emptyText.text = PhantomWorkspacesBundle.message("projects.list.empty")
    tree.emptyText.appendLine(PhantomWorkspacesBundle.message("projects.list.empty.open"), SimpleTextAttributes.LINK_PLAIN_ATTRIBUTES) {
      ActionManager.getInstance().getAction(OPEN_ACTION)?.let { ActionManager.getInstance().tryToExecute(it, null, tree, MENU_PLACE, true) }
    }
    searchField.addDocumentListener(object : DocumentAdapter() {
      override fun textChanged(e: DocumentEvent) = show()
    })
    tree.addTreeExpansionListener(object : TreeExpansionListener {
      override fun treeExpanded(event: TreeExpansionEvent) {
        if (!rebuilding) rowOf(event.path)?.let { collapsed -= it.path }
      }

      override fun treeCollapsed(event: TreeExpansionEvent) {
        if (!rebuilding) rowOf(event.path)?.let { collapsed += it.path }
      }
    })
    TreeHoverListener.DEFAULT.addTo(tree)
    TreeSpeedSearch.installOn(tree, false) { rowOf(it)?.name ?: "" }
    PopupHandler.installPopupMenu(tree, MENU_GROUP, MENU_PLACE)
    object : DoubleClickListener() {
      override fun onDoubleClick(e: MouseEvent): Boolean {
        if (TreeUtil.isLocationInExpandControl(tree, e.x, e.y)) return false
        val index = rowAt(e.point) ?: return false
        if (isOnClose(e.point)) return false
        activate(rowOf(tree.getPathForRow(index)) ?: return false)
        return true
      }
    }.installOn(tree)
    tree.addMouseListener(object : MouseAdapter() {
      // a right-click selects the row first, as in the Project view, so the menu acts on the row under the mouse
      override fun mousePressed(e: MouseEvent) {
        if (SwingUtilities.isRightMouseButton(e)) rowAt(e.point)?.let { if (!tree.isRowSelected(it)) tree.setSelectionRow(it) }
      }

      override fun mouseReleased(e: MouseEvent) {
        val index = rowAt(e.point) ?: return
        val row = rowOf(tree.getPathForRow(index)) ?: return
        val closing = SwingUtilities.isMiddleMouseButton(e) || SwingUtilities.isLeftMouseButton(e) && isOnClose(e.point)
        if (row.isOpen && closing) {
          service.close(row.key as Project)
          e.consume()
        }
      }

      override fun mouseExited(e: MouseEvent) = hoverClose(-1)
    })
    // the × of an open project shows on the row under the mouse and the selected one, as on editor tabs, and turns into
    // its hovered form under the mouse
    tree.addMouseMotionListener(object : MouseMotionAdapter() {
      override fun mouseMoved(e: MouseEvent) = hoverClose(rowAt(e.point)?.takeIf { isOnClose(e.point) } ?: -1)
    })
    tree.addKeyListener(object : KeyAdapter() {
      override fun keyPressed(e: KeyEvent) {
        if (e.keyCode == KeyEvent.VK_ENTER && e.modifiersEx == 0) {
          selectedRow?.let(::activate)
          e.consume()
        }
      }
    })
    // rows are laid out as wide as the view (Renderer); a wider view lays them out again
    tree.addComponentListener(object : ComponentAdapter() {
      override fun componentResized(e: ComponentEvent) = TreeUtil.invalidateCacheAndRepaint(tree.ui)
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

  /** Shows [known] as if read from disk, for tests that need the tree without real checkouts. */
  @TestOnly
  internal fun showRows(known: List<WorkspaceRow>) {
    rows = known
    show()
  }

  /** The rows shown now, filtered by the search, in tree order. */
  val shownRows: List<WorkspaceRow> get() = shown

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
    if (shown.none { it.key === key }) searchField.text = ""
    selectPath(shown.firstOrNull { it.key === key }?.path ?: return)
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
    val filtered = WorkspaceList.filtered(rows, searchField.text)
    val selected = selectedRow?.path
    if (filtered != shown) {
      shown = filtered
      rebuilding = true
      try {
        root.removeAllChildren()
        for ((parent, children) in WorkspaceList.groups(filtered)) {
          root.add(DefaultMutableTreeNode(parent).apply { for (child in children) add(DefaultMutableTreeNode(child, false)) })
        }
        model.reload()
        // a search shows every match, folded repositories included
        val searching = searchField.text.isNotBlank()
        for (node in root.children()) {
          val path = TreePath((node as DefaultMutableTreeNode).path)
          if (searching || (node.userObject as WorkspaceRow).path !in collapsed) tree.expandPath(path)
        }
      }
      finally {
        rebuilding = false
      }
    }
    val index = WorkspaceList.selectionAfterReload(shown, selected)
    if (index < 0) tree.clearSelection() else if (shown[index].path != selectedRow?.path) selectPath(shown[index].path)
  }

  private fun selectPath(path: String) {
    val node = TreeUtil.treeNodeTraverser(root).find { ((it as DefaultMutableTreeNode).userObject as? WorkspaceRow)?.path == path }
      as? DefaultMutableTreeNode ?: return
    val treePath = TreePath(node.path)
    tree.selectionPath = treePath
    tree.scrollPathToVisible(treePath)
  }

  private fun activate(row: WorkspaceRow) {
    val open = row.key as? Project
    when {
      open == null -> WorktreeActions.open(row.path, project)
      !row.isCurrent -> service.switchTo(open)
    }
  }

  /** The tree row at [point], over the whole width of the view like a list row; null below the last row. */
  private fun rowAt(point: Point): Int? = TreeUtil.getRowForLocation(tree, point.x, point.y).takeIf { it >= 0 }

  private fun isOnClose(point: Point): Boolean = point.x >= tree.visibleRect.let { it.x + it.width } - JBUI.scale(CLOSE_WIDTH)

  private fun hoverClose(index: Int) {
    if (index == closeHovered) return
    closeHovered = index
    tree.repaint()
  }

  /** The selected row, which the actions of [MENU_GROUP] act on. */
  internal val selectedRow: WorkspaceRow? get() = rowOf(tree.selectionPath)

  /** The project New Worktree acts in for the selected row ([WorkspaceList.worktreeTarget]); every row counts, not only shown ones. */
  internal val worktreeTarget: Project? get() = WorkspaceList.worktreeTarget(selectedRow, rows, project) as? Project

  /** How [row]'s folder would be deleted; whether it exists was read with the list, not on the EDT. */
  internal fun deletion(row: WorkspaceRow): FolderDeletion =
    FolderDeletion.of(row, row.repository in withWorktrees, row.exists)

  private inner class Renderer : TreeCellRenderer {
    private var focused = false
    private val text = object : ColoredTreeCellRenderer() {
      override fun customizeCellRenderer(tree: JTree, value: Any?, selected: Boolean, expanded: Boolean, leaf: Boolean, row: Int, focus: Boolean) {
        val item = (value as? DefaultMutableTreeNode)?.userObject as? WorkspaceRow ?: return
        // as Recent Projects (RecentProjectsManagerBase.getProjectIcon): the project's .idea/icon.svg or a colored letter
        icon = if (item.isIndented) AllIcons.Vcs.Branch
        else RecentProjectsManagerBase.getInstanceEx().getProjectIcon(item.path, item.exists, AVATAR_SIZE, item.name)
        append(item.name, if (item.isOpen) SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES else SimpleTextAttributes.REGULAR_ATTRIBUTES)
        // on the focused selection the gray of secondary text is hard to read: it takes the selection foreground instead
        val gray = if (selected && focused) SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, JBUI.CurrentTheme.Tree.foreground(true, true))
        else SimpleTextAttributes.GRAYED_ATTRIBUTES
        item.branch?.takeIf { it != item.name }?.let { append("  $it", gray) }
        append("  " + WorkspaceList.locationText(item.location), gray)
        toolTipText = listOfNotNull(item.path, item.branch).joinToString(" · ")
      }
    }
    private val close = JBLabel(AllIcons.Actions.Close).apply { border = JBUI.Borders.emptyRight(4) }
    private val panel = object : JPanel(BorderLayout()) {
      // as wide as the view, so the tree (DefaultTreeUI) shrinks it to the visible width and the × is at the right edge
      override fun getPreferredSize(): Dimension = super.getPreferredSize().apply { width = maxOf(width, tree.width) }
    }.apply { isOpaque = false }

    override fun getTreeCellRendererComponent(
      tree: JTree, value: Any?, selected: Boolean, expanded: Boolean, leaf: Boolean, row: Int, hasFocus: Boolean,
    ): Component {
      focused = tree.hasFocus()
      val content = text.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus)
      val item = (value as? DefaultMutableTreeNode)?.userObject as? WorkspaceRow ?: return content
      text.isOpaque = false
      panel.removeAll()
      panel.add(content, BorderLayout.CENTER)
      if (WorkspaceList.showsClose(item, row == TreeHoverListener.getHoveredRow(tree), selected)) {
        close.icon = if (row == closeHovered) AllIcons.Actions.CloseHovered else AllIcons.Actions.Close
        panel.add(close, BorderLayout.EAST)
      }
      panel.toolTipText = text.toolTipText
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

    // File | Open…, offered by the empty tree
    private const val OPEN_ACTION = "OpenFile"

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
