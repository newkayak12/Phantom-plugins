// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.debug

import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.redhat.devtools.lsp4ij.dap.descriptors.DebugAdapterDescriptor
import com.redhat.devtools.lsp4ij.dap.descriptors.DebugAdapterDescriptorFactory
import com.redhat.devtools.lsp4ij.dap.descriptors.DefaultDebugAdapterDescriptor
import dev.phantom.swift.run.SwiftPmRunConfigurationOptions
import dev.phantom.swift.simulator.SimulatorRunConfiguration

/** lldb-dap of the installed toolchain as an LSP4IJ debug adapter, for SwiftPM and iOS Simulator run configurations. */
class LldbDapDescriptorFactory : DebugAdapterDescriptorFactory() {
  override fun createDebugAdapterDescriptor(options: RunConfigurationOptions, environment: ExecutionEnvironment): DebugAdapterDescriptor =
    when (val profile = environment.runProfile) {
      is SimulatorRunConfiguration -> SimulatorDapDescriptor(profile, environment, serverDefinition)
      else -> if (options is SwiftPmRunConfigurationOptions) {
        LldbDapDescriptor(options, environment, serverDefinition)
      } else {
        DefaultDebugAdapterDescriptor(options, environment, serverDefinition)
      }
    }

  // Breakpoints in Swift files belong to this debug adapter
  override fun isDebuggableFile(file: VirtualFile, project: Project): Boolean = file.extension == "swift"

  // A Swift file is debugged through a SwiftPM or iOS Simulator run configuration, not LSP4IJ's generic "debug this file" one
  override fun prepareConfiguration(configuration: RunConfiguration, file: VirtualFile, project: Project): Boolean = false

  companion object {
    const val ID = "dev.phantom.swift.lldb-dap"
  }
}
