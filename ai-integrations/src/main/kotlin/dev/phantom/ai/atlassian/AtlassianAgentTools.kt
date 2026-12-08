// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.atlassian

import com.google.gson.JsonObject
import dev.phantom.ai.mcp.AgentTool
import dev.phantom.ai.mcp.AgentTools
import dev.phantom.ai.mcp.McpToolError
import dev.phantom.atlassian.AtlassianError
import dev.phantom.atlassian.agent.AtlassianTools

/**
 * The Jira and Confluence tools of Support for Atlassian in Phantom's MCP server. That plugin knows nothing of this
 * one and decides itself what an agent may do (its settings, its confirmation dialogs); this adapter gives its tools a
 * JSON schema and turns its errors into tool errors.
 */
class AtlassianAgentTools : AgentTools {
  override fun tools(): List<AgentTool> = AtlassianTools.available().map { tool ->
    val properties = JsonObject().apply {
      for (param in tool.params) add(param.name, JsonObject().apply { addProperty("type", param.type); addProperty("description", param.description) })
    }
    AgentTool(tool.name, tool.description, properties, tool.required, tool.readOnly) { _, args ->
      val strings = args.entrySet().filter { it.value.isJsonPrimitive }.associate { it.key to it.value.asString }
      try {
        tool.call(strings)
      } catch (e: AtlassianError) {
        throw McpToolError(e.message ?: "Failed").apply { initCause(e) }
      }
    }
  }
}
