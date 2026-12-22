// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.DefaultExecutionResult
import com.intellij.execution.ExecutionException
import com.intellij.execution.ExecutionResult
import com.intellij.execution.Executor
import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.process.KillableColoredProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessTerminatedListener
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.runners.ProgramRunner
import com.intellij.execution.testframework.sm.SMTestRunnerConnectionUtil
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.util.execution.ParametersListUtil
import com.redhat.devtools.lsp4ij.dap.DebugAdapterManager
import com.redhat.devtools.lsp4ij.dap.configurations.DAPRunConfigurationBase
import com.redhat.devtools.lsp4ij.dap.configurations.DAPRunConfigurationOptionsBase
import com.redhat.devtools.lsp4ij.dap.definitions.DebugAdapterServerDefinition
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.SwiftToolchain
import dev.phantom.swift.debug.LldbDapDescriptorFactory
import java.io.File

enum class SwiftPmCommand(val verb: String) { BUILD("build"), RUN("run"), TEST("test") }

// A DAP options base, so that LSP4IJ's debug session takes these options for the lldb-dap descriptor
class SwiftPmRunConfigurationOptions : DAPRunConfigurationOptionsBase() {
  var command by enum(SwiftPmCommand.BUILD)
  var product by string()
  var packageDirectory by string()
  var arguments by string()
}

/**
 * swift build / swift run <product> / swift test in a package directory, as vscode-swift's SwiftPM tasks. Debug on a
 * run configuration starts LSP4IJ's debug session with lldb-dap (see [LldbDapDescriptorFactory]).
 */
class SwiftPmRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) :
  DAPRunConfigurationBase<SwiftPmRunConfigurationOptions>(project, factory, name) {
  public override fun getOptions(): SwiftPmRunConfigurationOptions = super.getOptions() as SwiftPmRunConfigurationOptions

  override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = SwiftPmSettingsEditor(project)

  public override fun getDebugAdapterServer(): DebugAdapterServerDefinition? =
    DebugAdapterManager.getInstance().getDebugAdapterServerById(LldbDapDescriptorFactory.ID)

  // LSP4IJ's debug runner takes only Debug of a run; Run stays with the platform's runner and getState's console
  override fun canRun(executorId: String): Boolean =
    executorId == DefaultDebugExecutor.EXECUTOR_ID && options.command == SwiftPmCommand.RUN

  override fun checkConfiguration() {
    if (!File(packageDirectory(), "Package.swift").isFile) {
      throw RuntimeConfigurationError(SwiftBundle.message("run.error.noPackage", packageDirectory()))
    }
  }

  fun packageDirectory(): String = options.packageDirectory?.takeIf { it.isNotBlank() } ?: project.basePath.orEmpty()

  internal fun commandLine(swift: File): GeneralCommandLine {
    val product = options.product?.trim().orEmpty()
    val parameters = buildList {
      add(options.command.verb)
      when {
        product.isEmpty() -> Unit
        options.command == SwiftPmCommand.RUN -> add(product)
        options.command == SwiftPmCommand.BUILD -> addAll(listOf("--product", product))
        // swift test --filter takes a test target, class or test name
        else -> addAll(listOf("--filter", product))
      }
      addAll(ParametersListUtil.parse(options.arguments.orEmpty()))
    }
    return GeneralCommandLine(swift.path)
      .withParameters(parameters)
      .withWorkingDirectory(File(packageDirectory()).toPath())
      .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
  }

  override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState? =
    if (executor.id != DefaultRunExecutor.EXECUTOR_ID) super.getState(executor, environment) else object : CommandLineState(environment) {
      override fun startProcess(): ProcessHandler {
        val swift = SwiftToolchain.find("swift") ?: throw ExecutionException(SwiftBundle.message("run.error.noSwift"))
        return KillableColoredProcessHandler(commandLine(swift)).also { ProcessTerminatedListener.attach(it) }
      }

      // swift test shows its results in the test tree; build and run keep the plain console
      override fun execute(executor: Executor, runner: ProgramRunner<*>): ExecutionResult {
        if (options.command != SwiftPmCommand.TEST) return super.execute(executor, runner)
        val handler = startProcess()
        val console = SMTestRunnerConnectionUtil.createAndAttachConsole(
          SwiftTestConsoleProperties.FRAMEWORK,
          handler,
          SwiftTestConsoleProperties(this@SwiftPmRunConfiguration, executor),
        )
        return DefaultExecutionResult(console, handler)
      }
    }
}
