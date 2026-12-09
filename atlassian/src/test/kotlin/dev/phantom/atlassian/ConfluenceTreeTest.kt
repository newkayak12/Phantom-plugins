// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import dev.phantom.atlassian.ui.ConfluenceLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfluenceTreeTest {
  @Test fun spacesFollowTheNextLink() {
    val transport = FakeTransport(
      """{"results":[{"id":"1","key":"DEV","name":"Development"}],"_links":{"next":"/wiki/api/v2/spaces?cursor=abc"}}""",
      """{"results":[{"id":"2","key":"OPS","name":"Operations"}],"_links":{}}""",
    )
    val spaces = ConfluenceClient(transport).spaces()
    assertEquals(listOf("DEV", "OPS"), spaces.map { it.key })
    assertEquals("/wiki/api/v2/spaces?cursor=abc", transport.calls[1].second)
  }

  @Test fun spaceRootIsWhatSitsUnderTheHomePageFoldersIncluded() {
    val transport = FakeTransport(
      """{"results":[{"id":"10","title":"Home"},{"id":"20","title":"Orphan"}]}""",
      """{"results":[{"id":"12","title":"Second","type":"page","childPosition":2},{"id":"11","title":"Specs","type":"folder","childPosition":1},{"id":"13","title":"Old","type":"page","status":"archived"}]}""",
    )
    val root = ConfluenceClient(transport).root(ConfluenceSpace("1", "DEV", "Development", homepageId = "10"))
    assertEquals(listOf("Specs", "Second", "Orphan"), root.map { it.title })
    assertEquals("folder", root[0].type)
    assertTrue(transport.calls[1].second.startsWith("/wiki/api/v2/pages/10/direct-children"))
  }

  @Test fun aFolderIsExpandedThroughTheFoldersCollection() {
    val transport = FakeTransport("""{"results":[{"id":"30","title":"Inside","type":"page"}]}""")
    assertEquals("Inside", ConfluenceClient(transport).children(ConfluenceNode("11", "Specs", "folder")).single().title)
    assertTrue(transport.calls.single().second.startsWith("/wiki/api/v2/folders/11/direct-children"))
    assertEquals("whiteboards", ConfluenceClient.collection("whiteboard"))
    assertEquals("pages", ConfluenceClient.collection("something-new"))
  }

  @Test fun renderedPageReadsTheExportView() {
    val transport = FakeTransport("""{"id":"10","title":"Home","spaceId":"1","version":{"number":3},"body":{"export_view":{"value":"<p>hi</p>"}}}""")
    val (page, html) = ConfluenceClient(transport).rendered("10")
    assertEquals("Home", page.title)
    assertEquals("<p>hi</p>", html)
    assertTrue(transport.calls.single().second.endsWith("body-format=export_view"))
  }

  @Test fun attachmentImagesAreFetchedThroughTheRestDownload() {
    val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
    val asked = ArrayList<String>()
    val sent = ArrayList<String>()
    val transport = object : AtlassianTransport {
      override fun send(method: String, path: String, body: String?): String {
        sent += path
        return """{"results":[{"id":"att5","title":"a b.png"}]}"""
      }
      override fun download(path: String, limit: Int): ByteArray { asked += path; return png }
    }
    val site = "https://acme.atlassian.net"
    val html = """<img src="$site/wiki/download/attachments/42/a%20b.png?api=v2"><img src="/wiki/download/thumbnails/42/missing.png"><img src="https://other.example/c.png">"""
    val out = ConfluenceClient(transport).inlineImages(html, site)
    assertEquals(listOf("/wiki/rest/api/content/42/child/attachment/att5/download"), asked)
    assertEquals(1, sent.size)
    assertTrue(sent.single().startsWith("/wiki/api/v2/pages/42/attachments"))
    assertEquals(1, Regex("data:image/png;base64,").findAll(out).count())
    assertTrue(out.contains("missing.png") && out.contains("https://other.example/c.png"))
  }

  @Test fun pageLinksOfTheSiteOpenInATab() {
    val site = "https://acme.atlassian.net"
    assertEquals("42", ConfluenceLinks.pageId("$site/wiki/spaces/DEV/pages/42/Plan", site))
    assertEquals("43", ConfluenceLinks.pageId("$site/wiki/pages/viewpage.action?pageId=43", site))
    assertNull(ConfluenceLinks.pageId("https://evil.example/wiki/spaces/DEV/pages/42", site))
    assertNull(ConfluenceLinks.pageId("$site/wiki/spaces/DEV/overview", site))
  }

  @Test fun wordsSearchTheChosenSpaceAndCqlStaysAsTyped() {
    assertEquals("space = \"DEV\" AND type = page AND (title ~ \"plan\" OR text ~ \"plan\")", ConfluenceClient.cql("plan", "DEV"))
    assertEquals("title ~ \"plan\"", ConfluenceClient.cql("title ~ \"plan\"", "DEV"))
  }

  @Test fun credentialsGoToTheSiteOnlyNotToARedirectTarget() {
    val site = "https://acme.atlassian.net"
    assertTrue(HttpAtlassianTransport.sendsCredentials("$site/wiki/download/attachments/1/a.png", site))
    assertTrue(!HttpAtlassianTransport.sendsCredentials("https://api.media.atlassian.com/file/abc/binary?token=x", site))
    assertTrue(!HttpAtlassianTransport.sendsCredentials("https://acme.atlassian.net.evil.example/x", site))
  }

  @Test fun theTabCarriesStylesForTheMacrosAndTheExpandScript() {
    val css = javaClass.getResource("/dev/phantom/atlassian/jcef/page.css")!!.readText()
    listOf("confluence-information-macro-tip", "expand-container.open", "aui-lozenge-success", "columnLayout", "inline-task-list")
      .forEach { assertTrue(it, css.contains(it)) }
    assertTrue(javaClass.getResource("/dev/phantom/atlassian/jcef/page.js")!!.readText().contains("expand-control"))
  }
}
