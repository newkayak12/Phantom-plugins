// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

import com.intellij.openapi.util.Disposer
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.datadog.jcef.DashboardEditor
import dev.phantom.datadog.ui.DashboardFile
import dev.phantom.datadog.ui.DashboardsPanel
import dev.phantom.datadog.ui.DatadogToolWindowPanel

/** The tool window and the dashboard tab can be built, and ask Datadog only when keys are set and the user asks. */
class DatadogToolWindowInIdeTest : BasePlatformTestCase() {
  private val settings get() = DatadogSettings.getInstance()

  override fun tearDown() {
    try {
      settings.replaceTransport(null)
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

  fun testBuildingTheToolWindowAsksNothing() {
    val transport = FakeTransport()
    settings.replaceTransport(transport)
    val panel = DatadogToolWindowPanel(project)
    assertTrue(panel.tabs.tabCount >= 1)
    PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
    assertEmpty(transport.calls)
  }

  fun testNothingIsAskedWithoutKeys() {
    val transport = FakeTransport()
    settings.replaceTransport(transport, configured = false)
    DashboardsPanel(project).refresh()
    PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
    assertEmpty(transport.calls)
  }

  fun testDashboardsFillTheList() {
    settings.replaceTransport(FakeTransport("""{"dashboards":[{"id":"b","title":"Web"},{"id":"a","title":"API"}]}"""))
    val panel = DashboardsPanel(project)
    panel.refresh()
    waitFor { panel.list.model.size == 2 }
    assertEquals("API", panel.list.model.getElementAt(0).title)
    assertEquals(listOf("Web"), DashboardsPanel.filter(listOf(DashboardSummary("b", "Web", null, null), DashboardSummary("a", "API", null, null)), "we").map { it.title })
  }

  fun testTheDashboardTabIsCreatedWithItsToolbar() {
    val transport = FakeTransport()
    settings.replaceTransport(transport)
    val editor = DashboardEditor(project, DashboardFile("abc-123", "Web"))
    try {
      assertEquals(settings.range, editor.range.selectedItem)
      assertEquals(DatadogBundle.message("action.refresh"), editor.refresh.text)
      assertEmpty("nothing is fetched until the tab is shown", transport.calls)
    } finally {
      Disposer.dispose(editor)
    }
  }
}
