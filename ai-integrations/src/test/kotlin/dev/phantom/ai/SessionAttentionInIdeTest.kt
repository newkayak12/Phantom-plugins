// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import com.intellij.notification.Notification
import com.intellij.notification.Notifications
import com.intellij.openapi.application.ApplicationManager
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.ai.core.AgentKind
import dev.phantom.ai.core.AgentSession
import dev.phantom.ai.core.AgentStatus
import dev.phantom.ai.core.AiState
import dev.phantom.ai.core.Attention
import dev.phantom.ai.core.SessionAttention
import dev.phantom.ai.core.SessionStore

/** A session that starts waiting or finishes is announced once; one that only keeps its status, or a turned-off setting, is not. */
class SessionAttentionInIdeTest : BasePlatformTestCase() {
  private val seen = ArrayList<Notification>()
  private val tab = "attention-tab"

  override fun setUp() {
    super.setUp()
    AiState.getInstance().state.attentionNotifications = true
    ApplicationManager.getApplication().messageBus.connect(testRootDisposable).subscribe(
      Notifications.TOPIC,
      object : Notifications {
        override fun notify(notification: Notification) {
          seen += notification
        }
      },
    )
    SessionStore.getInstance().put(AgentSession(tab, "/repo/feature", AgentKind.CLAUDE, userTitle = "fix login"))
  }

  override fun tearDown() {
    try {
      SessionStore.getInstance().remove(tab)
      AiState.getInstance().state.attentionNotifications = true
    } finally {
      super.tearDown()
    }
  }

  private fun status(status: AgentStatus, idle: Boolean = false) {
    SessionStore.getInstance().update(tab) { it.copy(status = status, idleWaiting = idle, unread = status == AgentStatus.DONE) }
    PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
  }

  fun testRule() {
    assertEquals(Attention.NEEDS_YOU, SessionAttention.attention(AgentStatus.WORKING, AgentStatus.WAITING))
    assertEquals(Attention.NEEDS_YOU, SessionAttention.attention(null, AgentStatus.WAITING))
    assertEquals(Attention.FINISHED, SessionAttention.attention(AgentStatus.WORKING, AgentStatus.DONE))
    assertEquals(Attention.FINISHED, SessionAttention.attention(AgentStatus.WAITING, AgentStatus.DONE))
    assertNull("a restored session that is already done", SessionAttention.attention(null, AgentStatus.DONE))
    assertNull(SessionAttention.attention(AgentStatus.DONE, AgentStatus.DONE))
    assertNull(SessionAttention.attention(AgentStatus.DONE, AgentStatus.WORKING))
  }

  fun testWaitingThenFinished() {
    status(AgentStatus.WORKING)
    assertEmpty(seen)
    status(AgentStatus.WAITING)
    assertEquals(listOf("Claude needs you"), seen.map { it.title })
    assertEquals("feature: fix login", seen.single().content)
    status(AgentStatus.WORKING)
    assertTrue("answered: the balloon goes away", seen.single().isExpired)
    status(AgentStatus.DONE)
    assertEquals(listOf("Claude needs you", "Claude finished"), seen.map { it.title })
  }

  fun testIdlePromptAfterDoneIsNotAnnouncedAgain() {
    status(AgentStatus.WORKING)
    status(AgentStatus.DONE)
    // Claude's idle_prompt: WAITING, but the turn is over
    status(AgentStatus.WAITING, idle = true)
    assertEquals(listOf("Claude finished"), seen.map { it.title })
  }

  fun testTurnedOff() {
    AiState.getInstance().state.attentionNotifications = false
    status(AgentStatus.WORKING)
    status(AgentStatus.WAITING)
    assertEmpty(seen)
  }
}
