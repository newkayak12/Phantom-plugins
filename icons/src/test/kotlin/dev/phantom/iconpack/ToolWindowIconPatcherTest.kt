// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.iconpack

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class ToolWindowIconPatcherTest : BasePlatformTestCase() {
  private fun state(style: IconStyle, on: Boolean = true) = IconPackState().apply {
    this.style = style
    restyleToolWindows = on
  }

  fun testKnownPathsFollowTheStyle() {
    assertEquals("/icons/toolwindows/material/project.svg", ToolWindowIconPatcher.patchedPath("/expui/toolwindows/project.svg", state(IconStyle.MATERIAL)))
    assertEquals("/icons/toolwindows/outline/terminal.svg",
                 ToolWindowIconPatcher.patchedPath("/icons/expui/toolwindow/terminal.svg", state(IconStyle.OUTLINE)))
    assertEquals("/icons/toolwindows/minimal/vcs.svg", ToolWindowIconPatcher.patchedPath("/expui/toolwindows/vcs.svg", state(IconStyle.MINIMAL)))
  }

  fun testUnknownPathIsNotPatched() {
    assertNull(ToolWindowIconPatcher.patchedPath("/expui/general/add.svg", state(IconStyle.OUTLINE)))
  }

  fun testCheckboxOffLeavesPlatformIcons() {
    assertTrue(IconPackState().restyleToolWindows)
    assertNull(ToolWindowIconPatcher.patchedPath("/expui/toolwindows/project.svg", state(IconStyle.MATERIAL, on = false)))
  }

  fun testPatcherIsInstalledOnlyWhileTheCheckboxIsOn() {
    val settings = IconPackSettings.getInstance()
    val before = settings.restyleToolWindows
    val wasInstalled = ToolWindowIconPatcher.isInstalled
    try {
      settings.restyleToolWindows = false
      ToolWindowIconPatcher.sync()
      assertFalse(ToolWindowIconPatcher.isInstalled)
      settings.restyleToolWindows = true
      ToolWindowIconPatcher.sync()
      assertTrue(ToolWindowIconPatcher.isInstalled)
    }
    finally {
      settings.restyleToolWindows = before
      if (wasInstalled) ToolWindowIconPatcher.install() else ToolWindowIconPatcher.uninstall()
    }
  }

  /** Each patched icon has the 20 px and dark variants IconLoader looks for next to it. */
  fun testEveryPatchedIconExistsInEverySize() {
    val missing = IconStyle.entries.flatMap { style ->
      ToolWindowIconPatcher.iconNames.keys.flatMap { path ->
        val base = ToolWindowIconPatcher.patchedPath(path, state(style))!!.removeSuffix(".svg")
        listOf("", "_dark", "@20x20", "@20x20_dark").map { "$base$it.svg" }.filter { javaClass.getResource(it) == null }
      }
    }
    assertEmpty(missing)
    assertTrue(ToolWindowIconPatcher.iconNames.size >= 20)
  }
}
