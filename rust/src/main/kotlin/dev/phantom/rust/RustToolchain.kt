// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.execution.util.ExecUtil
import com.intellij.util.EnvironmentUtil
import java.io.File
import java.nio.file.Path

/**
 * Finds the tools of the installed Rust toolchain: the directory set in the settings, else rustup's ~/.cargo/bin, else
 * the PATH. An app started from the Dock often lacks ~/.cargo/bin on its PATH, so that directory is looked at itself.
 */
object RustToolchain {
  fun find(tool: String): File? =
    find(tool, RustSettings.getInstance().state.toolchainPath, File(System.getProperty("user.home"), ".cargo/bin")) {
      PathEnvironmentVariableUtil.findInPath(it)
    }

  internal fun find(tool: String, toolchainPath: String?, cargoBin: File, onPath: (String) -> File?): File? =
    candidates(tool, toolchainPath, cargoBin) { listOfNotNull(onPath(it)) }.firstOrNull()

  /**
   * The first [tool] that runs in [directory]. rustup puts a proxy for rust-analyzer in ~/.cargo/bin also when the
   * component is not installed; it only prints an error, so the file being there says nothing. Runs the tool: not on the EDT.
   */
  fun findWorking(tool: String, directory: Path?): File? =
    candidates(tool, RustSettings.getInstance().state.toolchainPath, File(System.getProperty("user.home"), ".cargo/bin")) {
      PathEnvironmentVariableUtil.findAllExeFilesInPath(it)
    }.firstOrNull { runs(it, directory) }

  internal fun candidates(tool: String, toolchainPath: String?, cargoBin: File, onPath: (String) -> List<File>): List<File> {
    if (!toolchainPath.isNullOrBlank()) return listOf(File(toolchainPath, tool)).filter { it.canExecute() }
    return (listOf(File(cargoBin, tool)).filter { it.canExecute() } + onPath(tool)).distinct()
  }

  // A slow start is no failure: only a tool that ends with an error is passed over
  internal fun runs(tool: File, directory: Path?): Boolean {
    val version = commandLine(tool).withParameters("--version").withWorkingDirectory(directory)
    val output = runCatching { ExecUtil.execAndGetOutput(version, 30_000) }.getOrNull() ?: return false
    return output.isTimeout || output.exitCode == 0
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
