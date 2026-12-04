// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.workspaces.core.ProjectsList
import dev.phantom.workspaces.core.ProjectsToolWindow
import dev.phantom.workspaces.core.WorkspaceList
import dev.phantom.workspaces.core.WorkspaceRow
import com.intellij.ide.ui.laf.darcula.DarculaLaf
import com.intellij.ui.IconManager
import com.intellij.ui.icons.CoreIconManager
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.util.ui.tree.TreeUtil
import java.awt.Container
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JComponent
import javax.swing.SwingUtilities
import javax.swing.UIManager
import javax.swing.tree.DefaultMutableTreeNode

/**
 * Paints the Projects and Files tool window's content offscreen to build/projects-and-files.png, so its look can be
 * compared with the Project view and Recent Projects, and checks the tree it painted.
 */
class ProjectsTreeSnapshotTest : BasePlatformTestCase() {
  private fun row(name: String, path: String, branch: String?, repository: String?, indented: Boolean, key: Any? = null) =
    WorkspaceRow(path, name, path.replace("/Users/me", "~"), branch, repository, indented, repository != null && !indented, key, key === project)

  private val rows by lazy {
    listOf(
      row("shop", "/Users/me/work/shop", "main", "/r/shop", false, key = project),
      row("login", "/Users/me/work/shop-wt/login", "feature/login", "/r/shop", true, key = "login"),
      row("payments", "/Users/me/work/shop-wt/payments", "fix/payments-rounding", "/r/shop", true),
      row("blog", "/Users/me/sites/blog", "main", "/r/blog", false),
      row("notes", "/Users/me/Documents/notes", null, null, false),
    )
  }

  fun testPaintsRepositoriesWithTheirWorktreesAsATree() {
    val list = ProjectsList(project, testRootDisposable)
    // the list's own reading of the open and recent projects finishes first, so it does not replace the rows below
    settle()
    list.showRows(rows)
    val root = list.tree.model.root as DefaultMutableTreeNode
    assertEquals(listOf("shop", "blog", "notes"), root.children().toList().map { ((it as DefaultMutableTreeNode).userObject as WorkspaceRow).name })
    assertEquals(2, root.getChildAt(0).childCount)
    assertEquals(5, list.tree.rowCount)
    assertEquals("shop", list.selectedRow?.name)

    // the open worktree "login" selected: its row shows its ×
    list.tree.setSelectionRow(1)
    val panel = ProjectsToolWindow.panel(list)
    // the IDE's look and feel, as in a running IDE; tests run with the JDK's
    val before = UIManager.getLookAndFeel()
    UIManager.setLookAndFeel(DarculaLaf())
    try {
      SwingUtilities.updateComponentTreeUI(panel)
      panel.setSize(360, 200)
      // lightweight peers, as a shown panel has: without them CellRendererPane does not lay out the row renderers
      panel.addNotify()
      layout(panel)
      // what the tree does when it is resized in the IDE (ProjectsList): rows laid out as wide as the view
      TreeUtil.invalidateCacheAndRepaint(list.tree.ui)
      layout(panel)
      // project avatars are deferred icons (RecentProjectIconHelper): painted once as placeholders, loaded, painted again
      paint(panel)
      settle()
      paint(panel)

    }
    finally {
      UIManager.setLookAndFeel(before)
    }
  }

  private fun paint(panel: JComponent) {
    val image = BufferedImage(panel.width * 2, panel.height * 2, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.scale(2.0, 2.0)
    // printAll, not paint: paint goes through the RepaintManager's double buffer, which an undisplayed panel lacks
    panel.printAll(g)
    g.dispose()
    val out = File("build/projects-and-files.png").absoluteFile
    out.parentFile.mkdirs()
    ImageIO.write(image, "png", out)
    assertTrue(out.length() > 0)
  }

  fun testCollapsedRepositoryStaysCollapsedWhenTheListIsReadAgain() {
    val list = ProjectsList(project, testRootDisposable)
    list.showRows(rows)
    list.tree.collapseRow(0)
    list.showRows(rows.dropLast(1))
    assertEquals(listOf("shop", "blog"), (0 until list.tree.rowCount).map { ((list.tree.getPathForRow(it).lastPathComponent as DefaultMutableTreeNode).userObject as WorkspaceRow).name })
  }

  fun testWorktreesAreChildrenOfTheRowAboveThem() {
    val groups = WorkspaceList.groups(rows)
    assertEquals(listOf("shop", "blog", "notes"), groups.map { it.first.name })
    assertEquals(listOf("login", "payments"), groups[0].second.map { it.name })
    assertEquals(rows, groups.flatMap { listOf(it.first) + it.second })
  }

  private companion object {
    // tests draw dummy icons; the IDE's icon manager, switched on before the test framework touches AllIcons, draws the
    // real ones
    init {
      IconManager.activate(CoreIconManager())
    }
  }

  private fun settle() = repeat(10) {
    Thread.sleep(100)
    PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
  }

  private fun layout(c: Container) {
    c.doLayout()
    for (child in c.components) if (child is Container) layout(child)
  }
}
