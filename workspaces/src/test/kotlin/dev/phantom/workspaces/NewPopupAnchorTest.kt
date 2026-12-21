// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces

import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.Presentation
import com.intellij.openapi.actionSystem.impl.ActionButton
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.platform.ide.nonModalWelcomeScreen.leftPanel.WelcomeScreenLeftTabActionNew
import com.intellij.testFramework.LightPlatformTestCase
import java.awt.Dimension
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import javax.swing.JLabel
import javax.swing.JPanel

/** Where Home's New… popup hangs: under the New… button, never under whatever component the event came from. */
class NewPopupAnchorTest : LightPlatformTestCase() {
  private val action = WelcomeScreenLeftTabActionNew()

  private class ShownButton : ActionButton(object : DumbAwareAction() {
    override fun actionPerformed(e: AnActionEvent) = Unit
  }, Presentation(), "test", Dimension(22, 22)) {
    override fun isShowing() = true
  }

  private class ShownPanel : JPanel() {
    override fun isShowing() = true
  }

  private fun click(on: java.awt.Component) = MouseEvent(on, MouseEvent.MOUSE_CLICKED, 0, 0, 1, 1, 1, false)

  fun testClickOnChildOfButtonAnchorsAtButton() {
    val button = ShownButton()
    val child = JLabel()
    button.add(child)
    assertSame(button, action.popupAnchor(null, click(child)))
  }

  fun testToolbarButtonWins() {
    val button = ShownButton()
    assertSame(button, action.popupAnchor(button, click(ShownPanel())))
  }

  fun testKeyboardOnFocusedComponentHasNoAnchor() {
    val editor = ShownPanel()
    assertNull(action.popupAnchor(null, KeyEvent(editor, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_N, 'n')))
  }

  fun testClickOutsideAButtonHasNoAnchor() {
    assertNull(action.popupAnchor(null, click(ShownPanel())))
  }
}
