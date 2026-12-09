// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.google.gson.JsonParser
import dev.phantom.atlassian.ui.JiraLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JiraIssueTabTest {
  @Test fun renderedIssueReadsTheRenderedDescriptionAndCommentsOldestFirst() {
    val transport = FakeTransport(
      """{"key":"APP-7","fields":{"summary":"Login fails","status":{"name":"In Progress"},"reporter":{"displayName":"Lee"},"labels":["auth"],"created":"2026-12-01T09:00:00.000+0900"},
        "renderedFields":{"description":"<p>Steps</p>"},"changelog":{"histories":[]}}""",
      """{"comments":[{"author":{"displayName":"Kim"},"created":"2026-12-02T10:00:00.000+0900","renderedBody":"<p>Seen it</p>"}]}""",
    )
    val issue = JiraClient(transport).rendered("APP-7")
    assertEquals("<p>Steps</p>", issue.descriptionHtml)
    assertEquals("Lee", issue.reporter)
    assertEquals(listOf("auth"), issue.labels)
    assertEquals("Kim", issue.comments.single().author)
    assertEquals("<p>Seen it</p>", issue.comments.single().html)
    assertTrue(transport.calls[0].second.contains("fields=*all&expand=renderedFields,changelog,names"))
    assertTrue(transport.calls[1].second.contains("/comment?orderBy=created") && transport.calls[1].second.contains("expand=renderedBody"))
  }

  @Test fun aCommentIsSentAsOneParagraphPerLine() {
    val transport = FakeTransport()
    JiraClient(transport).addComment("APP-7", "first\nsecond")
    val (method, path, body) = transport.calls.single()
    assertEquals("POST", method)
    assertEquals("/rest/api/3/issue/APP-7/comment", path)
    val content = JsonParser.parseString(body).asJsonObject.getAsJsonObject("body").getAsJsonArray("content")
    assertEquals(2, content.size())
    assertEquals("second", content[1].asJsonObject.getAsJsonArray("content")[0].asJsonObject.get("text").asString)
  }

  @Test fun projectsArePagedUntilTheLast() {
    val transport = FakeTransport(
      """{"values":[{"id":"1","key":"APP","name":"App"}],"isLast":false}""",
      """{"values":[{"id":"2","key":"OPS","name":"Ops"}],"isLast":true}""",
    )
    assertEquals(listOf("APP", "OPS"), JiraClient(transport).projects().map { it.key })
    assertTrue(transport.calls[1].second.endsWith("startAt=1"))
  }

  @Test fun quickFiltersWriteTheJql() {
    assertEquals("project = \"APP\" AND assignee = currentUser() AND resolution = Unresolved ORDER BY updated DESC", JiraClient.jql("APP", "mine"))
    assertEquals("updated >= -14d ORDER BY updated DESC", JiraClient.jql(null, "recent"))
    assertEquals("ORDER BY updated DESC", JiraClient.jql(null, "all"))
  }

  @Test fun issueLinksOfTheSiteOpenInATab() {
    val site = "https://acme.atlassian.net"
    assertEquals("APP-7", JiraLinks.issueKey("$site/browse/APP-7", site))
    assertEquals("OPS-12", JiraLinks.issueKey("$site/jira/software/projects/OPS/boards/1?selectedIssue=OPS-12", site))
    assertNull(JiraLinks.issueKey("https://evil.example/browse/APP-7", site))
  }

  @Test fun jiraAttachmentImagesAreTheSitesOwn() {
    val site = "https://acme.atlassian.net"
    assertEquals("/rest/api/3/attachment/content/10", AtlassianImages.sitePath("$site/rest/api/3/attachment/content/10", site))
    assertEquals("/secure/attachment/10/a.png", AtlassianImages.sitePath("/secure/attachment/10/a.png", site))
    assertNull(AtlassianImages.sitePath("/plugins/servlet/other", site))
  }

  @Test fun detailsListTheOtherFieldsByTheirSiteNames() {
    val transport = FakeTransport(
      """{"key":"CL-1","names":{"customfield_10016":"Story point estimate","customfield_10020":"Sprint","customfield_10019":"Rank","parent":"Parent"},
        "fields":{"summary":"S","status":{"name":"Done"},"customfield_10016":3.0,"customfield_10020":[{"name":"Sprint-1"}],
        "customfield_10019":"0|i03f5x:","parent":{"key":"CL-248","fields":{"summary":"Epic"}},"customfield_10000":"{repository={count=2}}"}}""",
      """{"comments":[]}""",
    )
    val details = JiraClient(transport).rendered("CL-1").details.toMap()
    assertEquals("3.0", details["Story point estimate"])
    assertEquals("Sprint-1", details["Sprint"])
    assertEquals("CL-248 Epic", details["Parent"])
    assertNull(details["Rank"])
    assertNull(details["customfield_10000"])
    assertNull(details["상태"] ?: details["Status"])
  }

  @Test fun severalIssuesShareOnlyTheTransitionsOpenToAll() {
    val a = listOf(JiraTransition("11", "Start", "In Progress"), JiraTransition("21", "Done", "Done"))
    val b = listOf(JiraTransition("31", "Done", "Done"), JiraTransition("41", "Review", "Review"))
    assertEquals(listOf("Done"), JiraClient.common(mapOf("A-1" to a, "B-1" to b)).map { it.name })
  }
}
