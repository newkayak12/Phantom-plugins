// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import dev.phantom.ai.terminal.Tmux
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** A tmux outside the fixed paths is found on the login shell's PATH; a fake shell stands in for the user's. */
class TmuxLoginShellTest {
  @get:Rule val dir = TemporaryFolder()

  private fun executable(name: String, body: String): File =
    dir.newFile(name).apply { writeText("#!/bin/sh\n$body\n"); setExecutable(true) }

  @Test fun findsTmuxOnTheLoginShellsPath() {
    val tmux = executable("tmux", "exit 0")
    // profile output before the answer is ignored; the last absolute path counts
    val shell = executable("fake-shell", "echo 'welcome'; echo '${tmux.path}'")
    assertEquals(tmux.path, Tmux.inLoginShell(shell.path))
  }

  @Test fun noTmuxWhenTheShellFindsNone() =
    assertNull(Tmux.inLoginShell(executable("fake-shell", "exit 1").path))

  @Test fun aPathThatIsNotExecutableIsNotTmux() =
    assertNull(Tmux.inLoginShell(executable("fake-shell", "echo '${dir.root.path}/missing/tmux'").path))

  @Test fun aShellThatHangsIsGivenUpOn() =
    assertNull(Tmux.inLoginShell(executable("fake-shell", "sleep 30").path))
}
