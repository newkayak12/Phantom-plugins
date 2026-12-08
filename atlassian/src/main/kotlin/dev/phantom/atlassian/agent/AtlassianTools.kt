// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.agent

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.ui.MessageDialogBuilder
import dev.phantom.atlassian.AtlassianBundle
import dev.phantom.atlassian.AtlassianError
import dev.phantom.atlassian.AtlassianSettings
import dev.phantom.atlassian.AtlassianText
import dev.phantom.atlassian.ConfluenceClient
import dev.phantom.atlassian.JiraClient

/** One parameter of an [AtlassianTool]: its JSON schema [type] (string or integer) and what it is for. */
class AtlassianToolParam(val name: String, val type: String, val description: String)

/**
 * A tool an agent can call. [call] gets the arguments as strings, runs off the EDT and throws [AtlassianError] for an
 * answer the agent should see as the tool's error. A tool that is not [readOnly] asks the user in the IDE first.
 */
class AtlassianTool(
  val name: String,
  val description: String,
  val params: List<AtlassianToolParam>,
  val required: List<String>,
  val readOnly: Boolean,
  val call: (args: Map<String, String>) -> String,
)

/**
 * Jira and Confluence for agents; Phantom AI Integration serves these from its MCP server, this plugin knows nothing
 * of it. Every tool refuses until "Let agents read..." is on, and a change also needs "Let agents ask to change..."
 * and the user's yes in a dialog that names what changes.
 */
object AtlassianTools {
  /** Asks the user on the EDT and waits; tests replace it. */
  @Volatile var confirm: (title: String, text: String) -> Boolean = { title, text ->
    var yes = false
    ApplicationManager.getApplication().invokeAndWait({ yes = MessageDialogBuilder.yesNo(title, text).ask(project = null) }, ModalityState.any())
    yes
  }

  private val settings get() = AtlassianSettings.getInstance()

  /** The tools the settings allow now: none, the four that read, or all eight. Agents are not shown the others. */
  fun available(): List<AtlassianTool> = when {
    !settings.state.agentTools -> emptyList()
    settings.state.agentWrites -> all()
    else -> all().filter { it.readOnly }
  }

  fun all(): List<AtlassianTool> = jiraTools() + confluenceTools()

  private fun jiraTools(): List<AtlassianTool> = listOf(
    read("jira_search", "List Jira issues by JQL: one line per issue (key, status, type, assignee, summary). Without jql: the user's open issues.",
      listOf(p("jql", "JQL, e.g. project = APP AND status = \"In Progress\" ORDER BY updated DESC"), limit(JiraClient.DEFAULT_LIMIT, JiraClient.MAX_LIMIT))) { a ->
      val issues = settings.jira().search(a["jql"]?.takeIf { it.isNotBlank() } ?: JiraClient.DEFAULT_JQL, int(a, "limit") ?: JiraClient.DEFAULT_LIMIT)
      if (issues.isEmpty()) "No issues." else issues.joinToString("\n") { listOf(it.key, it.status, it.type.orEmpty(), it.assignee ?: "unassigned", it.summary).joinToString("\t") }
    },
    read("jira_get_issue", "One Jira issue: summary, status, description, every status change (when, who, from -> to) and the transitions its workflow allows now.",
      listOf(p("key", "Issue key, e.g. APP-123")), listOf("key")) { a ->
      val key = required(a, "key")
      val jira = settings.jira()
      val d = jira.issue(key)
      buildString {
        appendLine("${d.issue.key}  ${d.issue.summary}")
        appendLine("Status: ${d.issue.status}  Type: ${d.issue.type.orEmpty()}  Priority: ${d.issue.priority.orEmpty()}  Assignee: ${d.issue.assignee ?: "unassigned"}")
        if (d.description.isNotEmpty()) appendLine().appendLine(d.description)
        appendLine().appendLine("Status history:")
        if (d.statusHistory.isEmpty()) appendLine("  (no changes)")
        d.statusHistory.forEach { appendLine("  ${it.at}  ${it.author.orEmpty()}  ${it.from.orEmpty()} -> ${it.to.orEmpty()}") }
        appendLine("Transitions available:")
        jira.transitions(key).forEach { appendLine("  ${it.id}  ${it.name} -> ${it.to.orEmpty()}") }
      }.trimEnd()
    },
    write("jira_transition", "Move a Jira issue through its workflow. The user confirms in the IDE first.",
      listOf(p("key", "Issue key"), p("transition", "A transition of jira_get_issue: its id, its name or the status it leads to")), listOf("key", "transition")) { a ->
      val key = required(a, "key")
      val wanted = required(a, "transition")
      val jira = settings.jira()
      val all = jira.transitions(key)
      val t = all.firstOrNull { it.id == wanted } ?: all.firstOrNull { it.name.equals(wanted, true) } ?: all.firstOrNull { it.to.equals(wanted, true) }
        ?: throw AtlassianError("No transition \"$wanted\" for $key. Available: " + all.joinToString { "${it.name} -> ${it.to.orEmpty()}" })
      confirmed(AtlassianBundle.message("agent.confirm.transition", key, t.name, t.to.orEmpty()))
      jira.transition(key, t.id)
      "$key is now ${t.to ?: t.name}."
    },
  )

  private fun confluenceTools(): List<AtlassianTool> = listOf(
    read("confluence_search", "Find Confluence pages by words or by CQL: one line per page (id, space, title) and an excerpt.",
      listOf(p("query", "Words, or CQL such as space = DEV AND title ~ \"plan\""), limit(ConfluenceClient.DEFAULT_LIMIT, ConfluenceClient.MAX_LIMIT)), listOf("query")) { a ->
      val hits = settings.confluence().search(required(a, "query"), int(a, "limit") ?: ConfluenceClient.DEFAULT_LIMIT)
      if (hits.isEmpty()) "No pages." else hits.joinToString("\n") { "${it.id}\t${it.space.orEmpty()}\t${it.title}\n    ${it.excerpt.lineSequence().firstOrNull().orEmpty()}" }
    },
    read("confluence_get_page", "Read a Confluence page. format=text (default) gives plain text; format=storage gives the XHTML storage format, which confluence_update_page takes.",
      listOf(p("id", "Page id, as confluence_search gave it"), p("format", "text or storage")), listOf("id")) { a ->
      val page = settings.confluence().page(required(a, "id"))
      val body = if (a["format"] == "storage") page.storage else AtlassianText.fromHtml(page.storage)
      "${page.title}  (id ${page.id}, version ${page.version})\n${page.webUrl.orEmpty()}\n\n$body"
    },
    write("confluence_create_page", "Create a Confluence page. The user confirms in the IDE first.",
      listOf(p("space", "Space key, e.g. DEV"), p("title", "Page title"), p("body", "Body in storage format (XHTML: <p>, <h2>, <ul><li>, <table>...)"), p("parent_id", "Id of the page to put it under; omit for the space's top")),
      listOf("space", "title", "body")) { a ->
      val space = required(a, "space")
      val title = required(a, "title")
      confirmed(AtlassianBundle.message("agent.confirm.create", title, space))
      val page = settings.confluence().create(space, title, required(a, "body"), a["parent_id"])
      "Created page ${page.id}: ${page.webUrl.orEmpty()}"
    },
    write("confluence_update_page", "Replace the title and/or the whole body of a Confluence page. The user confirms in the IDE first.",
      listOf(p("id", "Page id"), p("title", "New title; omit to keep"), p("body", "New body in storage format; omit to keep")), listOf("id")) { a ->
      val id = required(a, "id")
      if (a["title"] == null && a["body"] == null) throw AtlassianError("Give a title or a body")
      val confluence = settings.confluence()
      confirmed(AtlassianBundle.message("agent.confirm.update", confluence.page(id).title))
      val page = confluence.update(id, a["title"], a["body"])
      "Updated page ${page.id} to version ${page.version}."
    },
    write("confluence_delete_page", "Delete a Confluence page (it goes to the space's trash). The user confirms in the IDE first.",
      listOf(p("id", "Page id")), listOf("id")) { a ->
      val id = required(a, "id")
      val confluence = settings.confluence()
      confirmed(AtlassianBundle.message("agent.confirm.delete", confluence.page(id).title))
      confluence.delete(id)
      "Deleted page $id."
    },
  )

  private fun read(name: String, description: String, params: List<AtlassianToolParam>, required: List<String> = emptyList(), call: (Map<String, String>) -> String) =
    AtlassianTool(name, description, params, required, readOnly = true) { args ->
      if (!settings.state.agentTools) throw AtlassianError(AtlassianBundle.message("agent.off"))
      call(args)
    }

  private fun write(name: String, description: String, params: List<AtlassianToolParam>, required: List<String>, call: (Map<String, String>) -> String) =
    AtlassianTool(name, description, params, required, readOnly = false) { args ->
      if (!settings.state.agentTools) throw AtlassianError(AtlassianBundle.message("agent.off"))
      if (!settings.state.agentWrites) throw AtlassianError(AtlassianBundle.message("agent.writes.off"))
      call(args)
    }

  private fun confirmed(text: String) {
    if (!confirm(AtlassianBundle.message("agent.confirm.title"), text)) throw AtlassianError(AtlassianBundle.message("agent.declined"))
  }

  private fun p(name: String, description: String) = AtlassianToolParam(name, "string", description)

  private fun limit(default: Int, max: Int) = AtlassianToolParam("limit", "integer", "How many to return (default $default, at most $max)")

  private fun required(args: Map<String, String>, name: String): String =
    args[name]?.takeIf { it.isNotBlank() } ?: throw AtlassianError("$name is required")

  private fun int(args: Map<String, String>, name: String): Int? = args[name]?.trim()?.toIntOrNull()
}
