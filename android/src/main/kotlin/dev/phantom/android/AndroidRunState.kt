// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.execution.DefaultExecutionResult
import com.intellij.execution.ExecutionException
import com.intellij.execution.ExecutionResult
import com.intellij.execution.Executor
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.filters.TextConsoleBuilderFactory
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.execution.runners.ProgramRunner
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.externalSystem.model.ProjectSystemId
import com.intellij.openapi.externalSystem.model.execution.ExternalSystemTaskExecutionSettings
import com.intellij.openapi.externalSystem.service.execution.ProgressExecutionMode
import com.intellij.openapi.externalSystem.task.TaskCallback
import com.intellij.openapi.externalSystem.util.ExternalSystemUtil
import com.intellij.openapi.project.Project
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

/**
 * Installs the variant with the platform's Gradle task runner (its output goes to the Run tool window as for any Gradle
 * task), then starts the launcher activity with adb. The console of this configuration reports each step.
 */
class AndroidRunState(
  private val project: Project,
  private val modulePath: String,
  private val variant: String,
  private val serial: String?,
  private val executor: Executor,
) : RunProfileState {
  override fun execute(executor: Executor, runner: ProgramRunner<*>): ExecutionResult {
    val sdk = AndroidSettings.sdk(project) ?: throw ExecutionException(AndroidBundle.message("status.no.sdk"))
    val base = project.basePath?.let(Path::of) ?: throw ExecutionException(AndroidBundle.message("run.no.project"))
    val handler = LaunchHandler()
    val console = TextConsoleBuilderFactory.getInstance().createBuilder(project).console
    console.attachToProcess(handler)
    handler.startNotify()
    ApplicationManager.getApplication().executeOnPooledThread {
      val result = runCatching { launch(sdk, base, handler) }
      result.exceptionOrNull()?.let { handler.print(it.message.orEmpty(), error = true) }
      handler.finish(if (result.isSuccess) 0 else 1)
    }
    return DefaultExecutionResult(console, handler)
  }

  private fun launch(sdk: Path, base: Path, handler: LaunchHandler) {
    val adb = AndroidSdk.adb(sdk)
    val device = AndroidLaunch.chooseDevice(AdbOutput.parseDevices(SdkTools.run(adb, "devices", "-l").stdout), serial)
      ?: fail("run.no.device")
    val task = AndroidLaunch.installTask(modulePath, variant)
    handler.print(AndroidBundle.message("run.step.install", task, device.serial))
    if (!runGradle(base, task, device.serial)) fail("run.install.failed", task)
    val manifest = AndroidLaunch.mergedManifest(AndroidLaunch.moduleDir(base, modulePath), variant)
      ?: fail("run.no.manifest", variant)
    val target = AndroidLaunch.launchTarget(Files.readString(manifest)) ?: fail("run.no.launcher", manifest)
    handler.print(AndroidBundle.message("run.step.start", target.component))
    val started = SdkTools.run(adb, *AndroidLaunch.amStartArgs(device.serial, target, debug).toTypedArray())
    handler.print(started.stdout + started.stderr)
    if (started.exitCode != 0 || started.stdout.contains("Error")) fail("run.start.failed", target.component)
    if (debug) attachDebugger(adb, device.serial, target, handler)
  }

  /**
   * am start -D holds the app until a debugger attaches; the platform's Remote JVM Debug configuration attaches to the
   * port adb forwards to the process's JDWP endpoint, as Android Studio does through its own ddmlib connection.
   */
  private fun attachDebugger(adb: Path, serial: String, target: LaunchTarget, handler: LaunchHandler) {
    val pid = (1..PID_ATTEMPTS).firstNotNullOfOrNull {
      SdkTools.run(adb, "-s", serial, "shell", "pidof", "-s", target.packageName).stdout.trim().toIntOrNull()
        ?: null.also { Thread.sleep(PID_WAIT_MS) }
    } ?: fail("status.not.running", target.packageName)
    val forward = SdkTools.run(adb, *AndroidLaunch.forwardArgs(serial, pid).toTypedArray())
    val port = AndroidLaunch.forwardedPort(forward.stdout) ?: fail("run.forward.failed", (forward.stdout + forward.stderr).trim())
    handler.print(AndroidBundle.message("run.step.attach", pid, port))
    JdwpAttach.attach(project, target.packageName, port)
  }

  private val debug get() = executor.id == DefaultDebugExecutor.EXECUTOR_ID

  /** ANDROID_SERIAL makes the install task pick the device this run chose when several are connected. */
  private fun runGradle(base: Path, task: String, serial: String): Boolean {
    val settings = ExternalSystemTaskExecutionSettings().apply {
      externalProjectPath = base.toString()
      taskNames = listOf(task)
      externalSystemIdString = GRADLE.id
      env = mapOf("ANDROID_SERIAL" to serial)
    }
    val done = CompletableFuture<Boolean>()
    ExternalSystemUtil.runTask(
      settings, DefaultRunExecutor.EXECUTOR_ID, project, GRADLE,
      object : TaskCallback {
        override fun onSuccess() {
          done.complete(true)
        }

        override fun onFailure() {
          done.complete(false)
        }
      },
      ProgressExecutionMode.IN_BACKGROUND_ASYNC,
    )
    return done.get()
  }

  private fun fail(key: String, vararg params: Any): Nothing = throw ExecutionException(AndroidBundle.message(key, *params))

  companion object {
    /** The Gradle plugin's system id; referring to it by name keeps this plugin free of a compile dependency on Gradle. */
    private val GRADLE = ProjectSystemId("GRADLE")
    private const val PID_ATTEMPTS = 20
    private const val PID_WAIT_MS = 500L
  }
}

/** Stands for the launch steps in the console; it ends when the app has been started. */
class LaunchHandler : ProcessHandler() {
  fun print(text: String, error: Boolean = false) {
    if (text.isBlank()) return
    notifyTextAvailable(text.trimEnd() + "\n", if (error) ProcessOutputTypes.STDERR else ProcessOutputTypes.STDOUT)
  }

  fun finish(exitCode: Int) = notifyProcessTerminated(exitCode)

  override fun destroyProcessImpl() = notifyProcessTerminated(0)

  override fun detachProcessImpl() = notifyProcessDetached()

  override fun detachIsDefault() = false

  override fun getProcessInput(): OutputStream? = null
}
