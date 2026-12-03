// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.sidebar

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.ProjectManager
import com.intellij.util.concurrency.annotations.RequiresEdt
import dev.phantom.ai.core.AgentSession
import dev.phantom.ai.core.AgentStatus
import dev.phantom.ai.core.AiState
import dev.phantom.ai.core.SessionStore
import dev.phantom.ai.terminal.AgentTabsHost
import dev.phantom.ai.terminal.DetachedSessions
import dev.phantom.ai.terminal.Tmux

/**
 * Removes agent sessions from the sidebar for good: an open tab is closed (which ends its agent and tmux session), a
 * detached tmux session is killed, and the remembered entries are dropped from AiState so no "saved:" row comes back.
 */
object SessionRemoval {
  /** The agent is still busy (working, or blocked on a question); an exited, idle or remembered session is not. */
  fun isRunning(s: AgentSession): Boolean =
    !s.tabId.startsWith("saved:") && (s.status == AgentStatus.WORKING || (s.status == AgentStatus.WAITING && !s.idleWaiting))

  /** [closeTab] closes the tab of a tab id in whichever window shows it; false when no window has it. */
  @RequiresEdt
  fun remove(sessions: Collection<AgentSession>, closeTab: (String) -> Boolean = ::closeTabAnywhere) {
    val store = SessionStore.getInstance()
    val state = AiState.getInstance()
    for (s in sessions) {
      val provider = s.kind.name
      fun ours() = state.state.sessions.filter { it.worktree == s.worktree && it.provider == provider }
      val before = ours().toSet()
      val ids = mutableSetOf<String>()
      s.sessionId?.let(ids::add)
      if (!s.tabId.startsWith("saved:")) {
        store.get(s.tabId)?.sessionId?.let(ids::add)
        if (!closeTab(s.tabId)) {
          // detached: no tab owns the tmux session, so nothing else would end it
          store.get(s.tabId)?.tmuxSession?.let { tmux ->
            DetachedSessions.disown(tmux)
            ApplicationManager.getApplication().executeOnPooledThread { Tmux.sessions.kill(tmux) }
          }
          store.remove(s.tabId)
        }
      }
      // closing a hook-less tab binds its .jsonl and remembers it (AgentTerminalService.bindOnClose): that entry goes too
      val added = ours().filter { it !in before }
      state.state.sessions.removeAll { it in added || (it in before && it.sessionId in ids) }
    }
    state.changed()
  }

  private fun closeTabAnywhere(tabId: String): Boolean {
    val host = ProjectManager.getInstance().openProjects.filter { !it.isDisposed }
      .map { AgentTabsHost.getInstance(it) }.firstOrNull { it.get(tabId) != null } ?: return false
    host.close(tabId)
    return true
  }
}
