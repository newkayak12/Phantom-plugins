// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.ExecutionException
import com.intellij.execution.Executor
import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.process.KillableColoredProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessTerminatedListener
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.util.execution.ParametersListUtil
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.SwiftToolchain
import java.io.File

enum class SwiftPmCommand(val verb: String) { BUILD("build"), RUN("run"), TEST("test") }

class SwiftPmRunConfigurationOptions : RunConfigurationOptions() {
  var command by enum(SwiftPmCommand.BUILD)
  var product by string()
  var packageDirectory by string()
  var arguments by string()
}

/** swift build / swift run <product> / swift test in a package directory, as vscode-swift's SwiftPM tasks. */
class SwiftPmRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) :
  RunConfigurationBase<SwiftPmRunConfigurationOptions>(project, factory, name) {
  public override fun getOptions(): SwiftPmRunConfigurationOptions = super.getOptions() as SwiftPmRunConfigurationOptions

  override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = SwiftPmSettingsEditor(project)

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

  override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState =
    object : CommandLineState(environment) {
      override fun startProcess(): ProcessHandler {
        val swift = SwiftToolchain.find("swift") ?: throw ExecutionException(SwiftBundle.message("run.error.noSwift"))
        return KillableColoredProcessHandler(commandLine(swift)).also { ProcessTerminatedListener.attach(it) }
      }
    }
}
