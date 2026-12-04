// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.ai.hooks.HookEnv
import dev.phantom.ai.hooks.HookServer
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI

/** Agents a restart kept running still post to the former run's port with its token; the new server answers them. */
class HookServerAdoptInIdeTest : BasePlatformTestCase() {
  private fun post(port: Int, token: String): Int {
    val c = URI("http://127.0.0.1:$port/hook/claude").toURL().openConnection() as HttpURLConnection
    c.requestMethod = "POST"
    c.doOutput = true
    c.setRequestProperty(HookEnv.TOKEN_HEADER, token)
    c.outputStream.use { it.write("{}".toByteArray()) }
    return c.responseCode.also { c.disconnect() }
  }

  fun testAdoptedPortAndTokenReachTheServer() {
    val server = HookServer()
    try {
      server.ensureStarted()
      val old = ServerSocket(0).use { it.localPort }
      assertEquals(403, post(server.port, "former-token"))

      server.adopt(old, "former-token")
      assertEquals(listOf(server.port, old), server.ports())
      assertEquals(204, post(old, "former-token"))
      assertEquals(204, post(server.port, "former-token"))
      assertEquals(204, post(old, server.token))
      assertEquals(403, post(old, "wrong"))

      server.adopt(old, "former-token")
      assertEquals("adopting twice listens once", 2, server.ports().size)
    } finally {
      server.dispose()
    }
  }

  fun testTakenPortStillAcceptsTheToken() {
    val server = HookServer()
    try {
      ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { busy ->
        server.adopt(busy.localPort, "former-token")
        assertEquals(listOf(server.port), server.ports())
        assertTrue(server.accepts("former-token"))
      }
    } finally {
      server.dispose()
    }
  }
}
