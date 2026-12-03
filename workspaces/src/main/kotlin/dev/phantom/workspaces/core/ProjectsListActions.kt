// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces.core

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project

/**
 * The actions of a row's context menu in the Projects and Files list (group [ProjectsList.MENU_GROUP] in plugin.xml, so
 * other plugins can add to it). Each acts on the selected row of the list it is invoked in ([ProjectsList.KEY]).
 */
internal abstract class ProjectsListAction : AnAction(), DumbAware {
  override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT

  protected fun AnActionEvent.list(): ProjectsList? = getData(ProjectsList.KEY)

  protected fun AnActionEvent.row(): WorkspaceRow? = list()?.selectedRow

  protected val service: ProjectTabsService get() = ProjectTabsService.getInstance()
}

/** An open project row: taken out of the project tabs into a window of its own. */
internal class ProjectsListDetachAction : ProjectsListAction() {
  override fun update(e: AnActionEvent) {
    val open = e.row()?.key as? Project
    e.presentation.isVisible = open != null
    e.presentation.isEnabled = open != null && service.canDetach(open)
  }

  override fun actionPerformed(e: AnActionEvent) {
    (e.row()?.key as? Project)?.let(service::detachProject)
  }
}

/** An open project row: shown side by side with the project of the window the list is in. */
internal class ProjectsListOpenSideBySideAction : ProjectsListAction() {
  override fun update(e: AnActionEvent) {
    val list = e.list()
    val open = e.row()?.key as? Project
    e.presentation.isVisible = open != null
    e.presentation.isEnabled = list != null && open != null && service.canOpenSideBySide(list.project, open)
  }

  override fun actionPerformed(e: AnActionEvent) {
    val list = e.list() ?: return
    (e.row()?.key as? Project)?.let { service.openSideBySide(list.project, it) }
  }
}

/** While projects are side by side: ends it, keeping the window whose list it is chosen in. */
internal class ProjectsListExitSideBySideAction : ProjectsListAction() {
  override fun update(e: AnActionEvent) {
    e.presentation.isEnabledAndVisible = e.row()?.isOpen == true && service.sideBySide().isNotEmpty()
  }

  override fun actionPerformed(e: AnActionEvent) {
    e.list()?.let { service.exitSideBySide(it.project) }
  }
}

/**
 * Deletes the row's folder ([deleteFolder], which asks first): a worktree through git, a folder gone from disk only from
 * the list, any other folder that is not open to the Trash. An open project other than a worktree is not offered. Uses
 * the Delete key's shortcut, so Delete in the list removes a worktree the same way.
 */
internal class ProjectsListDeleteAction : ProjectsListAction() {
  override fun update(e: AnActionEvent) {
    val list = e.list()
    val row = e.row()
    val kind = if (list != null && row != null) list.deletion(row) else null
    e.presentation.isVisible = kind != null && (!row!!.isOpen || kind == FolderDeletion.WORKTREE)
    e.presentation.isEnabled = kind != null && kind != FolderDeletion.NONE
    e.presentation.text = PhantomWorkspacesBundle.message(
      when (kind) {
        FolderDeletion.WORKTREE -> "list.delete.worktree"
        FolderDeletion.MISSING -> "list.delete.missing"
        else -> "list.delete.folder"
      }
    )
  }

  override fun actionPerformed(e: AnActionEvent) {
    val list = e.list() ?: return
    val row = list.selectedRow ?: return
    deleteFolder(list.project, row, list.deletion(row)) { list.reload() }
  }
}

/** A linked worktree: its folder renamed with git; an open one is closed, moved and opened again. */
internal class ProjectsListRenameWorktreeAction : ProjectsListAction() {
  override fun update(e: AnActionEvent) {
    val row = e.row()
    e.presentation.isEnabledAndVisible = row != null && row.isIndented && !row.isMain && row.repository != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    val list = e.list() ?: return
    val row = list.selectedRow ?: return
    WorktreeRename.rename(list.project, row.path) { list.reload() }
  }
}
