// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import dev.phantom.ai.toolwindow.FloatDockAction
import dev.phantom.ai.toolwindow.NewWorktreeAction
import dev.phantom.ai.toolwindow.RefreshTreeAction
import dev.phantom.ai.toolwindow.RenameSelectedAction
import dev.phantom.ai.toolwindow.SettingsAction
import dev.phantom.ai.toolwindow.ToggleTreeAction
import org.junit.Assert.assertEquals
import org.junit.Test

class ToolWindowActionsTest {
  /**
   * The title actions must not ask ActionUpdater for the EDT: the header then waits for a busy EDT before it repaints. The
   * actions are allocated without their constructor because getActionUpdateThread() reads no field, and a real panel needs
   * a display.
   */
  @Test fun titleActionsUpdateInBackground() {
    val unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as sun.misc.Unsafe
    listOf(
      NewWorktreeAction::class.java, RefreshTreeAction::class.java, RenameSelectedAction::class.java,
      ToggleTreeAction::class.java, FloatDockAction::class.java, SettingsAction::class.java,
    ).forEach {
      val action = unsafe.allocateInstance(it) as AnAction
      assertEquals(it.simpleName, ActionUpdateThread.BGT, action.actionUpdateThread)
    }
  }
}
