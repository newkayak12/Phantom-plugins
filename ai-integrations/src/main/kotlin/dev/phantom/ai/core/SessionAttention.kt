// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.core

import com.intellij.ide.impl.ProjectUtil
import com.intellij.notification.Notification
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.WindowManager
import com.intellij.ui.AppIcon
import com.intellij.ui.SystemNotifications
import dev.phantom.ai.memo.MemoChoices
import dev.phantom.ai.sidebar.SessionRow
import dev.phantom.ai.terminal.AgentTabsHost
import dev.phantom.ai.terminal.AgentTerminalService
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/** Why a session asks for the user: it is blocked on an answer, or its turn is over. */
enum class Attention { NEEDS_YOU, FINISHED }

/**
 * Tells the user when an agent needs an answer or has finished while they look elsewhere: a balloon with Show, and, with
 * Phantom in the background, a system notification and the Dock or taskbar asking for attention. The session whose tab
 * is in front of the user is never announced. Registered in plugin.xml on SessionStore's topic, so it costs nothing
 * until sessions exist.
 */
class SessionAttention : SessionListener {
  override fun changed(tabId: String, session: AgentSession?) {
    if (session == null) {
      last.remove(tabId)
      shown.remove(tabId)?.expire()
      return
    }
    val after = MemoChoices.effectiveStatus(session)
    val before = last.put(tabId, after?.name.orEmpty())?.takeIf { it.isNotEmpty() }?.let(AgentStatus::valueOf)
    // the agent works again or the user opened the tab: what the balloon said is over
    if (after == AgentStatus.WORKING || !session.unread && after == AgentStatus.DONE) shown.remove(tabId)?.expire()
    val why = attention(before, after) ?: return
    if (!AiState.getInstance().state.attentionNotifications) return
    ApplicationManager.getApplication().invokeLater { announce(session, why) }
  }

  private fun announce(session: AgentSession, why: Attention) {
    val project = hostOf(session.tabId)
    if (project != null && watched(project, session.tabId)) return
    val title = PhantomAiBundle.message(if (why == Attention.NEEDS_YOU) "attention.needs.you" else "attention.finished", session.kind.displayName)
    val where = Path.of(session.worktree).fileName?.toString() ?: session.worktree
    val text = PhantomAiBundle.message("attention.where", where, SessionRow.title(session))
    bestEffort {
      val notification = NotificationGroupManager.getInstance().getNotificationGroup(AiNotify.GROUP)
        .createNotification(title, text, if (why == Attention.NEEDS_YOU) NotificationType.WARNING else NotificationType.INFORMATION)
      if (project != null) {
        notification.addAction(NotificationAction.createSimpleExpiring(PhantomAiBundle.message("attention.show")) {
          if (project.isDisposed) return@createSimpleExpiring
          ProjectUtil.focusProjectWindow(project, true)
          AgentTerminalService.getInstance(project).focus(session.tabId)
        })
      }
      shown.put(session.tabId, notification)?.expire()
      notification.notify(project)
      // both do nothing while a Phantom window is the active one
      SystemNotifications.getInstance().notify(AiNotify.GROUP, title, text)
      AppIcon.getInstance().requestAttention(project, false)
    }
  }

  /** The project window that shows the session's tab; null for a session no window shows (detached in tmux). */
  private fun hostOf(tabId: String): Project? = ProjectManager.getInstance().openProjects.firstOrNull {
    !it.isDisposed && it.getServiceIfCreated(AgentTabsHost::class.java)?.get(tabId) != null
  }

  /** The user looks at the tab: it is the selected one, its tool window shows and its window is the active one. */
  private fun watched(project: Project, tabId: String): Boolean =
    AgentTabsHost.getInstance(project).selected()?.id == tabId &&
      ToolWindowManager.getInstance(project).getToolWindow(AgentTerminalService.TOOL_WINDOW_ID)?.isVisible == true &&
      WindowManager.getInstance().getFrame(project)?.isActive == true

  companion object {
    /** Last status seen per tab ("" = none yet), so only a change is announced. */
    private val last = ConcurrentHashMap<String, String>()
    private val shown = ConcurrentHashMap<String, Notification>()

    /**
     * Pure: a session that starts waiting needs the user; one that stops after working or waiting has finished. A status
     * that did not change, and the first one seen of a session (restored or reattached), announce nothing.
     */
    fun attention(before: AgentStatus?, after: AgentStatus?): Attention? = when {
      before == after -> null
      after == AgentStatus.WAITING -> Attention.NEEDS_YOU
      after == AgentStatus.DONE && before != null -> Attention.FINISHED
      else -> null
    }
  }
}
