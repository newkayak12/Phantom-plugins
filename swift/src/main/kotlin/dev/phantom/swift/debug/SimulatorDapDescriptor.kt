// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.debug

import com.intellij.execution.ExecutionException
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.util.io.FileUtil
import com.redhat.devtools.lsp4ij.dap.DebugMode
import com.redhat.devtools.lsp4ij.dap.definitions.DebugAdapterServerDefinition
import com.redhat.devtools.lsp4ij.dap.descriptors.DebugAdapterDescriptor
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.SwiftFileType
import dev.phantom.swift.SwiftToolchain
import dev.phantom.swift.simulator.SimulatorRunConfiguration
import java.io.File

/**
 * Debug of an iOS Simulator run configuration: the run's script builds and installs the app, launches it with
 * simctl launch --wait-for-debugger, and then execs lldb-dap, which attaches to the app's process as Xcode does. LSP4IJ
 * reads the attach request's arguments before the script runs, so they name a file of LLDB commands that the script
 * writes once simctl reports the process id.
 */
class SimulatorDapDescriptor(
  private val configuration: SimulatorRunConfiguration,
  environment: ExecutionEnvironment,
  serverDefinition: DebugAdapterServerDefinition?,
) : DebugAdapterDescriptor(configuration.options, environment, serverDefinition) {
  private val attachCommands: File by lazy { FileUtil.createTempFile("phantom-simulator-attach", ".lldb", true) }

  override fun startServer(): ProcessHandler = startServer(configuration.commandLine(debugArguments()))

  // lldb-dap is started by this descriptor even though the request is an attach
  override fun isServerStartedForAttach(): Boolean = true

  override fun getDebugMode(): DebugMode = DebugMode.ATTACH

  internal fun debugArguments(): List<String> {
    val lldbDap = SwiftToolchain.find("lldb-dap") ?: throw ExecutionException(SwiftBundle.message("debug.error.noLldbDap"))
    return listOf(lldbDap.path, attachCommands.path)
  }

  override fun getDapParameters(): Map<String, Any> = mapOf(
    "type" to "swift",
    "request" to "attach",
    "name" to configuration.options.scheme.orEmpty(),
    "attachCommands" to listOf("command source -s 1 \"" + attachCommands.path + "\""),
  )

  override fun getFileType(): FileType = SwiftFileType.INSTANCE
}
