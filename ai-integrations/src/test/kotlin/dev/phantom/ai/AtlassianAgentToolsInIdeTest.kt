// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import com.google.gson.JsonObject
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.ai.atlassian.AtlassianAgentTools
import dev.phantom.ai.mcp.AgentTools
import dev.phantom.ai.mcp.McpToolError
import dev.phantom.atlassian.AtlassianError
import dev.phantom.atlassian.AtlassianSettings
import dev.phantom.atlassian.AtlassianTransport

/** The Jira and Confluence tools of the optional phantom.ai.atlassian module: only what Support for Atlassian's settings allow. */
class AtlassianAgentToolsInIdeTest : BasePlatformTestCase() {
  private val settings get() = AtlassianSettings.getInstance()

  override fun tearDown() {
    try {
      settings.replaceTransport(null)
      settings.state.agentTools = false
      settings.state.agentWrites = false
    } finally {
      super.tearDown()
    }
  }

  fun testAgentsSeeOnlyWhatTheSettingsAllow() {
    assertEmpty(AtlassianAgentTools().tools())
    settings.state.agentTools = true
    assertEquals(listOf("jira_search", "jira_get_issue", "confluence_search", "confluence_get_page"), AtlassianAgentTools().tools().map { it.name })
    assertTrue(AtlassianAgentTools().tools().all { it.readOnly })
    settings.state.agentWrites = true
    assertEquals(8, AtlassianAgentTools().tools().size)
  }

  fun testTheModuleIsLoadedAndServesTheTools() {
    settings.state.agentTools = true
    assertTrue(AgentTools.all().any { it.name == "jira_search" })
  }

  fun testAnAtlassianErrorIsTheToolsError() {
    settings.state.agentTools = true
    settings.replaceTransport(AtlassianTransport { _, _, _ -> throw AtlassianError("HTTP 401: the e-mail or API token was not accepted", 401) })
    val search = AtlassianAgentTools().tools().first { it.name == "jira_search" }
    assertEquals("string", search.properties.getAsJsonObject("jql").get("type").asString)
    try {
      search.call(null, JsonObject())
      fail("expected a tool error")
    } catch (e: McpToolError) {
      assertTrue(e.message, e.message!!.startsWith("HTTP 401"))
    }
  }
}
