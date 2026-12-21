// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.execution.ProgramRunnerUtil
import com.intellij.execution.RunManager
import com.intellij.execution.configurations.RunProfile
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RunnerSettings
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.remote.RemoteConfiguration
import com.intellij.execution.remote.RemoteConfigurationType
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.runners.GenericProgramRunner
import com.intellij.execution.runners.RunContentBuilder
import com.intellij.execution.ui.RunContentDescriptor
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project

/**
 * Lets Debug start an Android App configuration: the launch console is shown like a run, and the state then opens a
 * Remote JVM Debug session of its own once the app waits for the debugger.
 */
class AndroidDebugRunner : GenericProgramRunner<RunnerSettings>() {
  override fun getRunnerId() = "PhantomAndroidDebug"

  override fun canRun(executorId: String, profile: RunProfile) =
    executorId == DefaultDebugExecutor.EXECUTOR_ID && profile is AndroidRunConfiguration

  override fun doExecute(state: RunProfileState, environment: ExecutionEnvironment): RunContentDescriptor? =
    state.execute(environment.executor, this)?.let { RunContentBuilder(it, environment).showRunContent(environment.contentToReuse) }
}

/** Registered with the runner only when the Java plugin is there (android-java.xml), so these classes load only then. */
object JdwpAttach {
  fun attach(project: Project, packageName: String, port: Int) {
    ApplicationManager.getApplication().invokeLater({
      val settings = RunManager.getInstance(project).createConfiguration("$packageName (Android)", RemoteConfigurationType::class.java)
      (settings.configuration as RemoteConfiguration).apply {
        HOST = "localhost"
        PORT = port.toString()
        SERVER_MODE = false
        USE_SOCKET_TRANSPORT = true
      }
      ProgramRunnerUtil.executeConfiguration(settings, DefaultDebugExecutor.getDebugExecutorInstance())
    }, project.disposed)
  }
}
