// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces.core

import com.intellij.ide.SelectInContext
import com.intellij.ide.SelectInTarget
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.ex.WelcomeScreenProjectProvider

private const val WEIGHT = 15f

/** Select In | Projects and Files: shows the tool window with the row of the project the file is in selected. */
internal class ProjectsSelectInTarget : SelectInTarget, DumbAware {
  override fun toString(): String = PhantomWorkspacesBundle.message("toolwindow.projects.and.files")

  override fun getToolWindowId(): String = ProjectsToolWindow.ID

  override fun getWeight(): Float = WEIGHT

  override fun canSelect(context: SelectInContext): Boolean {
    val project = context.project
    return ProjectTabsService.getInstance().isEnabled && !WelcomeScreenProjectProvider.isWelcomeScreenProject(project) &&
           ToolWindowManager.getInstance(project).getToolWindow(ProjectsToolWindow.ID) != null
  }

  override fun selectIn(context: SelectInContext, requestFocus: Boolean) {
    val project = context.project
    val window = ToolWindowManager.getInstance(project).getToolWindow(ProjectsToolWindow.ID) ?: return
    window.activate({
      val list = window.contentManager.contents.firstNotNullOfOrNull { it.getUserData(ProjectsList.CONTENT_KEY) } ?: return@activate
      list.select(project)
      if (requestFocus) list.list.requestFocusInWindow()
    }, requestFocus)
  }
}
