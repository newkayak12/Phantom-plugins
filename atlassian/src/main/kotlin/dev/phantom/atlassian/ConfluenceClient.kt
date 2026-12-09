// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.google.gson.JsonObject

/** A row of a page search. */
data class ConfluenceHit(val id: String, val title: String, val space: String?, val excerpt: String)

/** A page with its body in storage format (Confluence's XHTML) and the [version] an update must follow. */
data class ConfluencePage(val id: String, val title: String, val spaceId: String, val parentId: String?, val version: Int, val storage: String, val webUrl: String?)

/**
 * Confluence Cloud pages: REST v2 to read, create, update and delete, and v1 for CQL search, which v2 does not have.
 * Bodies are read and written in storage format, which is what round-trips without loss.
 */
class ConfluenceClient(private val transport: AtlassianTransport) {
  /** Pages matching [query]: CQL when it looks like CQL, else pages whose title or text contain the words. */
  fun search(query: String, limit: Int = DEFAULT_LIMIT): List<ConfluenceHit> {
    val path = "/wiki/rest/api/search?limit=${limit.coerceIn(1, MAX_LIMIT)}&cql=" + JiraClient.enc(cql(query))
    return AtlassianResponses.parse(transport.send("GET", path, null)).objects("results").mapNotNull { r ->
      val content = r.obj("content") ?: return@mapNotNull null
      ConfluenceHit(
        id = content.string("id").orEmpty(),
        title = content.string("title") ?: r.string("title").orEmpty(),
        space = r.obj("resultGlobalContainer")?.string("title"),
        excerpt = AtlassianText.fromHtml(r.string("excerpt").orEmpty()).replace(HIGHLIGHT, ""),
      )
    }
  }

  fun page(id: String): ConfluencePage =
    page(AtlassianResponses.parse(transport.send("GET", "/wiki/api/v2/pages/${JiraClient.enc(id)}?body-format=storage", null)))

  /** A new page in the space with key [spaceKey], under [parentId] or at the space's top. */
  fun create(spaceKey: String, title: String, storage: String, parentId: String? = null): ConfluencePage {
    val spaces = AtlassianResponses.parse(transport.send("GET", "/wiki/api/v2/spaces?keys=${JiraClient.enc(spaceKey)}", null)).objects("results")
    val spaceId = spaces.firstOrNull()?.string("id") ?: throw AtlassianError(AtlassianBundle.message("error.space", spaceKey))
    val body = JsonObject().apply {
      addProperty("spaceId", spaceId)
      addProperty("status", "current")
      addProperty("title", title)
      if (!parentId.isNullOrBlank()) addProperty("parentId", parentId)
      add("body", body(storage))
    }
    return page(AtlassianResponses.parse(transport.send("POST", "/wiki/api/v2/pages", body.toString())))
  }

  /** Replaces title and body of [id]. The page is read first: Confluence wants the number after its current version. */
  fun update(id: String, title: String?, storage: String?): ConfluencePage {
    val current = page(id)
    val body = JsonObject().apply {
      addProperty("id", id)
      addProperty("status", "current")
      addProperty("title", title ?: current.title)
      add("body", body(storage ?: current.storage))
      add("version", JsonObject().apply { addProperty("number", current.version + 1) })
    }
    return page(AtlassianResponses.parse(transport.send("PUT", "/wiki/api/v2/pages/${JiraClient.enc(id)}", body.toString())))
  }

  /** Moves the page to the space's trash, from where Confluence can restore it. */
  fun delete(id: String) {
    transport.send("DELETE", "/wiki/api/v2/pages/${JiraClient.enc(id)}", null)
  }

  private fun body(storage: String) = JsonObject().apply {
    addProperty("representation", "storage")
    addProperty("value", storage)
  }

  private fun page(json: JsonObject): ConfluencePage {
    val links = json.obj("_links")
    val web = links?.string("webui")?.let { (links.string("base") ?: "/wiki") + it }
    return ConfluencePage(
      id = json.string("id").orEmpty(),
      title = json.string("title").orEmpty(),
      spaceId = json.string("spaceId").orEmpty(),
      parentId = json.string("parentId"),
      version = json.obj("version")?.get("number")?.asInt ?: 1,
      storage = json.obj("body")?.obj("storage")?.string("value").orEmpty(),
      webUrl = web,
    )
  }

  companion object {
    const val DEFAULT_LIMIT = 25
    const val MAX_LIMIT = 50
    /** The search marks matches in the excerpt with these. */
    private val HIGHLIGHT = Regex("@@@(end)?hl@@@")
    private val CQL = Regex("""(?i)\b(space|title|text|type|label|creator|parent|ancestor|id|lastmodified|created)\s*(=|~|!=|>|<|\bin\b)""")

    /** Pure: [query] as it is when it already is CQL, else a search of pages for its words. */
    fun cql(query: String): String {
      val q = query.trim()
      if (CQL.containsMatchIn(q)) return q
      val quoted = q.replace("\\", "\\\\").replace("\"", "\\\"")
      return if (q.isEmpty()) "type = page ORDER BY lastmodified DESC" else "type = page AND (title ~ \"$quoted\" OR text ~ \"$quoted\")"
    }
  }
}
