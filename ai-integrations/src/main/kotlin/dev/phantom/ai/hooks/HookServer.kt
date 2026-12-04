// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.hooks

import dev.phantom.ai.core.rethrowIfCancellation
import dev.phantom.ai.core.bestEffort
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.serviceIfCreated
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.phantom.ai.core.AgentKind
import dev.phantom.ai.core.SessionStore
import dev.phantom.ai.core.Unloading
import dev.phantom.ai.mcp.IdeCodeIndex
import dev.phantom.ai.mcp.IdeEditorBridge
import dev.phantom.ai.mcp.PhantomMcp
import org.jetbrains.annotations.TestOnly
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

fun interface StatuslineListener {
  /** [tabId] from the X-Phantom-Tab-Id header / tabId query (may be null); [body] the raw statusline JSON. */
  fun received(tabId: String?, body: String)
}

/**
 * Loopback-only HTTP server for agent hooks. POST only; every request needs the per-run token header.
 * Routes: /hook/claude, /hook/codex, /statusline/claude, and /mcp ([PhantomMcp], which also takes the token as
 * `Authorization: Bearer`). The tab id comes from the X-Phantom-Tab-Id header or ?tabId=.
 */
@Service(Service.Level.APP)
class HookServer : Disposable {
  val token: String = ByteArray(32).also { SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
  private var server: HttpServer? = null

  /** Listeners on the ports of a former run (a restart or plugin update kept its agents): their hooks still go there. */
  private val adopted = CopyOnWriteArrayList<HttpServer>()

  /** Tokens of a former run, given to agents that a restart or plugin update kept running ([adopt]). */
  private val adoptedTokens = CopyOnWriteArrayList<String>()
  private var executor: java.util.concurrent.ExecutorService? = null
  private var mcpExecutor: java.util.concurrent.ExecutorService? = null
  val statuslineListeners = CopyOnWriteArrayList<StatuslineListener>()
  @Volatile var mcp: PhantomMcp = PhantomMcp(IdeEditorBridge(), IdeCodeIndex(), dev.phantom.ai.mcp.AgentTools::all) { tab -> tab?.takeUnless { Unloading.inProgress }?.let { SessionStore.getInstance().get(it)?.worktree } }
    @TestOnly set

  val port: Int get() = server?.address?.port ?: 0

  @Synchronized
  fun ensureStarted() {
    if (server != null) return
    // the usage widget's poller listens from the moment payloads can come in
    serviceIfCreated<dev.phantom.ai.usage.UsagePoller>()?.listenTo(this)
    val pool = threads("Phantom AI hook server")
    val mcpPool = threads("Phantom AI MCP server")
    executor = pool
    mcpExecutor = mcpPool
    server = listen(0)
  }

  /**
   * Agents kept running across a restart or a plugin update have the former run's port and token in their environment
   * and MCP config, which cannot be changed from outside the process: the server listens on that port too (when it is
   * still free) and accepts that token, so their hooks and MCP calls reach this run.
   */
  @Synchronized
  fun adopt(port: Int, token: String) {
    ensureStarted()
    if (token != this.token && token !in adoptedTokens) adoptedTokens += token
    if (port <= 0 || port == this.port || adopted.any { it.address.port == port }) return
    runCatching { listen(port) }.onSuccess { adopted += it }
  }

  /** The ports this server listens on, its own first. */
  fun ports(): List<Int> = listOf(port) + adopted.map { it.address.port }

  @TestOnly fun accepts(token: String): Boolean = accepted(token)

  private fun listen(port: Int): HttpServer {
    val pool = executor!!
    val mcpPool = mcpExecutor!!
    val s = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0)
    s.createContext("/") { handle(it) }
    // an MCP tool may block for up to a minute (DbAgentTools' runBlocking, a consent dialog through invokeAndWait): MCP
    // calls run on their own threads, so hooks and the status line never wait behind them
    s.createContext("/mcp") { ex ->
      try {
        mcpPool.execute { handle(ex) }
      } catch (ignored: RejectedExecutionException) {
        // the server is stopping: the agent gets a closed connection
        ex.close()
      }
    }
    s.executor = pool
    s.start()
    return s
  }

  private fun threads(name: String) = Executors.newFixedThreadPool(THREADS) { r -> Thread(r, name).apply { isDaemon = true } }

  private class Reply(val code: Int, val json: String? = null)

  private fun handle(ex: HttpExchange) {
    ex.use {
      // the plugin is being unloaded: its services are going, so a late hook (an agent that unload just ended) is refused unread
      val reply = if (Unloading.inProgress) Reply(503) else try { respond(ex) } catch (e: Exception) { rethrowIfCancellation(e); Reply(500) }
      if (reply.json == null) {
        ex.sendResponseHeaders(reply.code, -1)
      } else {
        val bytes = reply.json.toByteArray(StandardCharsets.UTF_8)
        ex.responseHeaders.set("Content-Type", "application/json")
        ex.sendResponseHeaders(reply.code, bytes.size.toLong())
        ex.responseBody.write(bytes)
      }
    }
  }

  private fun respond(ex: HttpExchange): Reply {
    if (ex.requestMethod != "POST") return Reply(405)
    if (!authorized(ex)) return Reply(403)
    val body = String(ex.requestBody.readNBytes(MAX_BODY), StandardCharsets.UTF_8)
    val tabId = ex.requestHeaders.getFirst("X-Phantom-Tab-Id") ?: query(ex, "tabId")
    when (ex.requestURI.path) {
      "/hook/claude" -> hook(AgentKind.CLAUDE, tabId, body)
      "/hook/codex" -> hook(AgentKind.CODEX, tabId, body)
      "/statusline/claude" -> statuslineListeners.forEach { l -> bestEffort { l.received(tabId, body) } }
      "/mcp" -> return mcp.handle(body, tabId)?.let { Reply(200, it) } ?: Reply(202)
      else -> return Reply(404)
    }
    return Reply(204)
  }

  /** The token header, or a bearer token (MCP clients); never a browser page of another origin (DNS rebinding). */
  private fun authorized(ex: HttpExchange): Boolean {
    val origin = ex.requestHeaders.getFirst("Origin")
    if (origin != null && !LOCAL_ORIGIN.matches(origin)) return false
    val given = ex.requestHeaders.getFirst(HookEnv.TOKEN_HEADER)
      ?: ex.requestHeaders.getFirst("Authorization")?.takeIf { it.startsWith("Bearer ") }?.removePrefix("Bearer ")?.trim()
      ?: return false
    return accepted(given)
  }

  private fun accepted(given: String): Boolean = (listOf(token) + adoptedTokens).any {
    MessageDigest.isEqual(given.toByteArray(StandardCharsets.UTF_8), it.toByteArray(StandardCharsets.UTF_8))
  }

  private fun hook(kind: AgentKind, tabId: String?, body: String) {
    val event = HookEventMapper.map(kind, body) ?: return
    if (tabId != null) HookIngest.apply(tabId, kind, event)
  }

  private fun query(ex: HttpExchange, key: String): String? =
    ex.requestURI.rawQuery?.split('&')?.map { it.split('=', limit = 2) }
      ?.firstOrNull { it[0] == key && it.size == 2 }?.get(1)?.let { java.net.URLDecoder.decode(it, StandardCharsets.UTF_8) }

  override fun dispose() {
    server?.stop(0)
    server = null
    adopted.forEach { it.stop(0) }
    adopted.clear()
    executor?.shutdownNow()
    executor = null
    mcpExecutor?.shutdownNow()
    mcpExecutor = null
  }

  companion object {
    private const val MAX_BODY = 4 * 1024 * 1024
    private const val THREADS = 4
    private val LOCAL_ORIGIN = Regex("^https?://(127\\.0\\.0\\.1|localhost|\\[::1])(:\\d+)?$")
    fun getInstance(): HookServer = ApplicationManager.getApplication().getService(HookServer::class.java)
  }
}
