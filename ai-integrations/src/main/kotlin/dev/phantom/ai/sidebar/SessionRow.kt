// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.sidebar

import dev.phantom.ai.core.AgentSession
import dev.phantom.ai.core.AgentStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * A session line of the sidebar: title (user title > first prompt > agent name and start time), the full name for its
 * tooltip, icon keys and elapsed time.
 */
data class SessionRow(
  val session: AgentSession,
  val title: String,
  /** working | waiting | done | launched (no event yet). */
  val statusKey: String,
  /** claude | codex. */
  val agentIconKey: String,
  val elapsed: String?,
  /** The whole user title or first prompt, which the row cuts to its first line; null when the title is all there is. */
  val tooltip: String? = null,
) {
  /** What the row shows of the agent's state: running ones stand out, idle and exited ones are dimmed. */
  enum class State { WORKING, BLOCKED, IDLE, EXITED }

  val state: State get() = state(session)

  companion object {
    fun of(session: AgentSession, now: Long, zone: ZoneId = ZoneId.systemDefault()): SessionRow = SessionRow(
      session,
      label(session, now, zone),
      session.status?.name?.lowercase() ?: "launched",
      session.kind.name.lowercase(),
      elapsedOf(session, now),
      fullName(session),
    )

    fun title(s: AgentSession): String =
      s.userTitle?.trim()?.takeIf { it.isNotEmpty() }
        ?: s.firstPrompt?.trim()?.takeIf { it.isNotEmpty() }?.lineSequence()?.first()
        ?: s.kind.displayName

    /**
     * The sidebar's name of [s]: its [title], but with the start time after the agent name when that is all it has, so
     * several unnamed sessions of one worktree are told apart ("Claude 14:05", "Claude 12-02 09:30" on another day).
     */
    fun label(s: AgentSession, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
      val title = title(s)
      if (title != s.kind.displayName || s.startedAt <= 0) return title
      val start = Instant.ofEpochMilli(s.startedAt).atZone(zone)
      val sameDay = start.toLocalDate() == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
      return "$title " + start.format(if (sameDay) TIME else DAY_TIME)
    }

    /** The untrimmed-to-one-line user title or first prompt; null when there is none. */
    fun fullName(s: AgentSession): String? =
      s.userTitle?.trim()?.takeIf { it.isNotEmpty() } ?: s.firstPrompt?.trim()?.takeIf { it.isNotEmpty() }

    private val TIME = DateTimeFormatter.ofPattern("HH:mm")
    private val DAY_TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm")

    /**
     * A remembered session ("saved:", no tab) has exited; a working one or one blocked on a question runs; any other
     * (its turn over, or no hook event yet) is idle.
     */
    fun state(s: AgentSession): State = when {
      s.tabId.startsWith("saved:") -> State.EXITED
      s.status == AgentStatus.WORKING -> State.WORKING
      s.status == AgentStatus.WAITING && !s.idleWaiting -> State.BLOCKED
      else -> State.IDLE
    }

    /** [elapsed] for a session that has run: none before its first hook event ("0s" said nothing) and none once it exited. */
    fun elapsedOf(s: AgentSession, now: Long): String? =
      if (s.status == null || state(s) == State.EXITED) null else elapsed(s.startedAt, now)

    /** 45s, 12m, 3h 5m, 2d; null when the start is unknown (<= 0). */
    fun elapsed(startedAt: Long, now: Long): String? {
      if (startedAt <= 0) return null
      val sec = ((now - startedAt) / 1000).coerceAtLeast(0)
      return when {
        sec < 60 -> "${sec}s"
        sec < 3600 -> "${sec / 60}m"
        sec < 86400 -> "${sec / 3600}h ${sec % 3600 / 60}m"
        else -> "${sec / 86400}d"
      }
    }
  }
}
