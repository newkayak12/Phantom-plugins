// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.google.gson.JsonObject

/** A row of a page search. */
data class ConfluenceHit(val id: String, val title: String, val space: String?, val excerpt: String)

/** A space of the site, with the page Confluence opens it on. */
data class ConfluenceSpace(val id: String, val key: String, val name: String, val homepageId: String? = null)

/**
 * An item of the content tree: a page, folder, whiteboard, database or smart link ([type] as Confluence names it). Its
 * children are asked for when it is expanded.
 */
data class ConfluenceNode(val id: String, val title: String, val type: String = PAGE) {
  val isPage: Boolean get() = type == PAGE

  companion object {
    const val PAGE = "page"
  }
}

/** A page with its body in storage format (Confluence's XHTML) and the [version] an update must follow. */
data class ConfluencePage(val id: String, val title: String, val spaceId: String, val parentId: String?, val version: Int, val storage: String, val webUrl: String?)

/**
 * Confluence Cloud pages: REST v2 to read, create, update and delete, and v1 for CQL search, which v2 does not have.
 * Bodies are read and written in storage format, which is what round-trips without loss.
 */
class ConfluenceClient(private val transport: AtlassianTransport) {
  /** Pages matching [query]: CQL when it looks like CQL, else pages whose title or text contain the words. */
  fun search(query: String, limit: Int = DEFAULT_LIMIT, spaceKey: String? = null): List<ConfluenceHit> {
    val path = "/wiki/rest/api/search?limit=${limit.coerceIn(1, MAX_LIMIT)}&cql=" + JiraClient.enc(cql(query, spaceKey))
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

  /** The spaces the account can see, by name. */
  fun spaces(): List<ConfluenceSpace> = paged("/wiki/api/v2/spaces?limit=$PAGE&sort=name").map {
    ConfluenceSpace(it.string("id").orEmpty(), it.string("key").orEmpty(), it.string("name").orEmpty(), it.string("homepageId"))
  }

  /**
   * The top of a space as its sidebar shows it: what sits under the space's home page (pages, folders, whiteboards...),
   * then any other root page. `pages?depth=root` alone lists pages only, so folders were missing.
   */
  fun root(space: ConfluenceSpace): List<ConfluenceNode> {
    val roots = paged("/wiki/api/v2/spaces/${JiraClient.enc(space.id)}/pages?depth=root&status=current&limit=$PAGE").map(::node)
    val home = space.homepageId ?: return roots
    return children(ConfluenceNode(home, "")) + roots.filter { it.id != home }
  }

  /** What is directly under [node], of every content type, in the order the space shows it. */
  fun children(node: ConfluenceNode): List<ConfluenceNode> {
    val path = "/wiki/api/v2/${collection(node.type)}/${JiraClient.enc(node.id)}/direct-children?limit=$PAGE"
    return paged(path).filter { it.string("status") in listOf(null, "current") }
      .sortedBy { it.get("childPosition")?.takeIf { p -> p.isJsonPrimitive }?.asDouble ?: Double.MAX_VALUE }
      .map(::node)
  }

  /** The browser URL of a node that is not a page (a folder, whiteboard...), which the editor tab cannot show. */
  fun webUrl(node: ConfluenceNode): String? {
    val links = AtlassianResponses.parse(transport.send("GET", "/wiki/api/v2/${collection(node.type)}/${JiraClient.enc(node.id)}", null)).obj("_links")
    return links?.string("webui")?.let { (links.string("base") ?: "/wiki") + it }
  }

  /** The page as Confluence renders it for export: macros (tables of contents, panels, code) are already HTML. */
  fun rendered(id: String): Pair<ConfluencePage, String> {
    val json = AtlassianResponses.parse(transport.send("GET", "/wiki/api/v2/pages/${JiraClient.enc(id)}?body-format=export_view", null))
    return page(json) to json.obj("body")?.obj("export_view")?.string("value").orEmpty()
  }

  /**
   * [html] with the site's images inlined as data URIs: the browser showing it has no credentials, so an attachment
   * URL would load the site's login page instead. Images on other hosts, over [IMAGE_LIMIT] or past [IMAGE_COUNT] stay.
   */
  fun inlineImages(html: String, site: String): String {
    var count = 0
    return IMG_SRC.replace(html) { m ->
      val path = sitePath(m.groupValues[2].replace("&amp;", "&"), site)
      if (path == null || count >= IMAGE_COUNT) return@replace m.value
      count++
      val bytes = transport.download(path, IMAGE_LIMIT) ?: return@replace m.value
      val type = imageType(bytes)
      m.groupValues[1] + "data:$type;base64," + java.util.Base64.getEncoder().encodeToString(bytes) + m.groupValues[3]
    }
  }

  /** Every result of a v2 list, following its `next` links. */
  private fun paged(first: String): List<JsonObject> {
    val all = ArrayList<JsonObject>()
    var path: String? = first
    var pages = 0
    while (path != null && pages++ < MAX_PAGES) {
      val json = AtlassianResponses.parse(transport.send("GET", path, null))
      all += json.objects("results")
      path = json.obj("_links")?.string("next")?.let { if (it.startsWith("/wiki/")) it else "/wiki$it" }
    }
    return all
  }

  private fun node(json: JsonObject) =
    ConfluenceNode(json.string("id").orEmpty(), json.string("title").orEmpty(), json.string("type") ?: ConfluenceNode.PAGE)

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
    private const val PAGE = 250
    private const val MAX_PAGES = 20
    private const val IMAGE_LIMIT = 5 * 1024 * 1024
    private const val IMAGE_COUNT = 40
    private val IMG_SRC = Regex("""(<img\b[^>]*?\bsrc=")([^"]+)(")""", RegexOption.IGNORE_CASE)
    /** The search marks matches in the excerpt with these. */
    private val HIGHLIGHT = Regex("@@@(end)?hl@@@")
    private val CQL = Regex("""(?i)\b(space|title|text|type|label|creator|parent|ancestor|id|lastmodified|created)\s*(=|~|!=|>|<|\bin\b)""")

    /** Pure: the v2 collection of a content type: `folder` → `folders`, `embed` → `embeds`, unknown types as pages. */
    fun collection(type: String): String = when (type) {
      "folder", "whiteboard", "database", "embed" -> type + "s"
      else -> "pages"
    }

    /** Pure: the site path of an image source, for the site's own images only. */
    fun sitePath(src: String, site: String): String? = when {
      src.startsWith("/wiki/") -> src
      src.startsWith("$site/wiki/") -> src.removePrefix(site)
      else -> null
    }

    /** Pure: the MIME type of an image by its first bytes, as the browser needs it in a data URI. */
    fun imageType(bytes: ByteArray): String {
      fun at(i: Int, c: Int) = bytes.size > i && bytes[i] == c.toByte()
      return when {
        at(0, 0x89) && at(1, 'P'.code) -> "image/png"
        at(0, 0xFF) && at(1, 0xD8) -> "image/jpeg"
        at(0, 'G'.code) && at(1, 'I'.code) -> "image/gif"
        String(bytes, 0, minOf(bytes.size, 256)).contains("<svg") -> "image/svg+xml"
        else -> "application/octet-stream"
      }
    }

    /** Pure: [query] as it is when it already is CQL, else a search of pages for its words. */
    fun cql(query: String, spaceKey: String? = null): String {
      val q = query.trim()
      if (CQL.containsMatchIn(q)) return q
      val quoted = q.replace("\\", "\\\\").replace("\"", "\\\"")
      val space = spaceKey?.takeIf { it.isNotBlank() }?.let { "space = \"${it.replace("\"", "")}\" AND " }.orEmpty()
      return if (q.isEmpty()) "${space}type = page ORDER BY lastmodified DESC" else "${space}type = page AND (title ~ \"$quoted\" OR text ~ \"$quoted\")"
    }

  }
}
