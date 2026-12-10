// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.phantom.atlassian.jcef.EditableAdf
import org.junit.Assert.assertEquals
import org.junit.Test

/** The issue editor shows a description's text as HTML and keeps the nodes it cannot edit as they were. */
class EditableAdfTest {
  private fun json(text: String): JsonObject = JsonParser.parseString(text).asJsonObject

  @Test
  fun textHeadingsListsAndMarksBecomeHtml() {
    val doc = json(
      """{"type":"doc","version":1,"content":[
        {"type":"heading","attrs":{"level":2},"content":[{"type":"text","text":"Plan"}]},
        {"type":"paragraph","content":[{"type":"text","text":"a < b","marks":[{"type":"strong"}]},{"type":"hardBreak"},
          {"type":"text","text":"site","marks":[{"type":"link","attrs":{"href":"https://example.com"}}]}]},
        {"type":"bulletList","content":[{"type":"listItem","content":[{"type":"paragraph","content":[{"type":"text","text":"one"}]}]}]},
        {"type":"codeBlock","content":[{"type":"text","text":"x<y"}]}]}""",
    )
    assertEquals(
      """<h2>Plan</h2><p><strong>a &lt; b</strong><br><a href="https://example.com">site</a></p><ul><li><p>one</p></li></ul><pre>x&lt;y</pre>""",
      EditableAdf.of(doc).first,
    )
  }

  @Test
  fun mentionsAndImagesComeBackFromTheirPlaceholders() {
    val mention = """{"type":"mention","attrs":{"id":"abc","text":"@Kim"}}"""
    val media = """{"type":"mediaSingle","content":[{"type":"media","attrs":{"id":"m1","type":"file"}}]}"""
    val (html, adf) = EditableAdf.of(json("""{"type":"doc","version":1,"content":[{"type":"paragraph","content":[$mention]},$media]}"""))
    assertEquals("""<p><span class="ph-keep" contenteditable="false" data-ph="0">@Kim</span></p><span class="ph-keep" contenteditable="false" data-ph="1">🖼</span>""", html)
    // what adf.js returns for that HTML after the user typed a word
    val edited = json(
      """{"type":"doc","version":1,"content":[{"type":"paragraph","content":[{"type":"ph","n":0},{"type":"text","text":" hi"}]},{"type":"ph","n":1}]}""",
    )
    assertEquals(
      json("""{"type":"doc","version":1,"content":[{"type":"paragraph","content":[$mention,{"type":"text","text":" hi"}]},$media]}"""),
      adf.restore(edited),
    )
  }

  @Test
  fun anEmptyDescriptionStartsWithAnEmptyParagraph() {
    assertEquals("<p><br></p>", EditableAdf.of(null).first)
  }
}
