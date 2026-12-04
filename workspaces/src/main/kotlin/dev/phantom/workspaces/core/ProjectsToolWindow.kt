// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces.core

import com.intellij.icons.AllIcons
import com.intellij.ide.CommonActionsManager
import com.intellij.ide.DefaultTreeExpander
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.CustomizedDataContext
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.ex.ToolWindowManagerListener
import com.intellij.openapi.wm.ex.WelcomeScreenProjectProvider
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.components.JBPanel
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER

/** The Projects and Files tool window: the open and recent projects by repository ([ProjectsList]), beside Project. */
class ProjectsToolWindowFactory : ToolWindowFactory, DumbAware {
  // Home has the same list as its Project view pane
  override suspend fun isApplicableAsync(project: Project): Boolean =
    ProjectTabsService.getInstance().isEnabled && !WelcomeScreenProjectProvider.isWelcomeScreenProject(project)

  override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
    val list = ProjectsList(project, toolWindow.disposable)
    val panel = ProjectsToolWindow.panel(list)
    val content = toolWindow.contentManager.factory.createContent(panel, null, false)
    content.preferredFocusableComponent = list.searchField.textEditor
    content.putUserData(ProjectsList.CONTENT_KEY, list)
    toolWindow.contentManager.addContent(content)
    toolWindow.setTitleActions(ProjectsToolWindow.titleActions(list))
    // the number of open projects beside the title; the list read again whenever the tool window is shown, so folders
    // deleted outside the IDE drop out
    val service = ProjectTabsService.getInstance()
    fun count() {
      toolWindow.setTitle(service.openProjects().size.toString())
    }
    count()
    service.addListener(toolWindow.disposable) { count() }
    project.messageBus.connect(toolWindow.disposable).subscribe(ToolWindowManagerListener.TOPIC, object : ToolWindowManagerListener {
      override fun toolWindowShown(shown: ToolWindow) {
        if (shown === toolWindow) list.reload()
      }
    })
  }
}

internal object ProjectsToolWindow {
  const val ID: String = "Projects and Files"

  // Git's own New Worktree action (git4idea), shown when the Git plugin is there
  private const val NEW_WORKTREE_ACTION = "Git.CreateNewWorkingTree"

  /** The tool window's content: [list]'s search field above its tree. */
  fun panel(list: ProjectsList): JBPanel<*> = JBPanel<JBPanel<*>>(BorderLayout()).apply {
    border = JBUI.Borders.empty()
    add(JBPanel<JBPanel<*>>(BorderLayout()).apply {
      border = JBUI.Borders.empty(4, 8)
      add(list.searchField, BorderLayout.CENTER)
    }, BorderLayout.NORTH)
    add(ScrollPaneFactory.createScrollPane(list.tree, true).apply { horizontalScrollBarPolicy = HORIZONTAL_SCROLLBAR_NEVER }, BorderLayout.CENTER)
  }

  /** The buttons in the tool window's title, as the Project view has them: refresh, Git's new worktree, collapse all. */
  fun titleActions(list: ProjectsList) = listOfNotNull(
    object : DumbAwareAction(PhantomWorkspacesBundle.message("projects.refresh"), null, AllIcons.Actions.Refresh) {
      override fun getActionUpdateThread() = ActionUpdateThread.EDT

      override fun actionPerformed(e: AnActionEvent) = list.reload()
    },
    ActionManager.getInstance().getAction(NEW_WORKTREE_ACTION)?.let { NewWorktreeAction(it, list) },
    CommonActionsManager.getInstance().createCollapseAllAction(DefaultTreeExpander(list.tree), list.tree),
  )

  /**
   * Git's New Worktree for the repository of the selected row. GitCreateWorkingTreeAction takes the repository of the
   * event's project, which is the window's project in the title bar, so the action runs with the project of an open
   * checkout of the selected repository ([ProjectsList.worktreeTarget]) put into its data context.
   */
  private class NewWorktreeAction(private val git: AnAction, private val list: ProjectsList) : DumbAwareAction() {
    init {
      copyFrom(git)
    }

    override fun getActionUpdateThread() = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
      // the tree's selection is read on the EDT; git's update itself runs in the background as it does on its own
      val target = e.updateSession.compute(this, "worktreeTarget", ActionUpdateThread.EDT) { list.worktreeTarget }
      if (target == null) {
        e.presentation.isEnabled = false
        return
      }
      git.update(e.forProject(target))
    }

    override fun actionPerformed(e: AnActionEvent) {
      val target = list.worktreeTarget ?: return
      git.actionPerformed(e.forProject(target))
    }

    private fun AnActionEvent.forProject(project: Project) =
      withDataContext(CustomizedDataContext.withSnapshot(dataContext) { it[CommonDataKeys.PROJECT] = project })
  }

  private val SHOWN = Key.create<Boolean>("phantom.workspaces.projectsToolWindowShown")

  /**
   * Shows the tool window once when a project window opens, so the open projects are in view without the tab strip; closed
   * after that, it stays closed until the project is opened again.
   */
  fun showOnce(project: Project) {
    if (!ProjectTabsService.getInstance().isEnabled || project.getUserData(SHOWN) == true) return
    if (WelcomeScreenProjectProvider.isWelcomeScreenProject(project)) return
    project.putUserData(SHOWN, true)
    ToolWindowManager.getInstance(project).invokeLater {
      if (!project.isDisposed) ToolWindowManager.getInstance(project).getToolWindow(ID)?.show()
    }
  }
}
