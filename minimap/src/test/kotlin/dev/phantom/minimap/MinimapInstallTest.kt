// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class MinimapInstallTest : BasePlatformTestCase() {
  override fun tearDown() {
    try {
      MinimapSettings.getInstance().loadState(MinimapState())
    } finally {
      super.tearDown()
    }
  }

  fun `test panel is added beside the editor and removed with it`() {
    myFixture.configureByText("a.txt", "hello\nworld\n")
    val editor = myFixture.editor
    MinimapEditorListener.install(editor, editor.editorKind)
    val panel = MinimapEditorListener.panelOf(editor)
    assertNotNull(panel)
    assertSame(editor.component, panel!!.parent)
    MinimapEditorListener.uninstall(editor)
    assertNull(MinimapEditorListener.panelOf(editor))
    assertNull(panel.parent)
  }

  fun `test large files and disabled setting get no panel`() {
    myFixture.configureByText("a.txt", "x\n".repeat(50))
    val editor = myFixture.editor
    MinimapSettings.getInstance().state.maxLines = 10
    MinimapEditorListener.install(editor, editor.editorKind)
    assertNull(MinimapEditorListener.panelOf(editor))
    MinimapSettings.getInstance().state.maxLines = DEFAULT_MAX_LINES
    MinimapSettings.getInstance().state.enabled = false
    MinimapEditorListener.install(editor, editor.editorKind)
    assertNull(MinimapEditorListener.panelOf(editor))
  }
}
