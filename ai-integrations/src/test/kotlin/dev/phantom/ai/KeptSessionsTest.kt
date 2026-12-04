// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import dev.phantom.ai.core.AgentKind
import dev.phantom.ai.core.AgentSession
import dev.phantom.ai.terminal.Ending
import dev.phantom.ai.terminal.KeptSessions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

/** Which tmux sessions end when the IDE quits or restarts or this plugin unloads, and the file a restart keeps them in. */
class KeptSessionsTest {
  private val owned = listOf("a", "b")
  private val kept = setOf("b", "old")

  @Test fun quitEndsOwnedAndLeftoversOfARestart() {
    assertEquals(setOf("a", "b", "old"), Ending.QUIT.toEnd(owned, kept))
  }

  @Test fun disableEndsEverything() {
    assertEquals(setOf("a", "b", "old"), Ending.DISABLE.toEnd(owned, kept))
  }

  @Test fun restartAndUpdateEndOnlyWhatWasNotKept() {
    assertEquals(setOf("a"), Ending.RESTART.toEnd(owned, kept))
    assertEquals(setOf("a"), Ending.UPDATE.toEnd(owned, kept))
    assertTrue(Ending.RESTART.keeps && Ending.UPDATE.keeps)
    assertFalse(Ending.QUIT.keeps || Ending.DISABLE.keeps)
  }

  @Test fun roundTripKeepsWhatAReattachNeeds() {
    val dir = Files.createTempDirectory("kept")
    try {
      val file = dir.resolve("sub/kept.json")
      val s = AgentSession(
        "t1", "/w/a", AgentKind.CODEX, sessionId = "sid", userTitle = "title", startedAt = 42, accountId = "acc",
        tmuxSession = "phantom-1", detached = true, detachedFrom = "/w",
      )
      val noTmux = AgentSession("t2", "/w/b", AgentKind.CLAUDE, detached = true, detachedFrom = "/w")
      val noWindow = AgentSession("t3", "/w/c", AgentKind.CLAUDE, tmuxSession = "phantom-3")
      KeptSessions.write(file, listOf(s, noTmux, noWindow), KeptSessions.Endpoint(4711, "tok"))
      assertEquals(listOf(s), KeptSessions.read(file))
      assertEquals(KeptSessions.Endpoint(4711, "tok"), KeptSessions.endpoint(file))
      assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
      KeptSessions.write(file, emptyList())
      assertFalse(Files.exists(file))
      assertEquals(emptyList<AgentSession>(), KeptSessions.read(file))
      assertEquals(null, KeptSessions.endpoint(file))
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test fun unreadableFileKeepsNothing() {
    val file = Files.createTempFile("kept", ".json")
    try {
      Files.writeString(file, "not json")
      assertEquals(emptyList<AgentSession>(), KeptSessions.read(file))
    } finally {
      Files.deleteIfExists(file)
    }
  }
}
