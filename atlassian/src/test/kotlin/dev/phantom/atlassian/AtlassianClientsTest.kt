// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Records the calls and answers each with the next canned body. */
class FakeTransport(vararg answers: String) : AtlassianTransport {
  private val queue = ArrayDeque(answers.toList())
  val calls = ArrayList<Triple<String, String, String?>>()

  override fun send(method: String, path: String, body: String?): String {
    calls += Triple(method, path, body)
    return queue.removeFirstOrNull() ?: ""
  }
}

class AtlassianClientsTest {
  @Test fun siteIsAnAtlassianCloudHostOnly() {
    assertEquals("https://acme.atlassian.net", HttpAtlassianTransport.siteUrl("acme"))
    assertEquals("https://acme.atlassian.net", HttpAtlassianTransport.siteUrl(" Acme.atlassian.net/ "))
    assertEquals("https://acme.atlassian.net", HttpAtlassianTransport.siteUrl("https://acme.atlassian.net/wiki"))
    assertNull(HttpAtlassianTransport.siteUrl("http://acme.atlassian.net"))
    assertNull(HttpAtlassianTransport.siteUrl("https://acme.atlassian.net.evil.example"))
    assertNull(HttpAtlassianTransport.siteUrl("https://user@acme.atlassian.net"))
    assertNull(HttpAtlassianTransport.siteUrl("https://acme.atlassian.net:8443"))
    assertNull(HttpAtlassianTransport.siteUrl("jira.example.com"))
    assertNull(HttpAtlassianTransport.siteUrl(""))
  }

  @Test fun searchPostsTheJqlAndReadsTheRows() {
    val transport = FakeTransport(
      """{"issues":[{"key":"APP-7","fields":{"summary":"Login fails","status":{"name":"In Progress"},"issuetype":{"name":"Bug"},
        "priority":null,"assignee":{"displayName":"Kim"},"updated":"2026-12-01T10:00:00.000+0900"}}]}""",
    )
    val issues = JiraClient(transport).search("project = APP", 500)
    assertEquals(listOf(JiraIssue("APP-7", "Login fails", "In Progress", "Bug", null, "Kim", "2026-12-01T10:00:00.000+0900")), issues)
    val (method, path, body) = transport.calls.single()
    assertEquals("POST" to "/rest/api/3/search/jql", method to path)
    val sent = JsonParser.parseString(body).asJsonObject
    assertEquals("project = APP", sent.get("jql").asString)
    assertEquals("the limit is capped", JiraClient.MAX_LIMIT, sent.get("maxResults").asInt)
  }

  @Test fun issueGivesItsStatusHistoryOldestFirstAndItsDescriptionAsText() {
    val transport = FakeTransport(
      """{"key":"APP-7","fields":{"summary":"s","status":{"name":"Done"},
        "description":{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"Steps:"}]},
          {"type":"bulletList","content":[{"type":"listItem","content":[{"type":"paragraph","content":[{"type":"text","text":"open"}]}]}]}]}},
        "changelog":{"histories":[
          {"created":"2026-12-02T09:00","author":{"displayName":"Lee"},"items":[{"field":"status","fromString":"In Progress","toString":"Done"}]},
          {"created":"2026-12-01T09:00","author":{"displayName":"Kim"},"items":[{"field":"assignee","fromString":null,"toString":"Kim"},
            {"field":"status","fromString":"To Do","toString":"In Progress"}]}]}}""",
    )
    val detail = JiraClient(transport).issue("APP-7")
    assertEquals("Steps:\n- open", detail.description)
    assertEquals(
      listOf(JiraStatusChange("2026-12-01T09:00", "Kim", "To Do", "In Progress"), JiraStatusChange("2026-12-02T09:00", "Lee", "In Progress", "Done")),
      detail.statusHistory,
    )
    assertTrue(transport.calls.single().second.endsWith("expand=changelog"))
  }

  @Test fun transitionsAreListedAndAppliedById() {
    val transport = FakeTransport("""{"transitions":[{"id":"31","name":"Start progress","to":{"name":"In Progress"}}]}""", "")
    val jira = JiraClient(transport)
    assertEquals(listOf(JiraTransition("31", "Start progress", "In Progress")), jira.transitions("APP-7"))
    jira.transition("APP-7", "31")
    assertEquals(Triple("POST", "/rest/api/3/issue/APP-7/transitions", """{"transition":{"id":"31"}}"""), transport.calls.last())
  }

  @Test fun plainWordsBecomeAPageSearchAndCqlStaysCql() {
    assertEquals("type = page AND (title ~ \"release \\\"notes\\\"\" OR text ~ \"release \\\"notes\\\"\")", ConfluenceClient.cql("release \"notes\""))
    assertEquals("space = DEV AND title ~ \"plan\"", ConfluenceClient.cql("space = DEV AND title ~ \"plan\""))
    assertEquals("type = page ORDER BY lastmodified DESC", ConfluenceClient.cql(" "))
  }

  @Test fun updateSendsTheVersionAfterTheCurrentOne() {
    val page = """{"id":"42","title":"Plan","spaceId":"7","version":{"number":3},"body":{"storage":{"value":"<p>old</p>"}},
      "_links":{"webui":"/spaces/DEV/pages/42","base":"https://acme.atlassian.net/wiki"}}"""
    val transport = FakeTransport(page, page)
    val updated = ConfluenceClient(transport).update("42", null, "<p>new</p>")
    assertEquals("https://acme.atlassian.net/wiki/spaces/DEV/pages/42", updated.webUrl)
    val (method, path, body) = transport.calls.last()
    assertEquals("PUT" to "/wiki/api/v2/pages/42", method to path)
    val sent = JsonParser.parseString(body).asJsonObject
    assertEquals(4, sent.getAsJsonObject("version").get("number").asInt)
    assertEquals("the title is kept", "Plan", sent.get("title").asString)
    assertEquals("<p>new</p>", sent.getAsJsonObject("body").get("value").asString)
  }

  @Test fun createResolvesTheSpaceKeyAndDeleteCallsThePage() {
    val transport = FakeTransport("""{"results":[{"id":"7","key":"DEV"}]}""", """{"id":"43","title":"New","spaceId":"7","version":{"number":1}}""", "")
    val confluence = ConfluenceClient(transport)
    assertEquals("43", confluence.create("DEV", "New", "<p>x</p>", parentId = "42").id)
    val sent = JsonParser.parseString(transport.calls[1].third).asJsonObject
    assertEquals(listOf("7", "42", "storage"), listOf(sent.get("spaceId").asString, sent.get("parentId").asString, sent.getAsJsonObject("body").get("representation").asString))
    confluence.delete("43")
    assertEquals(Triple("DELETE", "/wiki/api/v2/pages/43", null), transport.calls.last())
  }

  @Test fun storageFormatAndErrorsReadAsText() {
    assertEquals("Title\nA & B\n- one\n- two", AtlassianText.fromHtml("<h1>Title</h1><p>A &amp; B</p><ul><li>one</li><li>two</li></ul>"))
    assertEquals("HTTP 400: summary: is required; Bad", AtlassianResponses.errorText(400, """{"errorMessages":[],"errors":{"summary":"is required"},"message":"Bad"}"""))
  }
}
