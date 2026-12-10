// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
// Modified by Phantom contributors, 2026; see the Git history of https://github.com/newkayak12/Phantom-plugins.
package dev.phantom.terminal.java.backend

import dev.phantom.terminal.java.shared.JavaTerminalBundle
import dev.phantom.terminal.java.shared.JavaTerminalSettings
import dev.phantom.terminal.java.shared.JavaTerminalSettingsListener
import com.intellij.openapi.Disposable
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.KeyWithDefaultValue
import com.intellij.platform.backend.workspace.workspaceModel
import com.intellij.platform.rpc.topics.broadcast
import com.intellij.platform.workspace.jps.entities.ProjectSettingsEntity
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.annotations.TestOnly
import org.jetbrains.plugins.terminal.TerminalEnvironmentChanged

/** Key being set only when a user clicks on the `Configure JDK...` inlay from [NoJavaExecutableFilter] */
internal val SHOULD_DISPLAY_NOTIFICATION: Key<Boolean> = KeyWithDefaultValue.create("JAVA_TERMINAL_SHOULD_DISPLAY_NOTIFICATION", false)

@Service(Service.Level.PROJECT)
internal class JavaTerminalSettingsReloadNotifier(
  private val project: Project,
  private val scope: CoroutineScope,
) : Disposable {
  companion object {
    fun getInstance(project: Project): JavaTerminalSettingsReloadNotifier = project.service<JavaTerminalSettingsReloadNotifier>()
  }

  private val listener = JavaTerminalSettingsListener {
    notifyTopic()
  }

  // phantom-idea: subscribed by JdkCustomizer when the project's first terminal starts, not by a postStartupActivity, so a
  // project without a terminal does not collect every workspace model event; a second terminal finds it subscribed.
  private val subscribed = AtomicBoolean()

  @get:TestOnly
  internal val isSubscribed: Boolean get() = subscribed.get()

  fun subscribe() {
    if (!subscribed.compareAndSet(false, true)) return
    JavaTerminalSettings.instance.addListener(listener)
    scope.launch {
      project.workspaceModel.eventLog.collect { event ->
        if (project.getUserData(SHOULD_DISPLAY_NOTIFICATION) != true) return@collect
        if (!JavaTerminalSettings.instance.overrideJavaHome) return@collect

        val changes = event.getChanges(ProjectSettingsEntity::class.java)
        if (changes.isEmpty()) return@collect

        val oldEntity = changes.first().oldEntity
        val newEntity = changes.first().newEntity
        if (oldEntity?.projectSdk?.presentableName == newEntity?.projectSdk?.presentableName) return@collect

        notifyTopic()
      }
    }
  }

  private fun notifyTopic() {
    TerminalEnvironmentChanged.TOPIC.broadcast(project,
                                               TerminalEnvironmentChanged.EnvironmentChange(JavaTerminalBundle.message("environment.changed.type")))
    project.putUserData(SHOULD_DISPLAY_NOTIFICATION, false)
  }

  override fun dispose() {
    JavaTerminalSettings.instance.removeListener(listener)
  }
}
