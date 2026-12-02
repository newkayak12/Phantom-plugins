// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import dev.phantom.ai.terminal.AlacrittyBackend
import dev.phantom.ai.terminal.CustomTerminalBackend
import dev.phantom.ai.terminal.GhosttyBackend
import dev.phantom.ai.terminal.KittyBackend
import dev.phantom.ai.terminal.WarpBackend
import dev.phantom.ai.terminal.WezTermBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TerminalAppsTest {
  private val script = "/tmp/phantom-ai/agent-1.sh"

  @Test
  fun macAppsStartANewInstanceWithTheScript() {
    val apps = setOf("/Applications/Ghostty.app", "/Applications/WezTerm.app", "/Applications/kitty.app", "/Applications/Alacritty.app")
    fun cmd(b: dev.phantom.ai.terminal.AppTerminalBackend) = b.command(script, mac = true, linux = false, exists = { it in apps })
    assertEquals(listOf("open", "-na", "/Applications/Ghostty.app", "--args", "-e", script), cmd(GhosttyBackend()))
    assertEquals(listOf("open", "-na", "/Applications/WezTerm.app", "--args", "start", "--", script), cmd(WezTermBackend()))
    assertEquals(listOf("open", "-na", "/Applications/kitty.app", "--args", script), cmd(KittyBackend()))
    assertEquals(listOf("open", "-na", "/Applications/Alacritty.app", "--args", "-e", script), cmd(AlacrittyBackend()))
  }

  @Test
  fun linuxAppsRunTheirBinary() {
    val bins = setOf("/usr/bin/ghostty", "/usr/local/bin/wezterm", "/usr/bin/kitty", "/usr/bin/alacritty")
    fun cmd(b: dev.phantom.ai.terminal.AppTerminalBackend) = b.command(script, mac = false, linux = true, exists = { it in bins })
    assertEquals(listOf("/usr/bin/ghostty", "-e", script), cmd(GhosttyBackend()))
    assertEquals(listOf("/usr/local/bin/wezterm", "start", "--", script), cmd(WezTermBackend()))
    assertEquals(listOf("/usr/bin/kitty", script), cmd(KittyBackend()))
    assertEquals(listOf("/usr/bin/alacritty", "-e", script), cmd(AlacrittyBackend()))
  }

  @Test
  fun notInstalledIsNotOffered() {
    assertNull(GhosttyBackend().command(script, mac = true, linux = false, exists = { false }))
    assertNull(KittyBackend().command(script, mac = false, linux = true, exists = { false }))
    // neither macOS nor Linux (Windows)
    assertNull(KittyBackend().command(script, mac = false, linux = false, exists = { true }))
  }

  @Test
  fun warpLaunchConfigurationRunsTheScriptInCwd() {
    val yaml = WarpBackend.launchConfiguration("/tmp/a b/agent.sh", "/r/it's")
    assertEquals(
      """
      |---
      |name: Phantom agent
      |windows:
      |  - tabs:
      |      - layout:
      |          cwd: '/r/it''s'
      |          commands:
      |            - exec: '''/tmp/a b/agent.sh'''
      |""".trimMargin(),
      yaml,
    )
  }

  @Test
  fun customTemplateQuotesEachPlaceholderAsOneWord() {
    assertEquals("myterm -e '/tmp/a b/agent.sh'", CustomTerminalBackend.command("myterm -e {command}", "/tmp/a b/agent.sh", "/r"))
    assertEquals("myterm --cwd '/r/it'\\''s' -e '/s.sh'", CustomTerminalBackend.command("myterm --cwd {cwd} -e {command}", "/s.sh", "/r/it's"))
    // a placeholder inside a value is not expanded again
    assertEquals("t '/r/{command}' '/s.sh'", CustomTerminalBackend.command("t {cwd} {command}", "/s.sh", "/r/{command}"))
  }

  @Test
  fun customTemplateWithoutCommandGetsTheScriptAppended() {
    assertEquals("myterm -e '/s.sh'", CustomTerminalBackend.command("myterm -e", "/s.sh", "/r"))
  }
}
