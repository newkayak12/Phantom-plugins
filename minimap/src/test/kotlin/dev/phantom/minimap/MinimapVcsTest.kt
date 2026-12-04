// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vcs.ex.SimpleLocalLineStatusTracker
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class MinimapVcsTest : BasePlatformTestCase() {
  fun `test vcs marks follow the tracker without an edit`() {
    myFixture.configureByText("a.txt", "a\nb\nc\n")
    val editor = myFixture.editor as EditorEx
    val panel = MinimapPanel(editor, MinimapState())
    Disposer.register(testRootDisposable, panel)
    val tracker = SimpleLocalLineStatusTracker.createTracker(project, editor.document, myFixture.file.virtualFile)
    Disposer.register(testRootDisposable) { tracker.release() }
    panel.watchTracker(tracker)

    tracker.setBaseRevision("a\nx\nc\n")
    PlatformTestUtil.waitWithEventsDispatching("VCS marks did not appear", { panel.vcsMarkCount == 1 }, 5)

    tracker.setBaseRevision("a\nb\nc\n")
    PlatformTestUtil.waitWithEventsDispatching("VCS marks did not clear", { panel.vcsMarkCount == 0 }, 5)
  }
}
