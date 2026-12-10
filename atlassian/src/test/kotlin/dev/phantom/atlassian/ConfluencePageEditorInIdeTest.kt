// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.intellij.openapi.util.Disposer
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.ui.UIUtil
import dev.phantom.atlassian.jcef.ConfluencePageEditor
import dev.phantom.atlassian.ui.ConfluencePageFile
import javax.swing.JButton

/** The page tab offers Edit, and in editing mode Save and Cancel instead. */
class ConfluencePageEditorInIdeTest : BasePlatformTestCase() {
  fun testEditSwitchesTheButtons() {
    val editor = ConfluencePageEditor(project, ConfluencePageFile("42", "Plan"))
    try {
      fun visible() = UIUtil.findComponentsOfType(editor.component, JButton::class.java).filter { it.isVisible }.map { it.text }
      assertEquals(listOf(AtlassianBundle.message("confluence.edit.start")), visible())
      editor.startEditing()
      assertEquals(listOf(AtlassianBundle.message("confluence.edit.save"), AtlassianBundle.message("confluence.edit.cancel")), visible())
    } finally {
      Disposer.dispose(editor)
    }
  }
}
