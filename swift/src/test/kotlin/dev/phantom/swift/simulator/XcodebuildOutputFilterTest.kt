// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.execution.filters.LazyFileHyperlinkInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class XcodebuildOutputFilterTest : BasePlatformTestCase() {
  fun testParsesErrorsWarningsAndNotes() {
    val error = XcodebuildOutputFilter.parse("/work/App/ContentView.swift:12:5: error: cannot find 'foo' in scope")!!
    assertEquals("/work/App/ContentView.swift", error.path)
    assertEquals(12, error.line)
    assertEquals(5, error.column)
    assertEquals("error", error.severity)
    assertEquals("cannot find 'foo' in scope", error.message)
    assertEquals("/work/App/ContentView.swift:12:5".length, error.locationEnd)

    assertEquals("warning", XcodebuildOutputFilter.parse("/work/My App/A.swift:3:1: warning: unused variable 'x'\n")!!.severity)
    val note = XcodebuildOutputFilter.parse("/work/App/Info.plist:7: note: something")!!
    assertEquals(1, note.column)
    assertEquals("/work/App/Info.plist:7".length, note.locationEnd)
  }

  fun testIgnoresOtherLines() {
    assertNull(XcodebuildOutputFilter.parse("CompileSwift normal arm64 /work/App/ContentView.swift"))
    assertNull(XcodebuildOutputFilter.parse("** BUILD FAILED **"))
    assertNull(XcodebuildOutputFilter.parse("error: Signing for \"App\" requires a development team."))
  }

  fun testLinksTheLocationInTheConsoleText() {
    val line = "/work/App/ContentView.swift:12:5: error: boom\n"
    val previous = "** BUILD START **\n"
    val result = XcodebuildOutputFilter(project).applyFilter(line, previous.length + line.length)!!.resultItems.single()
    assertEquals(previous.length, result.highlightStartOffset)
    assertEquals(previous.length + "/work/App/ContentView.swift:12:5".length, result.highlightEndOffset)
    assertTrue(result.hyperlinkInfo is LazyFileHyperlinkInfo)
  }
}
