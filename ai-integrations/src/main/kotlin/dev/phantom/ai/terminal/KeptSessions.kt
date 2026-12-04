// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.terminal

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.intellij.openapi.application.PathManager
import dev.phantom.ai.core.AgentKind
import dev.phantom.ai.core.AgentSession
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/** How this IDE's run of the plugin ends, which decides whether the tmux sessions it started end with it. */
enum class Ending {
  /** The IDE quits for good. */
  QUIT,

  /** The IDE restarts (File | Restart, after a plugin install or an IDE update). */
  RESTART,

  /** This plugin is unloaded to be updated and loads again in the same IDE. */
  UPDATE,

  /** This plugin is disabled or uninstalled without a restart. */
  DISABLE,
  ;

  /** Whether the agents keep running for the next start or load to reattach. */
  val keeps: Boolean get() = this == RESTART || this == UPDATE

  /**
   * The tmux sessions to end: when keeping, only the owned ones that were not [kept] (no window to come back to); else
   * every owned one and every one a former restart kept but no window took back.
   */
  fun toEnd(owned: Collection<String>, kept: Collection<String>): Set<String> =
    if (keeps) owned.toSet() - kept.toSet() else owned.toSet() + kept
}

/**
 * The agents a restart or a plugin update keeps running in tmux, written to the IDE's system directory (readable by the
 * user only) so the next start or load can put them back in the session store as detached from their project window.
 */
object KeptSessions {
  private data class Kept(
    val tabId: String,
    val worktree: String,
    val kind: String,
    val tmuxSession: String,
    val detachedFrom: String,
    val sessionId: String? = null,
    val accountId: String? = null,
    val userTitle: String? = null,
    val firstPrompt: String? = null,
    val startedAt: Long = 0,
  )

  private val gson = Gson()

  fun defaultFile(): Path = Path.of(PathManager.getSystemPath(), "phantom-ai", "kept-tmux-sessions.json")

  /** Writes the sessions of [sessions] that run in tmux and know their window; replaces the file, deletes it when there are none. */
  fun write(file: Path, sessions: Collection<AgentSession>) {
    val kept = sessions.mapNotNull { s ->
      val tmux = s.tmuxSession ?: return@mapNotNull null
      val from = s.detachedFrom ?: return@mapNotNull null
      Kept(s.tabId, s.worktree, s.kind.name, tmux, from, s.sessionId, s.accountId, s.userTitle, s.firstPrompt, s.startedAt)
    }
    if (kept.isEmpty()) {
      Files.deleteIfExists(file)
      return
    }
    Files.createDirectories(file.parent)
    val tmp = Files.createTempFile(file.parent, "kept", ".tmp")
    // the file names the user's projects and conversations: no other account reads it
    runCatching { Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-------")) }
    Files.writeString(tmp, gson.toJson(kept))
    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
  }

  /** The kept sessions, detached from their window; empty when there is no file or it cannot be read. */
  fun read(file: Path): List<AgentSession> {
    if (!Files.isRegularFile(file)) return emptyList()
    val kept: List<Kept> = runCatching {
      gson.fromJson<List<Kept>>(Files.readString(file), object : TypeToken<List<Kept>>() {}.type)
    }.getOrNull() ?: return emptyList()
    return kept.mapNotNull { k ->
      val kind = AgentKind.entries.firstOrNull { it.name == k.kind } ?: return@mapNotNull null
      AgentSession(
        k.tabId, k.worktree, kind, sessionId = k.sessionId, userTitle = k.userTitle, firstPrompt = k.firstPrompt,
        startedAt = k.startedAt, accountId = k.accountId, tmuxSession = k.tmuxSession, detached = true, detachedFrom = k.detachedFrom,
      )
    }
  }
}
