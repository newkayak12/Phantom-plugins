// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.sidebar

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.execution.process.CapturingProcessHandler
import dev.phantom.ai.core.AgentKind
import dev.phantom.ai.core.AgentSession
import dev.phantom.ai.core.AgentStatus
import dev.phantom.ai.core.bestEffort
import java.io.File

/**
 * Claude and Codex agents running in Orca's terminals (`orca agent launch`, or started by hand in an Orca pane). Phantom
 * cannot see them otherwise: the hook scripts report only from terminals Phantom started (they need its env), and the
 * agents' PTYs belong to Orca's runtime, which has no attach. So they are listed through Orca's own CLI, which talks to
 * the local Orca runtime only, and shown as sessions with the tab id `orca:<terminal handle>`. Opening one asks Orca to
 * show its tab; a prompt is typed into it with `orca terminal send`.
 */
object OrcaAgents {
  const val PREFIX = "orca:"
  private const val CACHE_MS = 5_000L
  private const val TIMEOUT_MS = 5_000

  @Volatile private var last: List<AgentSession> = emptyList()
  @Volatile private var lastAt = 0L

  fun isOrca(s: AgentSession): Boolean = s.tabId.startsWith(PREFIX)

  fun handle(s: AgentSession): String = s.tabId.removePrefix(PREFIX)

  /** True where the orca CLI is found. */
  val installed: Boolean get() = cli != null

  /** The orca CLI on PATH or in Orca's app bundle; null where Orca is not installed (then nothing is ever run). */
  private val cli: String? by lazy {
    PathEnvironmentVariableUtil.findInPath("orca")?.path
      ?: listOf("/Applications/Orca.app/Contents/Resources/bin/orca", System.getProperty("user.home") + "/Applications/Orca.app/Contents/Resources/bin/orca")
        .firstOrNull { File(it).canExecute() }
  }

  /** The agents of Orca's live terminals, at most [CACHE_MS] old. Runs the CLI: call off the EDT. */
  @Synchronized
  fun sessions(now: Long = System.currentTimeMillis()): List<AgentSession> {
    if (now - lastAt < CACHE_MS) return last
    lastAt = now
    val exe = cli ?: return emptyList()
    val terminals = run(exe, "terminal", "list", "--json") ?: return emptyList<AgentSession>().also { last = it }
    last = bestEffort { parse(terminals, run(exe, "agent", "list", "--json")) }.getOrDefault(emptyList())
    return last
  }

  /** Asks Orca to bring the agent's terminal tab to front. Runs the CLI: call off the EDT. */
  fun show(s: AgentSession): Boolean = cli?.let { run(it, "terminal", "switch", "--terminal", handle(s), "--json") } != null

  /** Types [prompt] into the agent's terminal and presses Enter, as Orca does for an agent prompt. Call off the EDT. */
  fun send(s: AgentSession, prompt: String): Boolean =
    cli?.let { run(it, "terminal", "send", "--terminal", handle(s), "--text", prompt, "--enter", "--json") } != null

  private fun run(exe: String, vararg args: String): String? = bestEffort {
    val out = CapturingProcessHandler(GeneralCommandLine(exe, *args)).runProcess(TIMEOUT_MS)
    out.stdout.takeIf { !out.isTimeout && out.exitCode == 0 }
  }.getOrNull()

  /**
   * Sessions from `orca terminal list --json` (terminals whose agentIdentity is claude or codex, on this machine) with
   * their state from `orca agent list --json` joined by pane (`<tabId>:<leafId>`); no state = launched.
   */
  fun parse(terminalsJson: String, agentsJson: String?): List<AgentSession> {
    val states = HashMap<String, String?>()
    agentsJson?.let { text ->
      bestEffort { JsonParser.parseString(text).asJsonObject.getAsJsonObject("result").getAsJsonArray("agents") }.getOrNull()
        ?.forEach { e ->
          val a = e.asJsonObject
          a.str("paneKey")?.let { states[it] = a.str("state") }
        }
    }
    val terminals = JsonParser.parseString(terminalsJson).asJsonObject.getAsJsonObject("result").getAsJsonArray("terminals")
    return terminals.mapNotNull { e ->
      val t = e.asJsonObject
      val kind = kindOf(t.str("agentIdentity")) ?: return@mapNotNull null
      val host = t.str("executionHostId")
      if (host != null && host != "local") return@mapNotNull null
      val handle = t.str("handle") ?: return@mapNotNull null
      val worktree = t.str("worktreePath") ?: return@mapNotNull null
      val status = statusOf(states["${t.str("tabId")}:${t.str("leafId")}"])
      AgentSession(PREFIX + handle, worktree, kind, status = status, userTitle = t.str("title")?.ifBlank { null }, startedAt = 0)
    }
  }

  private fun kindOf(identity: String?): AgentKind? = when (identity) {
    "claude" -> AgentKind.CLAUDE
    "codex" -> AgentKind.CODEX
    else -> null
  }

  /** Orca's agent state; blocked and waiting both mean it needs a person. */
  private fun statusOf(state: String?): AgentStatus? = when (state) {
    "working" -> AgentStatus.WORKING
    "blocked", "waiting" -> AgentStatus.WAITING
    "done" -> AgentStatus.DONE
    else -> null
  }

  private fun JsonObject.str(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive }?.asString
}
