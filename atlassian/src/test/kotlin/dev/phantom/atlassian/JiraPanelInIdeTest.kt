// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.UIUtil
import dev.phantom.atlassian.ui.JiraPanel
import javax.swing.JTextArea

/** The Jira tab: no request without a site, rows for the issues found, and the selected issue with its status history. */
class JiraPanelInIdeTest : BasePlatformTestCase() {
  private val settings get() = AtlassianSettings.getInstance()

  override fun tearDown() {
    try {
      settings.replaceTransport(null)
      settings.state.site = null
      settings.state.email = null
    } finally {
      super.tearDown()
    }
  }

  private fun waitFor(what: () -> Boolean) {
    val end = System.currentTimeMillis() + 10_000
    while (!what() && System.currentTimeMillis() < end) {
      PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
      Thread.sleep(10)
    }
    assertTrue(what())
  }

  fun testNothingIsAskedWithoutASite() {
    val transport = FakeTransport()
    settings.replaceTransport(transport)
    JiraPanel(project).refresh()
    PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
    assertEmpty(transport.calls)
  }

  fun testIssuesFillTheTableAndTheSelectedOneShowsItsHistory() {
    settings.state.site = "acme"
    settings.state.email = "me@example.com"
    settings.replaceTransport(FakeTransport(
      """{"issues":[{"key":"APP-7","fields":{"summary":"Login fails","status":{"name":"In Progress"},"assignee":{"displayName":"Kim"}}}]}""",
      """{"key":"APP-7","fields":{"summary":"Login fails","status":{"name":"In Progress"}},
        "changelog":{"histories":[{"created":"2026-12-01T09:00:00.000+0900","author":{"displayName":"Kim"},"items":[{"field":"status","fromString":"To Do","toString":"In Progress"}]}]}}""",
    ))
    val panel = JiraPanel(project)
    val table = UIUtil.findComponentsOfType(panel, JBTable::class.java).single { it.name == "jira.issues" }
    val detail = UIUtil.findComponentsOfType(panel, JTextArea::class.java).single { it.name == "jira.detail" }
    panel.refresh()
    waitFor { table.rowCount == 1 }
    assertEquals(listOf("APP-7", "Login fails", "In Progress", "Kim"), (0..3).map { table.getValueAt(0, it) })
    table.setRowSelectionInterval(0, 0)
    waitFor { detail.text.isNotEmpty() }
    assertTrue(detail.text, detail.text.contains("2026-12-01 09:00  To Do → In Progress  (Kim)"))
  }
}
