// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.atlassian.agent.AtlassianTools

/** Agents get nothing until allowed, and a change is made only with the second switch on and the user's yes. */
class AtlassianToolsInIdeTest : BasePlatformTestCase() {
  private val settings get() = AtlassianSettings.getInstance()
  private val asked = ArrayList<String>()
  private var answer = true
  private val savedConfirm = AtlassianTools.confirm
  private val transitions = """{"transitions":[{"id":"31","name":"Resolve","to":{"name":"Done"}}]}"""

  override fun setUp() {
    super.setUp()
    AtlassianTools.confirm = { _, text -> asked += text; answer }
  }

  override fun tearDown() {
    try {
      AtlassianTools.confirm = savedConfirm
      settings.replaceTransport(null)
      settings.state.agentTools = false
      settings.state.agentWrites = false
    } finally {
      super.tearDown()
    }
  }

  private fun call(name: String, vararg args: Pair<String, String>): String = AtlassianTools.all().single { it.name == name }.call(args.toMap())

  private fun fails(message: String, block: () -> Unit) {
    try {
      block()
      fail("expected: $message")
    } catch (e: AtlassianError) {
      assertTrue(e.message, e.message!!.contains(message))
    }
  }

  fun testNothingUntilAllowed() {
    val transport = FakeTransport()
    settings.replaceTransport(transport)
    fails("not allowed agents to use") { call("jira_search") }
    settings.state.agentTools = true
    fails("not allowed agents to change") { call("jira_transition", "key" to "APP-7", "transition" to "Done") }
    assertEmpty("no request was made", transport.calls)
  }

  fun testSearchWithoutJqlListsTheUsersOpenIssues() {
    val transport = FakeTransport("""{"issues":[{"key":"APP-7","fields":{"summary":"Login fails","status":{"name":"To Do"}}}]}""")
    settings.replaceTransport(transport)
    settings.state.agentTools = true
    assertEquals("APP-7\tTo Do\t\tunassigned\tLogin fails", call("jira_search"))
    assertTrue(transport.calls.single().third!!.contains("currentUser()"))
  }

  fun testTransitionByTargetStatusAsksFirst() {
    val transport = FakeTransport(transitions, "")
    settings.replaceTransport(transport)
    settings.state.agentTools = true
    settings.state.agentWrites = true
    assertEquals("APP-7 is now Done.", call("jira_transition", "key" to "APP-7", "transition" to "done"))
    assertEquals(listOf("Move APP-7 with \"Resolve\" to Done?"), asked)
    assertEquals("POST", transport.calls.last().first)
  }

  fun testADeclinedChangeIsNotMade() {
    val transport = FakeTransport("""{"id":"42","title":"Plan","version":{"number":3}}""")
    settings.replaceTransport(transport)
    settings.state.agentTools = true
    settings.state.agentWrites = true
    answer = false
    fails("declined") { call("confluence_delete_page", "id" to "42") }
    assertEquals("only the read for the title", listOf("GET"), transport.calls.map { it.first })
    assertEquals(listOf("Delete the Confluence page \"Plan\"? It goes to the space's trash."), asked)
  }
}
