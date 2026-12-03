// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.ai.core.AiState
import dev.phantom.ai.terminal.TmuxHint

/** The tmux hint shows only without tmux, once per IDE run and never after "Don't Show Again". */
class TmuxHintInIdeTest : BasePlatformTestCase() {
  private var savedTmux: String? = null

  override fun setUp() {
    super.setUp()
    savedTmux = System.getProperty("phantom.ai.tmux")
    // empty: Tmux.binary() finds no tmux, whatever this machine has installed
    System.setProperty("phantom.ai.tmux", "")
    TmuxHint.resetForTests()
    AiState.getInstance().state.tmuxHintDeclined = false
  }

  override fun tearDown() {
    try {
      AiState.getInstance().state.tmuxHintDeclined = false
      TmuxHint.resetForTests()
      savedTmux?.let { System.setProperty("phantom.ai.tmux", it) } ?: System.clearProperty("phantom.ai.tmux")
    } finally {
      super.tearDown()
    }
  }

  fun testOncePerRun() {
    assertTrue(TmuxHint.shouldOffer())
    TmuxHint.offer(project)
    assertFalse("once per IDE run", TmuxHint.shouldOffer())
  }

  fun testNotWithTmux() {
    System.setProperty("phantom.ai.tmux", "/usr/bin/tmux")
    assertFalse(TmuxHint.shouldOffer())
  }

  fun testDontShowAgain() {
    TmuxHint.decline()
    assertTrue(AiState.getInstance().state.tmuxHintDeclined)
    assertFalse(TmuxHint.shouldOffer())
  }
}
