// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces.core

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.util.concurrency.annotations.RequiresEdt
import java.nio.file.Path

/**
 * The worktree operations of the Projects and Files list and of Phantom AI Integration's worktree tree (which depends on
 * this plugin), so both open, delete and rename a worktree the same way. Git runs in a background task with a progress
 * indicator; failures are balloons, not modal dialogs.
 */
object WorktreeActions {
  const val NOTIFICATION_GROUP: String = "Phantom Workspaces"

  private const val CLOSE_WAIT_MS = 30_000L
  private const val CLOSE_POLL_MS = 100L

  /** Runs a [Runnable] in a background task titled [title], with the progress in the status bar. */
  fun inBackground(project: Project?, title: String): (Runnable) -> Unit = { work ->
    ProgressManager.getInstance().run(object : Task.Backgroundable(project?.takeUnless { it.isDisposed }, title, false) {
      override fun run(indicator: ProgressIndicator) {
        indicator.isIndeterminate = true
        work.run()
      }
    })
  }

  /** A balloon saying why [title] failed; no modal dialog. */
  fun notifyError(project: Project?, title: String, message: String) {
    NotificationGroupManager.getInstance().getNotificationGroup(NOTIFICATION_GROUP)
      .createNotification(title, message, NotificationType.ERROR)
      .notify(project?.takeUnless { it.isDisposed })
  }

  /**
   * Switches to the project open at [path], else opens it as a tab of the window through [ProjectTabsService.open]
   * (asynchronous, so the EDT is not blocked, and in the window's place, so it does not move to another screen).
   */
  @RequiresEdt
  fun open(path: String, from: Project?) {
    val service = ProjectTabsService.getInstance()
    if (!service.switchTo(path)) service.open(Path.of(path), from)
  }

  /**
   * Closes the project open at [path], if any, the way its tab's × does. Returns that project, whose closing may finish
   * later (the last project hands its frame to Home); [waitClosed] waits for it off the EDT.
   */
  @RequiresEdt
  fun closeOpen(path: String): Project? {
    val open = WorktreeRename.openProjectIn(path) ?: return null
    ProjectTabsService.getInstance().close(open)
    return open
  }

  /** Waits off the EDT until [project] is closed; false when it is still open (closing was cancelled). */
  fun waitClosed(project: Project?): Boolean {
    if (project == null) return true
    val until = System.currentTimeMillis() + CLOSE_WAIT_MS
    while (!project.isDisposed && System.currentTimeMillis() < until) Thread.sleep(CLOSE_POLL_MS)
    return project.isDisposed
  }

  /**
   * Deletes the worktree at [path] after one confirmation (skipped when [confirm] is false): `git worktree remove`
   * without --force, so git keeps one with changes and says why; its branch stays. A worktree open as a project is closed
   * first. [done] runs on the EDT once it is gone.
   */
  @RequiresEdt
  fun delete(
    project: Project?,
    path: String,
    confirm: Boolean = true,
    background: (Runnable) -> Unit = inBackground(project, PhantomWorkspacesBundle.message("worktree.delete.progress")),
    done: () -> Unit = {},
  ) {
    val title = PhantomWorkspacesBundle.message("worktree.delete.title")
    val name = Path.of(path).fileName?.toString() ?: path
    if (confirm) {
      val message = PhantomWorkspacesBundle.message("worktree.delete.confirm", name, path)
      if (Messages.showOkCancelDialog(project, message, title, PhantomWorkspacesBundle.message("worktree.delete"),
          Messages.getCancelButton(), Messages.getWarningIcon()) != Messages.OK) return
    }
    val open = closeOpen(path)
    val owner = project?.takeUnless { it === open }
    background(Runnable {
      val checkout = if (waitClosed(open)) GitCheckouts.read(Path.of(path)) else null
      val error = when {
        open != null && !open.isDisposed -> PhantomWorkspacesBundle.message("worktree.close.cancelled", name)
        checkout == null || checkout.isMain -> PhantomWorkspacesBundle.message("worktree.rename.not.worktree")
        else -> removeWorktree(checkout.commonDir, path)
      }
      ApplicationManager.getApplication().invokeLater {
        if (error != null) notifyError(owner, title, error) else done()
      }
    })
  }
}
