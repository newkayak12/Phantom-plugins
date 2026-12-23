// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.execution.Executor
import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.configurations.SimpleConfigurationType
import com.intellij.execution.process.KillableColoredProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessTerminatedListener
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.icons.AllIcons
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.NotNullLazyValue
import com.intellij.openapi.util.SystemInfo
import dev.phantom.swift.SwiftBundle
import java.io.File

class SimulatorRunConfigurationOptions : RunConfigurationOptions() {
  /** An .xcodeproj or .xcworkspace; empty: the one xcodebuild finds in the project directory. */
  var container by string()
  var scheme by string()
  var deviceUdid by string()

  /** Only runs xcodebuild build, as Xcode's Product | Build: no install or launch. */
  var buildOnly by property(false)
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
 * Builds a scheme with xcodebuild for the chosen simulator, boots it, installs the app with simctl and launches it with
 * --console-pty, so the app's stdout and stderr show in the run console until it exits or the run is stopped.
 */
class SimulatorRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) :
  RunConfigurationBase<SimulatorRunConfigurationOptions>(project, factory, name) {
  public override fun getOptions(): SimulatorRunConfigurationOptions = super.getOptions() as SimulatorRunConfigurationOptions

  override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = SimulatorSettingsEditor(project)

  override fun checkConfiguration() {
    val error = when {
      !SystemInfo.isMac -> "simulator.error.mac"
      options.scheme.isNullOrBlank() -> "simulator.error.scheme"
      options.deviceUdid.isNullOrBlank() -> "simulator.error.device"
      else -> return
    }
    throw RuntimeConfigurationError(SwiftBundle.message(error))
  }

  internal fun commandLine(): GeneralCommandLine {
    val container = options.container?.trim().orEmpty()
    val kind = when {
      container.endsWith(".xcworkspace") -> "-workspace"
      container.isNotEmpty() -> "-project"
      else -> ""
    }
    // The positional parameters carry the values, so that no name or path is read as shell syntax
    val script = javaClass.getResource("/simulator/run-app.sh")!!.readText()
    val buildOnly = if (options.buildOnly) "build-only" else ""
    return GeneralCommandLine("/bin/sh", "-c", script, "sh", options.scheme.orEmpty(), options.deviceUdid.orEmpty(), kind, container, buildOnly)
      .withWorkingDirectory(File(project.basePath.orEmpty()).toPath())
      .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
  }

  override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState =
    object : CommandLineState(environment) {
      init {
        addConsoleFilters(XcodebuildOutputFilter(project))
      }

      override fun startProcess(): ProcessHandler = KillableColoredProcessHandler(commandLine()).also { ProcessTerminatedListener.attach(it) }
    }
}
