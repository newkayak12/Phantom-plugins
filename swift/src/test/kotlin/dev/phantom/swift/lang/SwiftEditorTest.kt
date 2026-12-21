// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.lang

import com.intellij.codeInsight.highlighting.BraceMatchingUtil
import com.intellij.openapi.actionSystem.IdeActions
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class SwiftEditorTest : BasePlatformTestCase() {
  fun testSwiftFilesUseTheSwiftLanguage() {
    val file = myFixture.configureByText("main.swift", "let a = 1")
    assertSame(SwiftLanguage, file.language)
  }

  fun testLineCommentAction() {
    myFixture.configureByText("main.swift", "<caret>let a = 1")
    myFixture.performEditorAction(IdeActions.ACTION_COMMENT_LINE)
    myFixture.checkResult("//let a = 1")
  }

  fun testBracesMatch() {
    myFixture.configureByText("main.swift", "func f() <caret>{ g(\"}\") }")
    val editor = myFixture.editor as EditorEx
    val iterator = editor.highlighter.createIterator(editor.caretModel.offset)
    assertTrue(BraceMatchingUtil.matchBrace(editor.document.charsSequence, myFixture.file.fileType, iterator, true))
    assertEquals(editor.document.textLength - 1, iterator.start)
  }

  fun testHighlighterColorsKeywordsAndStrings() {
    val highlighter = SwiftSyntaxHighlighter()
    assertEquals(SwiftSyntaxHighlighter.KEYWORD, highlighter.getTokenHighlights(SwiftTokenTypes.KEYWORD).single())
    assertEquals(SwiftSyntaxHighlighter.STRING, highlighter.getTokenHighlights(SwiftTokenTypes.STRING).single())
  }
}
