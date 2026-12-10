// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.intellij.openapi.util.Disposer
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.ui.UIUtil
import dev.phantom.atlassian.jcef.JiraIssueEditor
import dev.phantom.atlassian.ui.JiraIssueFile
import javax.swing.JButton

/** The issue tab can be created: 0.3.0 to 0.3.4 failed in the constructor, so double click opened nothing. */
class JiraIssueEditorInIdeTest : BasePlatformTestCase() {
  fun testTheIssueTabIsCreatedWithItsButtons() {
    val editor = JiraIssueEditor(project, JiraIssueFile("APP-7"))
    try {
      val buttons = UIUtil.findComponentsOfType(editor.component, JButton::class.java).map { it.text }
      assertTrue(buttons.toString(), AtlassianBundle.message("jira.transition") in buttons)
      assertTrue(buttons.toString(), AtlassianBundle.message("jira.comment") in buttons)
      assertTrue(buttons.toString(), AtlassianBundle.message("jira.edit.description") in buttons)
      val visible = UIUtil.findComponentsOfType(editor.component, JButton::class.java).filter { it.isVisible }.map { it.text }
      assertFalse(visible.toString(), AtlassianBundle.message("confluence.edit.save") in visible)
    } finally {
      Disposer.dispose(editor)
    }
  }
}
