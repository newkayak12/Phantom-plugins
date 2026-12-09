// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.net.URLEncoder

/** A row of an issue list. */
data class JiraIssue(
  val key: String,
  val summary: String,
  val status: String,
  val type: String?,
  val priority: String?,
  val assignee: String?,
  val updated: String?,
)

/** One change of an issue's status, oldest first in [JiraIssueDetail.statusHistory]. */
data class JiraStatusChange(val at: String, val author: String?, val from: String?, val to: String?)

/** A transition the issue's workflow allows now: [name] is the action ("Start progress"), [to] the status it leads to. */
data class JiraTransition(val id: String, val name: String, val to: String?)

data class JiraIssueDetail(val issue: JiraIssue, val description: String, val statusHistory: List<JiraStatusChange>)

/** A project of the site, for the project dropdown. */
data class JiraProject(val id: String, val key: String, val name: String)

/** A comment with its body as Jira renders it (HTML). */
data class JiraComment(val author: String?, val created: String, val html: String)

/** An issue as the issue tab shows it: Jira's rendered description, the fields beside it, comments and status history. */
data class JiraRenderedIssue(
  val issue: JiraIssue,
  val reporter: String?,
  val labels: List<String>,
  val created: String?,
  val descriptionHtml: String,
  val comments: List<JiraComment>,
  val statusHistory: List<JiraStatusChange>,
)

/** Jira Cloud REST v3: issues by JQL, one issue with the history of its status, and its workflow transitions. */
class JiraClient(private val transport: AtlassianTransport) {
  /** Issues matching [jql], at most [limit]; uses the `search/jql` resource (the older `search` was removed from Cloud). */
  fun search(jql: String, limit: Int = DEFAULT_LIMIT): List<JiraIssue> {
    val body = JsonObject().apply {
      addProperty("jql", jql)
      addProperty("maxResults", limit.coerceIn(1, MAX_LIMIT))
      add("fields", JsonArray().apply { LIST_FIELDS.forEach(::add) })
    }
    val json = AtlassianResponses.parse(transport.send("POST", "/rest/api/3/search/jql", body.toString()))
    return json.objects("issues").map(::issue)
  }

  /** [key] with its description as plain text and every status change from its changelog. */
  fun issue(key: String): JiraIssueDetail {
    val fields = (LIST_FIELDS + "description").joinToString(",")
    val json = AtlassianResponses.parse(transport.send("GET", "/rest/api/3/issue/${enc(key)}?fields=$fields&expand=changelog", null))
    return JiraIssueDetail(issue(json), AtlassianText.fromAdf(json.obj("fields")?.get("description")), history(json))
  }

  private fun history(json: JsonObject): List<JiraStatusChange> = json.obj("changelog")?.objects("histories").orEmpty().flatMap { h ->
    h.objects("items").filter { it.string("field") == "status" }.map {
      JiraStatusChange(h.string("created").orEmpty(), h.obj("author")?.string("displayName"), it.string("fromString"), it.string("toString"))
    }
  }.sortedBy { it.at }

  /** The projects the account can browse, by name. */
  fun projects(): List<JiraProject> {
    val all = ArrayList<JiraProject>()
    var start = 0
    while (start < MAX_PROJECTS) {
      val json = AtlassianResponses.parse(transport.send("GET", "/rest/api/3/project/search?orderBy=name&maxResults=$PAGE&startAt=$start", null))
      val values = json.objects("values")
      values.mapTo(all) { JiraProject(it.string("id").orEmpty(), it.string("key").orEmpty(), it.string("name").orEmpty()) }
      if (values.isEmpty() || json.get("isLast")?.asBoolean != false) break
      start += values.size
    }
    return all
  }

  /** [key] as Jira renders it: description and comments as HTML (`renderedFields`, `renderedBody`), oldest comment first. */
  fun rendered(key: String): JiraRenderedIssue {
    val fields = (LIST_FIELDS + listOf("reporter", "labels", "created", "description")).joinToString(",")
    val json = AtlassianResponses.parse(transport.send("GET", "/rest/api/3/issue/${enc(key)}?fields=$fields&expand=renderedFields,changelog", null))
    val f = json.obj("fields") ?: JsonObject()
    val comments = AtlassianResponses.parse(transport.send("GET", "/rest/api/3/issue/${enc(key)}/comment?orderBy=created&maxResults=$PAGE&expand=renderedBody", null))
      .objects("comments").map { JiraComment(it.obj("author")?.string("displayName"), it.string("created").orEmpty(), it.string("renderedBody").orEmpty()) }
    return JiraRenderedIssue(
      issue = issue(json),
      reporter = f.obj("reporter")?.string("displayName"),
      labels = f.array("labels").mapNotNull { it.takeIf { l -> l.isJsonPrimitive }?.asString },
      created = f.string("created"),
      descriptionHtml = json.obj("renderedFields")?.string("description").orEmpty(),
      comments = comments,
      statusHistory = history(json),
    )
  }

  /** Adds [text] as a comment, one paragraph per line (Jira Cloud takes comment bodies in ADF). */
  fun addComment(key: String, text: String) {
    val paragraphs = JsonArray()
    text.trim().lines().forEach { line ->
      paragraphs.add(JsonObject().apply {
        addProperty("type", "paragraph")
        add("content", JsonArray().apply {
          if (line.isNotEmpty()) add(JsonObject().apply { addProperty("type", "text"); addProperty("text", line) })
        })
      })
    }
    val body = JsonObject().apply {
      add("body", JsonObject().apply { addProperty("type", "doc"); addProperty("version", 1); add("content", paragraphs) })
    }
    transport.send("POST", "/rest/api/3/issue/${enc(key)}/comment", body.toString())
  }

  fun transitions(key: String): List<JiraTransition> =
    AtlassianResponses.parse(transport.send("GET", "/rest/api/3/issue/${enc(key)}/transitions", null)).objects("transitions").map {
      JiraTransition(it.string("id").orEmpty(), it.string("name").orEmpty(), it.obj("to")?.string("name"))
    }

  /** Applies the transition [transitionId] of [transitions]; Jira answers nothing on success. */
  fun transition(key: String, transitionId: String) {
    val body = JsonObject().apply { add("transition", JsonObject().apply { addProperty("id", transitionId) }) }
    transport.send("POST", "/rest/api/3/issue/${enc(key)}/transitions", body.toString())
  }

  private fun issue(json: JsonObject): JiraIssue {
    val f = json.obj("fields") ?: JsonObject()
    return JiraIssue(
      key = json.string("key").orEmpty(),
      summary = f.string("summary").orEmpty(),
      status = f.obj("status")?.string("name").orEmpty(),
      type = f.obj("issuetype")?.string("name"),
      priority = f.obj("priority")?.string("name"),
      assignee = f.obj("assignee")?.string("displayName"),
      updated = f.string("updated"),
    )
  }

  companion object {
    const val DEFAULT_LIMIT = 50
    const val MAX_LIMIT = 100
    private const val PAGE = 100
    private const val MAX_PROJECTS = 2000
    const val DEFAULT_JQL = "assignee = currentUser() AND resolution = Unresolved ORDER BY updated DESC"
    private val LIST_FIELDS = listOf("summary", "status", "issuetype", "priority", "assignee", "updated")

    /**
     * Pure: the JQL the issue list runs for a project key (or every project when blank) and a quick [filter]:
     * `mine`, `open`, `recent` or `all`.
     */
    fun jql(projectKey: String?, filter: String): String {
      val parts = ArrayList<String>()
      projectKey?.takeIf { it.isNotBlank() }?.let { parts += "project = \"${it.replace("\"", "")}\"" }
      when (filter) {
        "mine" -> { parts += "assignee = currentUser()"; parts += "resolution = Unresolved" }
        "open" -> parts += "resolution = Unresolved"
        "recent" -> parts += "updated >= -14d"
      }
      return (parts.joinToString(" AND ") + " ORDER BY updated DESC").trim()
    }

    internal fun enc(text: String): String = URLEncoder.encode(text, Charsets.UTF_8).replace("+", "%20")
  }
}
