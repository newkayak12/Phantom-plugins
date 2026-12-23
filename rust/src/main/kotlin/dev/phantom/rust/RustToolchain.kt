// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.util.EnvironmentUtil
import java.io.File

/**
 * Finds the tools of the installed Rust toolchain: the directory set in the settings, else rustup's ~/.cargo/bin, else
 * the PATH. An app started from the Dock often lacks ~/.cargo/bin on its PATH, so that directory is looked at itself.
 */
object RustToolchain {
  fun find(tool: String): File? =
    find(tool, RustSettings.getInstance().state.toolchainPath, File(System.getProperty("user.home"), ".cargo/bin")) {
      PathEnvironmentVariableUtil.findInPath(it)
    }

  internal fun find(tool: String, toolchainPath: String?, cargoBin: File, onPath: (String) -> File?): File? {
    if (!toolchainPath.isNullOrBlank()) return File(toolchainPath, tool).takeIf { it.canExecute() }
    return File(cargoBin, tool).takeIf { it.canExecute() } ?: onPath(tool)
  }

  /**
   * A command line for [tool] whose PATH starts with the tool's directory: cargo runs rustc and rust-analyzer runs
   * cargo from the PATH, and the IDE's PATH may not have them.
   */
  fun commandLine(tool: File): GeneralCommandLine {
    val path = listOfNotNull(tool.parent, EnvironmentUtil.getValue("PATH")).joinToString(File.pathSeparator)
    return GeneralCommandLine(tool.path).withEnvironment("PATH", path)
  }
}
