// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.ai.core.AgentKind
import dev.phantom.ai.core.AgentSession
import dev.phantom.ai.core.AgentStatus
import dev.phantom.ai.core.AiState
import dev.phantom.ai.core.SessionStore
import dev.phantom.ai.sidebar.SessionRemoval
import dev.phantom.ai.sidebar.SidebarModel

class SessionRemovalInIdeTest : BasePlatformTestCase() {
  private val wt = "/tmp/session-removal-wt"

  override fun tearDown() {
    try {
      AiState.getInstance().state.sessions.removeAll { it.worktree == wt }
      SessionStore.getInstance().forWorktree(wt).forEach { SessionStore.getInstance().remove(it.tabId) }
    } finally {
      super.tearDown()
    }
  }

  fun testOnlyBusyLiveSessionsCountAsRunning() {
    val live = AgentSession("t1", wt, AgentKind.CLAUDE)
    assertTrue(SessionRemoval.isRunning(live.copy(status = AgentStatus.WORKING)))
    assertTrue(SessionRemoval.isRunning(live.copy(status = AgentStatus.WAITING)))
    assertFalse(SessionRemoval.isRunning(live.copy(status = AgentStatus.WAITING, idleWaiting = true)))
    assertFalse(SessionRemoval.isRunning(live.copy(status = AgentStatus.DONE)))
    assertFalse(SessionRemoval.isRunning(live))
    assertFalse(SessionRemoval.isRunning(live.copy(tabId = "saved:x", status = AgentStatus.WORKING)))
  }

  fun testSavedSessionIsForgotten() {
    val state = AiState.getInstance()
    state.rememberSession(wt, AgentKind.CLAUDE, "old", "hello")
    state.rememberSession(wt, AgentKind.CLAUDE, "keep", "other")
    val saved = SidebarModel.saved(state.sessionsOf(wt).first { it.sessionId == "old" })!!
    SessionRemoval.remove(listOf(saved)) { error("a saved row has no tab") }
    assertEquals(listOf("keep"), state.sessionsOf(wt).map { it.sessionId })
  }

  fun testLiveSessionClosesItsTabAndIsForgotten() {
    val state = AiState.getInstance()
    val store = SessionStore.getInstance()
    store.put(AgentSession("t2", wt, AgentKind.CLAUDE, sessionId = "live"))
    state.rememberSession(wt, AgentKind.CLAUDE, "live", null)
    val closed = mutableListOf<String>()
    SessionRemoval.remove(listOf(store.get("t2")!!)) { id ->
      closed += id
      // as the tab's disposer does: a hook-less tab binds a session file on close, then the live session goes
      state.rememberSession(wt, AgentKind.CLAUDE, "bound-on-close", null)
      store.remove(id)
      true
    }
    assertEquals(listOf("t2"), closed)
    assertNull(store.get("t2"))
    assertEmpty(state.sessionsOf(wt))
  }

  fun testDetachedSessionWithoutTabLeavesTheStore() {
    val store = SessionStore.getInstance()
    store.put(AgentSession("t3", wt, AgentKind.CODEX, detached = true))
    SessionRemoval.remove(listOf(store.get("t3")!!)) { false }
    assertNull(store.get("t3"))
  }
}
