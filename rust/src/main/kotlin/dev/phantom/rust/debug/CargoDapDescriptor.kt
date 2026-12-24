// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.debug

import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.util.io.FileUtil
import com.redhat.devtools.lsp4ij.dap.definitions.DebugAdapterServerDefinition
import com.redhat.devtools.lsp4ij.dap.descriptors.DebugAdapterDescriptor
import dev.phantom.rust.RustBundle
import dev.phantom.rust.RustFileType
import dev.phantom.rust.RustToolchain
import dev.phantom.rust.run.CargoCommand
import dev.phantom.rust.run.CargoRunConfiguration
import dev.phantom.rust.run.programArguments
import java.io.File

/**
 * Debug of a cargo run or cargo test configuration: cargo-debug.sh builds, off the EDT where LSP4IJ starts the adapter,
 * and execs lldb-dap. Only cargo's build output says where the executable is (target-dir settings, workspaces, the hash
 * in a test binary's name), and LSP4IJ reads the launch request's arguments before the build, so they name a file of
 * LLDB commands that the script writes.
 */
class CargoDapDescriptor(
  private val configuration: CargoRunConfiguration,
  environment: ExecutionEnvironment,
  serverDefinition: DebugAdapterServerDefinition?,
) : DebugAdapterDescriptor(configuration.options, environment, serverDefinition) {
  private val launchCommands: File by lazy { FileUtil.createTempFile("phantom-cargo-debug", ".lldb", true) }

  override fun startServer(): ProcessHandler = startServer(commandLine())

  internal fun commandLine(): GeneralCommandLine {
    val cargo = RustToolchain.find("cargo") ?: throw ExecutionException(RustBundle.message("run.error.noCargo"))
    val isTest = configuration.options.command == CargoCommand.TEST
    val filter = configuration.testFilter().orEmpty()
    val programArguments = configuration.options.programArguments()
    val arguments = listOf(filter).filter { it.isNotEmpty() } + programArguments
    val script = CargoDapDescriptor::class.java.getResource("/debug/cargo-debug.sh")!!.readText()
    return RustToolchain.commandLine(cargo).apply { exePath = "/bin/sh" }
      .withParameters("-c", script, "sh", launchCommands.path, if (isTest) "test" else "run", filter)
      .withParameters(if ("--exact" in programArguments) "--exact" else "", runArguments(arguments))
      .withParameters(RustBundle.message("debug.error.noLldbDap"))
      .withParameters(RustBundle.message(if (isTest) "debug.error.noTest" else "debug.error.noBinary"))
      .withParameters(RustBundle.message("debug.error.severalBinaries"))
      .withParameters(cargo.path)
      .withParameters(configuration.buildParameters())
      .withWorkingDirectory(File(configuration.directory()).toPath())
  }

  override fun getDapParameters(): Map<String, Any> = mapOf(
    "type" to "rust",
    "request" to "launch",
    "name" to configuration.name,
    "launchCommands" to listOf("command source \"" + launchCommands.path + "\""),
  )

  override fun getFileType(): FileType = RustFileType.INSTANCE

  internal companion object {
    // LLDB evaluates backticks also inside quotes
    fun runArguments(arguments: List<String>): String =
      if (arguments.isEmpty()) {
        ""
      } else {
        "settings set -- target.run-args " + arguments.joinToString(" ") { "\"" + it.replace(Regex("[\\\\\"`]")) { c -> "\\" + c.value } + "\"" }
      }
  }
}
