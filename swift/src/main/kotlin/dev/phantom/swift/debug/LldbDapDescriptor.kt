// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.debug

import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.fileTypes.FileType
import com.intellij.util.execution.ParametersListUtil
import com.redhat.devtools.lsp4ij.dap.definitions.DebugAdapterServerDefinition
import com.redhat.devtools.lsp4ij.dap.descriptors.DebugAdapterDescriptor
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.SwiftFileType
import dev.phantom.swift.SwiftToolchain
import dev.phantom.swift.run.SwiftPmRunConfiguration
import dev.phantom.swift.run.SwiftPmRunConfigurationOptions
import java.io.File

/**
 * Builds the product with swift build, then execs lldb-dap in the same shell, so the build runs off the EDT where LSP4IJ
 * starts the adapter. The build's output goes to stderr: stdout is the DAP channel. Launches .build/debug/<product> as
 * vscode-swift's generated debug configurations do.
 */
class LldbDapDescriptor(
  private val swiftOptions: SwiftPmRunConfigurationOptions,
  environment: ExecutionEnvironment,
  serverDefinition: DebugAdapterServerDefinition?,
) : DebugAdapterDescriptor(swiftOptions, environment, serverDefinition) {
  private val packageDirectory: String
    get() = (environment.runProfile as? SwiftPmRunConfiguration)?.packageDirectory() ?: environment.project.basePath.orEmpty()

  override fun startServer(): ProcessHandler = startServer(commandLine())

  internal fun commandLine(): GeneralCommandLine {
    val swift = SwiftToolchain.find("swift") ?: throw ExecutionException(SwiftBundle.message("run.error.noSwift"))
    val lldbDap = SwiftToolchain.find("lldb-dap") ?: throw ExecutionException(SwiftBundle.message("debug.error.noLldbDap"))
    val script = "\"\$1\" build --product \"\$2\" 1>&2 && exec \"\$3\""
    return GeneralCommandLine("/bin/sh", "-c", script, "sh", swift.path, product(), lldbDap.path)
      .withWorkingDirectory(File(packageDirectory).toPath())
  }

  private fun product(): String =
    swiftOptions.product?.trim()?.ifEmpty { null } ?: throw ExecutionException(SwiftBundle.message("debug.error.noProduct"))

  override fun getDapParameters(): Map<String, Any> = mapOf(
    "type" to "swift",
    "request" to "launch",
    "name" to product(),
    "program" to File(packageDirectory, ".build/debug/" + product()).path,
    "args" to ParametersListUtil.parse(swiftOptions.arguments.orEmpty()),
    "cwd" to packageDirectory,
  )

  override fun getFileType(): FileType = SwiftFileType.INSTANCE
}
