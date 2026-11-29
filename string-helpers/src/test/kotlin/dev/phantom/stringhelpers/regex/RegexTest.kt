// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.stringhelpers.regex

import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

class RegexTest : LightJavaCodeInsightFixtureTestCase() {
  override fun getProjectDescriptor() = JAVA_LATEST_WITH_LATEST_JDK // The mock JDK lacks java.util.regex and String.matches.

  fun testSummaryListsMatches() {
    assertEquals(listOf("The whole text does not match", "2 matches: [12] [345]"), RegexCheck.summary("\\d+", "a12b345"))
    assertEquals(listOf("The whole text matches", "1 match: [abc]"), RegexCheck.summary("[a-c]+", "abc"))
    assertEquals(listOf("The whole text does not match", "No match found"), RegexCheck.summary("x", "abc"))
  }

  fun testSummaryReportsSyntaxErrors() {
    assertEquals(listOf("Invalid regular expression: Unclosed group at index 3"), RegexCheck.summary("(ab", ""))
  }

  fun testSummaryStopsCatastrophicBacktracking() {
    val result = RegexCheck.summary("(.*a){25}", "a".repeat(40))
    assertTrue(result.single(), result.single().startsWith("Stopped after"))
  }

  fun testIntentionOnlyOnRegexArguments() {
    val name = "Test regular expression"
    myFixture.configureByText("A.java", "class A { java.util.regex.Pattern p = java.util.regex.Pattern.compile(\"a<caret>+\"); }")
    assertNotNull(myFixture.getAvailableIntention(name))
    myFixture.configureByText("A.java", "class A { boolean b = \"x\".matches(\"x<caret>+\"); }")
    assertNotNull(myFixture.getAvailableIntention(name))
    myFixture.configureByText("A.java", "class A { boolean b = \"x<caret>\".matches(\"x+\"); }")
    assertNull(myFixture.getAvailableIntention(name))
    myFixture.configureByText("A.java", "class A { String s = String.valueOf(\"a<caret>+\"); }")
    assertNull(myFixture.getAvailableIntention(name))
  }
}
