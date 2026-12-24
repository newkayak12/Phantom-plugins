// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.debug

import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.redhat.devtools.lsp4ij.dap.descriptors.DebugAdapterDescriptor
import com.redhat.devtools.lsp4ij.dap.descriptors.DebugAdapterDescriptorFactory
import com.redhat.devtools.lsp4ij.dap.descriptors.DefaultDebugAdapterDescriptor
import dev.phantom.rust.run.CargoRunConfiguration

/** The installed lldb-dap as an LSP4IJ debug adapter, for Cargo run configurations. */
class CargoDapDescriptorFactory : DebugAdapterDescriptorFactory() {
  override fun createDebugAdapterDescriptor(options: RunConfigurationOptions, environment: ExecutionEnvironment): DebugAdapterDescriptor {
    val configuration = environment.runProfile as? CargoRunConfiguration
      ?: return DefaultDebugAdapterDescriptor(options, environment, serverDefinition)
    return CargoDapDescriptor(configuration, environment, serverDefinition)
  }

  // Breakpoints in Rust files belong to this debug adapter
  override fun isDebuggableFile(file: VirtualFile, project: Project): Boolean = file.extension == "rs"

  // A Rust file is debugged through a Cargo run configuration, not LSP4IJ's generic "debug this file" one
  override fun prepareConfiguration(configuration: RunConfiguration, file: VirtualFile, project: Project): Boolean = false

  companion object {
    /** The debug adapter id in plugin.xml. */
    const val ID = "dev.phantom.rust.lldb-dap"
  }
}
