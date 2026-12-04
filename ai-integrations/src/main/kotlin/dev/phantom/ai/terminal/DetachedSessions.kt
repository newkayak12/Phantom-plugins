// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.terminal

import com.intellij.ide.AppLifecycleListener
import com.intellij.ide.plugins.DynamicPluginListener
import com.intellij.ide.plugins.IdeaPluginDescriptor
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.EDT
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.components.serviceIfCreated
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.util.ShutDownTracker
import dev.phantom.ai.core.AgentSession
import dev.phantom.ai.core.SessionStore
import dev.phantom.ai.core.Unloading
import dev.phantom.ai.core.bestEffort
import dev.phantom.ai.hooks.HookServer
import dev.phantom.ai.mcp.McpConfigFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.annotations.TestOnly
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Agents whose project window closed keep running in tmux ([dev.phantom.ai.core.AgentSession.detached]) until a window
 * reattaches them. Quitting the IDE or disabling this plugin ends them: no tmux session this IDE started outlives it. A
 * restart or an update of this plugin keeps them ([Ending.keeps]): they are written to [KeptSessions] and come back
 * detached in the next start or load, for their windows to reattach; a later real quit ends those no window took back.
 */
object DetachedSessions {
  const val PLUGIN_ID = "dev.phantom.ai"

  private val shutdownHooked = AtomicBoolean()
  private val shutdownTask = Runnable { endOnShutdown() }
  private val LOG = logger<DetachedSessions>()

  /** Set when the IDE is about to restart: the JVM shutdown then ends only the sessions not written to [keptFile]. */
  @Volatile private var restarting = false

  /** The kept sessions were read back once in this run of the plugin. */
  private val restored = AtomicBoolean()

  @Volatile var keptFile: Path? = null
    @TestOnly set

  private fun keptFile(): Path = keptFile ?: KeptSessions.defaultFile()

  private fun keptNames(): Set<String> = bestEffort { KeptSessions.read(keptFile()).mapNotNull { it.tmuxSession }.toSet() }.getOrDefault(emptySet())

  /** The tmux sessions this IDE started and has not ended, attached or detached: only these are ever ended at once. */
  private val owned: MutableSet<String> = ConcurrentHashMap.newKeySet()

  /** The scheduled tasks of open tabs (binding a hook-less session's file): cancelled when the plugin unloads. */
  private val tasks: MutableSet<Future<*>> = ConcurrentHashMap.newKeySet()

  /** [name] is a tmux session this IDE started. */
  fun own(name: String) {
    owned += name
  }

  /** [name] has ended (its tab closed, or tmux said it is gone). */
  fun disown(name: String) {
    owned -= name
  }

  /** Keeps [future] to cancel on unload; false (and it is cancelled now) when the plugin is already unloading. */
  fun track(future: Future<*>): Boolean {
    if (unloading()) {
      future.cancel(false)
      return false
    }
    tasks += future
    return true
  }

  fun untrack(future: Future<*>) {
    tasks -= future
  }

  /** Ends every tmux session this IDE started, at once and bounded. */
  internal fun killOwned() {
    end(Ending.QUIT, emptySet())
  }

  /** Ends the sessions [ending] does not keep ([Ending.toEnd]); [kept] are those written for the next start or load. */
  private fun end(ending: Ending, kept: Set<String>) {
    val names = owned.toList()
    owned.removeAll(names.toSet())
    val toEnd = ending.toEnd(names, kept)
    if (toEnd.isNotEmpty()) Tmux.sessions.killAll(toEnd)
  }

  /** The JVM shuts down: a restart keeps what [keepForRestart] wrote, a quit ends everything (leftovers of a former restart too). */
  private fun endOnShutdown() {
    if (restarting) {
      end(Ending.RESTART, keptNames())
    } else {
      end(Ending.QUIT, keptNames())
      bestEffort { java.nio.file.Files.deleteIfExists(keptFile()) }
    }
  }

  /**
   * The IDE is about to close ([AppLifecycleListener.appWillBeClosed]), projects still open. A restart writes the agents
   * running in tmux with their windows; a quit ends the ones a former restart kept that no window took back (the owned
   * ones end in the JVM shutdown).
   */
  fun appClosing(isRestart: Boolean) {
    if (unloading()) return
    restarting = false
    if (isRestart) {
      bestEffort { KeptSessions.write(keptFile(), keepable(), endpoint()) }
        .onSuccess { restarting = true }
        .onFailure { LOG.warn("keeping the agent sessions for the restart failed; they end with the IDE", it) }
    } else {
      bestEffort {
        val left = keptNames() - owned
        if (left.isNotEmpty()) Tmux.sessions.killAll(left)
        java.nio.file.Files.deleteIfExists(keptFile())
      }
    }
  }

  /** The running hook server's endpoint, which the kept agents were given; null when it never started. */
  private fun endpoint(): KeptSessions.Endpoint? =
    serviceIfCreated<HookServer>()?.takeIf { it.port > 0 }?.let { KeptSessions.Endpoint(it.port, it.token) }

  /** The sessions running in tmux, each detached from the window it shows in (or detached from already). */
  private fun keepable(): List<AgentSession> {
    val windows = HashMap<String, String>()
    for (project in ProjectManager.getInstance().openProjects) {
      if (project.isDisposed) continue
      val base = project.basePath ?: continue
      AgentTabsHost.getInstance(project).tabs().forEach { windows[it.id] = base }
    }
    return SessionStore.getInstance().all().filter { it.tmuxSession != null }.mapNotNull { s ->
      if (s.detached) s else windows[s.tabId]?.let { s.copy(detached = true, detachedFrom = it) }
    }
  }

  /**
   * Once per run of this plugin, before a window looks for its detached agents: the sessions a restart or an update kept
   * come back into the store, detached, owned again (a real quit ends them). Windows check with tmux which still run.
   */
  fun restoreKept() {
    if (!restored.compareAndSet(false, true)) return
    val file = keptFile()
    if (!java.nio.file.Files.exists(file)) return
    val kept = bestEffort { KeptSessions.read(file) }.getOrDefault(emptyList())
    val endpoint = bestEffort { KeptSessions.endpoint(file) }.getOrNull()
    bestEffort { java.nio.file.Files.deleteIfExists(file) }
    // the kept agents' hooks and MCP links name the former run's port and token: this run answers them too
    if (kept.isNotEmpty() && endpoint != null) {
      bestEffort { HookServer.getInstance().adopt(endpoint.port, endpoint.token) }
        .onFailure { LOG.warn("the kept agents' hook endpoint could not be taken over; their status stops updating", it) }
    }
    val store = SessionStore.getInstance()
    for (s in kept) {
      if (store.get(s.tabId) != null) continue
      store.put(s)
      s.tmuxSession?.let(::own)
    }
    if (kept.isNotEmpty()) hookShutdown()
  }

  /**
   * Whether the IDE is quitting. Read live from the application: a quit cancelled (a project refusing to close, a
   * dialog answered No) resets it, so windows closed afterwards detach again.
   */
  fun exiting(): Boolean = ApplicationManager.getApplication()?.isExitInProgress == true

  /** Whether this plugin is being unloaded (disabled or updated without a restart). */
  fun unloading(): Boolean = Unloading.inProgress

  /** Whether a closing project window may leave its agents running: not while the IDE quits or the plugin unloads. */
  fun mayDetach(): Boolean = !exiting() && !unloading()

  /**
   * Called once an agent runs in tmux: the JVM's shutdown (the quit is certain by then) ends Phantom's tmux server,
   * attached and detached agents alike. Not in unit tests, which must never touch a real tmux server.
   */
  fun hookShutdown() {
    // never after unload: the task would keep this plugin's classes referenced
    if (unloading() || ApplicationManager.getApplication()?.isUnitTestMode != false) return
    if (shutdownHooked.compareAndSet(false, true)) ShutDownTracker.getInstance().registerShutdownTask(shutdownTask)
  }

  /**
   * This plugin is unloading (its services still answer): everything the tabs would do when disposed is done here, as
   * they will run with the classloader going and must look nothing up. Tasks are cancelled, hook-less sessions get their
   * file bound for a later resume, every tmux session this IDE started ends (attached and detached alike), and every
   * session leaves the store with its MCP config. The shutdown hook goes too.
   */
  fun unload(isUpdate: Boolean = false) {
    Unloading.start()
    if (shutdownHooked.compareAndSet(true, false)) ShutDownTracker.getInstance().unregisterShutdownTask(shutdownTask)
    tasks.forEach { it.cancel(false) }
    tasks.clear()
    bestEffort {
      ProjectManager.getInstance().openProjects.firstOrNull { !it.isDisposed }?.let { AgentTerminalService.getInstance(it).bindOpenSessions() }
    }
    var kept = emptySet<String>()
    if (isUpdate) {
      bestEffort { keepable().also { KeptSessions.write(keptFile(), it, endpoint()) }.mapNotNull { it.tmuxSession }.toSet() }
        .onSuccess { kept = it }
        .onFailure { LOG.warn("keeping the agent sessions for the update failed; they end with the plugin", it) }
      end(Ending.UPDATE, kept)
    } else {
      end(Ending.DISABLE, keptNames())
      bestEffort { java.nio.file.Files.deleteIfExists(keptFile()) }
    }
    val store = SessionStore.getInstance()
    store.all().forEach { McpConfigFiles.delete(it.tabId) }
    store.clearSilently()
  }

  /** The sessions of [sessions] that detached from the window of the project at [basePath]. */
  fun detachedFrom(sessions: Collection<AgentSession>, basePath: String): List<AgentSession> {
    // no file system lookup while nothing is detached (always so when the IDE starts)
    if (sessions.none { it.detached }) return emptyList()
    val base = normalize(basePath)
    return sessions.filter { s -> s.detached && s.detachedFrom?.let { normalize(it) == base } == true }
  }

  /** [path] comparable to another: its real path when it exists, else normalized. */
  fun normalize(path: String): Path {
    val p = Path.of(path)
    return runCatching { p.toRealPath() }.getOrElse { p.toAbsolutePath().normalize() }
  }

  @TestOnly fun resetUnloading() {
    Unloading.reset()
    restored.set(false)
    restarting = false
  }

  @TestOnly fun owned(): Set<String> = owned.toSet()

  @TestOnly fun resetOwned() {
    owned.clear()
  }

  @TestOnly fun liveTasks(): Int = tasks.count { !it.isDone }
}

/**
 * Unloading this plugin ends its agents ([DetachedSessions.unload]) before the projects' tabs are disposed, unless it is
 * updated: then the updated plugin, once loaded, reattaches them to the open windows.
 */
class DetachedSessionsUnload : DynamicPluginListener {
  override fun beforePluginUnload(pluginDescriptor: IdeaPluginDescriptor, isUpdate: Boolean) {
    if (pluginDescriptor.pluginId.idString == DetachedSessions.PLUGIN_ID) DetachedSessions.unload(isUpdate)
  }

  override fun pluginLoaded(pluginDescriptor: IdeaPluginDescriptor) {
    if (pluginDescriptor.pluginId.idString != DetachedSessions.PLUGIN_ID) return
    val app = ApplicationManager.getApplication()
    // open windows ran their startup activities before this plugin loaded: each looks for its kept agents now, tmux off the EDT
    app.executeOnPooledThread {
      DetachedSessions.restoreKept()
      for (project in ProjectManager.getInstance().openProjects) {
        val base = project.basePath ?: continue
        if (project.isDisposed || DetachedSessions.detachedFrom(SessionStore.getInstance().all(), base).isEmpty()) continue
        val service = AgentTerminalService.getInstance(project)
        val live = service.liveDetached(base)
        if (live.isNotEmpty()) app.invokeLater({ service.reattachDetached(live) }, project.disposed)
      }
    }
  }
}

/** A restart keeps the agents running in tmux; a quit ends them ([DetachedSessions.appClosing]). */
class DetachedSessionsLifecycle : AppLifecycleListener {
  override fun appWillBeClosed(isRestart: Boolean) {
    DetachedSessions.appClosing(isRestart)
  }
}

/**
 * A project window opens: the agents that detached from a window of this project come back as tabs, without taking the
 * focus. Only the session store is looked at until there is one: the terminal service and the EDT are left alone at startup.
 * tmux is asked which still run before the EDT: it runs a process per session, waiting up to seconds.
 */
class DetachedSessionsStartup : ProjectActivity {
  override suspend fun execute(project: Project) {
    val base = project.basePath ?: return
    DetachedSessions.restoreKept()
    if (DetachedSessions.detachedFrom(SessionStore.getInstance().all(), base).isEmpty()) return
    val service = AgentTerminalService.getInstance(project)
    val live = withContext(Dispatchers.IO) { service.liveDetached(base) }
    if (live.isEmpty()) return
    withContext(Dispatchers.EDT) {
      if (!project.isDisposed) service.reattachDetached(live)
    }
  }
}
