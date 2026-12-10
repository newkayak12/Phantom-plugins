// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import dev.phantom.atlassian.jcef.EditableStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page editor keeps Confluence's own elements as they were and edits only the HTML around them. */
class EditableStorageTest {
  /** What edit.js does with the placeholders when it serializes the body. */
  private fun serialize(html: String): String {
    var s = html
    s = Regex("""<span class="ph-keep" contenteditable="false" data-ph="(\d+)">[^<]*</span>""").replace(s) { "<!--ph:${it.groupValues[1]}-->" }
    // wrappers: innermost first, as edit.js does
    val open = Regex("""<div class="ph-wrap[^"]*" data-ph="(\d+)"[^>]*>((?:(?!<div class="ph-wrap).)*?)</div>""", RegexOption.DOT_MATCHES_ALL)
    while (open.containsMatchIn(s)) s = open.replace(s) { "<!--phs:${it.groupValues[1]}-->${it.groupValues[2]}<!--phe:${it.groupValues[1]}-->" }
    return s
  }

  private fun roundTrip(storage: String) {
    val (html, kept) = EditableStorage.of(storage)
    assertFalse(html, html.contains("<ac:") || html.contains("<ri:"))
    assertEquals(storage, kept.restore(serialize(html)))
  }

  @Test
  fun plainHtmlIsEditedAsItIs() {
    val (html, _) = EditableStorage.of("<h2>Plan</h2><p>Hello <strong>world</strong></p>")
    assertEquals("<h2>Plan</h2><p>Hello <strong>world</strong></p>", html)
  }

  @Test
  fun macrosImagesAndLinksComeBackUnchanged() {
    roundTrip(
      """<p>See <ac:link><ri:page ri:content-title="Design" /></ac:link> and <ac:emoticon ac:name="smile" /></p>""" +
        """<ac:structured-macro ac:name="code"><ac:parameter ac:name="language">kotlin</ac:parameter>""" +
        """<ac:plain-text-body><![CDATA[if (a < b) println("</ac:x>")]]></ac:plain-text-body></ac:structured-macro>""" +
        """<p><ac:image><ri:attachment ri:filename="shot.png" /></ac:image></p>""",
    )
  }

  @Test
  fun panelsAndLayoutsKeepTheirTagsAndTheirContentIsEditable() {
    val storage = """<ac:layout><ac:layout-section ac:type="two_equal"><ac:layout-cell><p>left</p></ac:layout-cell>""" +
      """<ac:layout-cell><ac:structured-macro ac:name="info"><ac:parameter ac:name="title">Note</ac:parameter>""" +
      """<ac:rich-text-body><p>inside <ac:emoticon ac:name="tick" /></p></ac:rich-text-body></ac:structured-macro></ac:layout-cell>""" +
      """</ac:layout-section></ac:layout>"""
    val (html, _) = EditableStorage.of(storage)
    assertTrue(html, html.contains("<p>left</p>") && html.contains("<p>inside "))
    assertTrue(html, html.contains("""data-label="info""""))
    roundTrip(storage)
  }

  @Test
  fun anEditInsideAPanelIsKept() {
    val (html, kept) = EditableStorage.of("""<ac:structured-macro ac:name="note"><ac:rich-text-body><p>old</p></ac:rich-text-body></ac:structured-macro>""")
    assertEquals(
      """<ac:structured-macro ac:name="note"><ac:rich-text-body><p>new</p></ac:rich-text-body></ac:structured-macro>""",
      kept.restore(serialize(html.replace("old", "new"))),
    )
  }
}
