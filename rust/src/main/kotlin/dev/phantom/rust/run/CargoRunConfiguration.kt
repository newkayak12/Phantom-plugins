// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import com.intellij.execution.DefaultExecutionResult
import com.intellij.execution.ExecutionException
import com.intellij.execution.ExecutionResult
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
import com.intellij.execution.runners.ProgramRunner
import com.intellij.execution.testframework.sm.SMTestRunnerConnectionUtil
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.util.execution.ParametersListUtil
import dev.phantom.rust.RustBundle
import dev.phantom.rust.RustToolchain
import java.io.File

enum class CargoCommand(val verb: String) { BUILD("build"), RUN("run"), TEST("test") }

class CargoRunConfigurationOptions : RunConfigurationOptions() {
  var command by enum(CargoCommand.RUN)
  var directory by string()
  var packageName by string()
  var bin by string()
  var testFilter by string()
  var arguments by string()
}

/** cargo build / cargo run / cargo test in a package directory, with --package, --bin, a test filter and extra arguments. */
class CargoRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) :
  RunConfigurationBase<CargoRunConfigurationOptions>(project, factory, name) {
  public override fun getOptions(): CargoRunConfigurationOptions = super.getOptions() as CargoRunConfigurationOptions

  override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = CargoSettingsEditor(project)

  override fun checkConfiguration() {
    if (!File(directory(), "Cargo.toml").isFile) throw RuntimeConfigurationError(RustBundle.message("run.error.noManifest", directory()))
  }

  fun directory(): String = options.directory?.takeIf { it.isNotBlank() } ?: project.basePath.orEmpty()

  internal fun commandLine(cargo: File): GeneralCommandLine {
    val parameters = buildList {
      add(options.command.verb)
      options.packageName?.trim()?.takeIf { it.isNotEmpty() }?.let { addAll(listOf("--package", it)) }
      // cargo test has --bin too, but a test icon names the test, not the binary it is in
      options.bin?.trim()?.takeIf { it.isNotEmpty() && options.command != CargoCommand.TEST }?.let { addAll(listOf("--bin", it)) }
      // cargo test's TESTNAME: runs the tests whose path (tests::it_works) contains it
      options.testFilter?.trim()?.takeIf { it.isNotEmpty() && options.command == CargoCommand.TEST }?.let(::add)
      addAll(ParametersListUtil.parse(options.arguments.orEmpty()))
    }
    return RustToolchain.commandLine(cargo)
      .withParameters(parameters)
      .withWorkingDirectory(File(directory()).toPath())
      .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
      // cargo prints "Running <test binary>" to stderr and the tests print to stdout; read apart, the lines lose their
      // order and tests land under the wrong binary in the test tree
      .withRedirectErrorStream(options.command == CargoCommand.TEST)
  }

  override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState = object : CommandLineState(environment) {
    override fun startProcess(): ProcessHandler {
      val cargo = RustToolchain.find("cargo") ?: throw ExecutionException(RustBundle.message("run.error.noCargo"))
      return KillableColoredProcessHandler(commandLine(cargo)).also { ProcessTerminatedListener.attach(it) }
    }

    // cargo test shows its results in the test tree; build and run keep the plain console
    override fun execute(executor: Executor, runner: ProgramRunner<*>): ExecutionResult {
      if (options.command != CargoCommand.TEST) return super.execute(executor, runner)
      val handler = startProcess()
      val console = SMTestRunnerConnectionUtil.createAndAttachConsole(
        CargoTestConsoleProperties.FRAMEWORK,
        handler,
        CargoTestConsoleProperties(this@CargoRunConfiguration, executor),
      )
      return DefaultExecutionResult(console, handler)
    }
  }
}
