// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.execution.DefaultExecutionResult
import com.intellij.execution.ExecutionResult
import com.intellij.execution.Executor
import com.intellij.execution.runners.ProgramRunner
import com.intellij.execution.testframework.sm.SMTestRunnerConnectionUtil
import dev.phantom.swift.run.SwiftTestConsoleProperties
import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.configurations.SimpleConfigurationType
import com.intellij.execution.process.KillableColoredProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessTerminatedListener
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.icons.AllIcons
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.NotNullLazyValue
import com.intellij.openapi.util.SystemInfo
import com.redhat.devtools.lsp4ij.dap.DebugAdapterManager
import com.redhat.devtools.lsp4ij.dap.configurations.DAPRunConfigurationBase
import com.redhat.devtools.lsp4ij.dap.configurations.DAPRunConfigurationOptionsBase
import com.redhat.devtools.lsp4ij.dap.definitions.DebugAdapterServerDefinition
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.debug.LldbDapDescriptorFactory
import java.io.File

// A DAP options base, so that LSP4IJ's debug session takes these options for the simulator lldb-dap descriptor
class SimulatorRunConfigurationOptions : DAPRunConfigurationOptionsBase() {
  /** An .xcodeproj or .xcworkspace; empty: the one xcodebuild finds in the project directory. */
  var container by string()
  var scheme by string()
  var deviceUdid by string()

  /** [deviceUdid] is a physical device: built with automatic signing as set in Xcode, run and debugged through devicectl. */
  var physicalDevice by property(false)

  /** Only runs xcodebuild build, as Xcode's Product | Build: no install or launch. */
  var buildOnly by property(false)

  /** Runs xcodebuild test instead, with the results in the test tree. */
  var test by property(false)

  /** Space-separated -only-testing values (Target, Target/Class or Target/Class/method); empty: all tests of the scheme. */
  var onlyTesting by string()
}

class SimulatorConfigurationType : SimpleConfigurationType(
  "PhantomSwiftSimulator",
  SwiftBundle.message("simulator.run.name"),
  SwiftBundle.message("simulator.run.description"),
  NotNullLazyValue.createValue { AllIcons.Nodes.Deploy },
) {
  override fun createTemplateConfiguration(project: Project): RunConfiguration = SimulatorRunConfiguration(project, this, "iOS")

  override fun getOptionsClass(): Class<SimulatorRunConfigurationOptions> = SimulatorRunConfigurationOptions::class.java
}

/**
 * Builds a scheme with xcodebuild for the chosen simulator (a connected device: see run-app.sh), boots it, installs the app with simctl and launches it with
 * --console-pty, so the app's stdout and stderr show in the run console until it exits or the run is stopped. Debug does
 * the same, but launches the app waiting for a debugger and attaches lldb-dap to it (see [dev.phantom.swift.debug.SimulatorDapDescriptor]).
 */
class SimulatorRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) :
  DAPRunConfigurationBase<SimulatorRunConfigurationOptions>(project, factory, name) {
  public override fun getOptions(): SimulatorRunConfigurationOptions = super.getOptions() as SimulatorRunConfigurationOptions

  override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = SimulatorSettingsEditor(project)

  public override fun getDebugAdapterServer(): DebugAdapterServerDefinition? =
    DebugAdapterManager.getInstance().getDebugAdapterServerById(LldbDapDescriptorFactory.ID)

  // LSP4IJ's debug runner takes only Debug, and only of a run that launches the app; Run stays with the platform's runner
  override fun canRun(executorId: String): Boolean =
    executorId == DefaultDebugExecutor.EXECUTOR_ID && SystemInfo.isMac && !options.buildOnly && !options.test

  override fun checkConfiguration() {
    val error = when {
      !SystemInfo.isMac -> "simulator.error.mac"
      options.scheme.isNullOrBlank() -> "simulator.error.scheme"
      options.deviceUdid.isNullOrBlank() -> "simulator.error.device"
      else -> return
    }
    throw RuntimeConfigurationError(SwiftBundle.message(error))
  }

  /** [debug]: lldb-dap and the file for the LLDB attach command, to start the app under the debugger instead of running it. */
  internal fun commandLine(debug: List<String> = emptyList()): GeneralCommandLine {
    val container = options.container?.trim().orEmpty()
    val kind = when {
      container.endsWith(".xcworkspace") -> "-workspace"
      container.isNotEmpty() -> "-project"
      else -> ""
    }
    // The positional parameters carry the values, so that no name or path is read as shell syntax
    val script = javaClass.getResource("/simulator/run-app.sh")!!.readText()
    val mode = when {
      options.test -> "test"
      options.buildOnly -> "build-only"
      debug.isNotEmpty() -> "debug"
      else -> ""
    }
    val onlyTesting = if (options.test) options.onlyTesting.orEmpty().split(' ').filter { it.isNotBlank() }.map { "-only-testing:$it" } else emptyList()
    val destination = (if (options.physicalDevice) "device:" else "") + options.deviceUdid.orEmpty()
    val arguments = listOf(options.scheme.orEmpty(), destination, kind, container, mode) + debug + onlyTesting
    return GeneralCommandLine(listOf("/bin/sh", "-c", script, "sh") + arguments)
      .withWorkingDirectory(File(project.basePath.orEmpty()).toPath())
      .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
      .withEnvironment(
        mapOf(
          "PHANTOM_SIGNING_HELP" to SwiftBundle.message("device.error.signing"),
          "PHANTOM_NO_CONSOLE" to SwiftBundle.message("device.noConsole"),
          "PHANTOM_NO_APP" to SwiftBundle.message("simulator.error.noApp", options.scheme.orEmpty()),
          "PHANTOM_APP_METADATA_FAILED" to SwiftBundle.message("simulator.error.appMetadata"),
          "PHANTOM_INSTALL_FAILED" to SwiftBundle.message("simulator.error.install"),
          "PHANTOM_SIMULATOR_WINDOW_FAILED" to SwiftBundle.message("simulator.error.window"),
        ),
      )
  }

  override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState? =
    if (executor.id != DefaultRunExecutor.EXECUTOR_ID) super.getState(executor, environment) else object : CommandLineState(environment) {
      init {
        addConsoleFilters(XcodebuildOutputFilter(project))
      }

      override fun startProcess(): ProcessHandler = KillableColoredProcessHandler(commandLine()).also { ProcessTerminatedListener.attach(it) }

      // xcodebuild test shows its results in the test tree, as Xcode's test navigator
      override fun execute(executor: Executor, runner: ProgramRunner<*>): ExecutionResult {
        if (!options.test) return super.execute(executor, runner)
        val handler = startProcess()
        val properties = SwiftTestConsoleProperties(this@SimulatorRunConfiguration, executor)
        val console = SMTestRunnerConnectionUtil.createAndAttachConsole(SwiftTestConsoleProperties.FRAMEWORK, handler, properties)
        return DefaultExecutionResult(console, handler)
      }
    }
}
