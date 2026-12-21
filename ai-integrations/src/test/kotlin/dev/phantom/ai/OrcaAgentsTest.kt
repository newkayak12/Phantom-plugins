// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import dev.phantom.ai.core.AgentKind
import dev.phantom.ai.core.AgentStatus
import dev.phantom.ai.sidebar.OrcaAgents
import dev.phantom.ai.sidebar.SessionRow
import dev.phantom.ai.sidebar.SidebarModel
import dev.phantom.ai.sidebar.Worktree
import dev.phantom.ai.sidebar.WorktreeSource
import junit.framework.TestCase

class OrcaAgentsTest : TestCase() {
  private fun terminal(handle: String, agent: String?, pane: String, host: String = "local"): String {
    val identity = agent?.let { ",\"agentIdentity\":\"$it\"" } ?: ""
    val (tab, leaf) = pane.split(':')
    return "{\"handle\":\"$handle\",\"worktreePath\":\"/w/app-feat\",\"tabId\":\"$tab\",\"leafId\":\"$leaf\"," +
      "\"title\":\"Fix $handle\",\"executionHostId\":\"$host\"$identity}"
  }

  private val terminals = "{\"ok\":true,\"result\":{\"terminals\":[" + listOf(
    terminal("term_a", "claude", "t1:l1"),
    terminal("term_b", "codex", "t2:l2"),
    terminal("term_shell", null, "t3:l3"),
    terminal("term_remote", "claude", "t4:l4", host = "ssh-box"),
  ).joinToString(",") + "]}}"

  private val agents = """{"ok":true,"result":{"agents":[
    {"kind":"terminal","agent":"claude","state":"blocked","paneKey":"t1:l1"},
    {"kind":"terminal","agent":"claude","state":"done","paneKey":"t9:l9"}
  ]}}"""

  fun testAgentTerminalsOfThisMachineBecomeSessionsWithOrcasState() {
    val s = OrcaAgents.parse(terminals, agents)
    assertEquals(listOf("orca:term_a", "orca:term_b"), s.map { it.tabId })
    assertEquals(listOf(AgentKind.CLAUDE, AgentKind.CODEX), s.map { it.kind })
    assertEquals(AgentStatus.WAITING, s[0].status)
    // not yet reported to Orca: launched, as a Phantom session before its first hook event
    assertNull(s[1].status)
    assertEquals("Fix term_a", s[0].userTitle)
    assertEquals("term_a", OrcaAgents.handle(s[0]))
    assertTrue(OrcaAgents.isOrca(s[0]))
  }

  fun testMissingAgentListStillListsTheTerminals() {
    assertEquals(2, OrcaAgents.parse(terminals, null).size)
    assertEquals(2, OrcaAgents.parse(terminals, "not json").size)
  }

  fun testOrcaSessionShowsUnderItsWorktreeWithItsState() {
    val source = WorktreeSource { listOf(Worktree("/r/app", "main", true), Worktree("/w/app-feat", "feat/x", false)) }
    val m = SidebarModel.build(listOf("/r/app"), source, OrcaAgents.parse(terminals, agents), emptyList(), { _, _ -> null }, { null }, 1)
    val feat = m.repos.single().worktrees.single { it.path == "/w/app-feat" }
    assertEquals(listOf("orca:term_a", "orca:term_b"), feat.sessions.map { it.session.tabId }.sorted())
    assertEquals(SessionRow.State.BLOCKED, feat.sessions.single { it.session.tabId == "orca:term_a" }.state)
  }
}
