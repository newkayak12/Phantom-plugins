// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.terminal

import com.intellij.ide.BrowserUtil
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.project.Project
import dev.phantom.ai.core.AiNotify
import dev.phantom.ai.core.AiState
import dev.phantom.ai.core.PhantomAiBundle
import dev.phantom.ai.core.bestEffort
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Tells the user once per IDE run, when an agent session starts in an IDE tab without tmux, that tmux keeps agent sessions
 * running after the IDE closes. Without it the agent runs in the plain shell and ends with the IDE.
 */
object TmuxHint {
  const val INSTALL_URL = "https://github.com/tmux/tmux/wiki/Installing"
  private val offered = AtomicBoolean(false)

  internal fun shouldOffer(): Boolean = !offered.get() && !AiState.getInstance().state.tmuxHintDeclined && Tmux.binary() == null

  fun offer(project: Project) {
    if (!shouldOffer() || !offered.compareAndSet(false, true)) return
    bestEffort {
      NotificationGroupManager.getInstance().getNotificationGroup(AiNotify.GROUP)
        .createNotification(PhantomAiBundle.message("tmux.hint.text"), NotificationType.INFORMATION)
        .addAction(NotificationAction.createSimpleExpiring(PhantomAiBundle.message("tmux.hint.install")) { install() })
        .addAction(NotificationAction.createSimpleExpiring(PhantomAiBundle.message("tmux.hint.never")) { decline() })
        .notify(project)
    }
  }

  /** Homebrew installs it off screen, as a new terminal already does; without Homebrew the tmux install guide opens. */
  private fun install() {
    Tmux.brew()?.let(Tmux::installInBackground) ?: BrowserUtil.browse(INSTALL_URL)
  }

  internal fun decline() {
    AiState.getInstance().state.tmuxHintDeclined = true
  }

  /** Lets the next session start offer it again, for tests. */
  internal fun resetForTests() {
    offered.set(false)
  }
}
