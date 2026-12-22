// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.util.SystemInfo
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds the tools of the installed Swift toolchain the way vscode-swift does: the directory set in the settings, else
 * `xcrun --find` on macOS (the selected Xcode or Command Line Tools), else the PATH. Runs a process, so not on the EDT.
 */
object SwiftToolchain {
  // Only found tools are cached: a miss is looked up again, so a toolchain installed while the IDE runs is picked up
  internal val xcrunCache = ConcurrentHashMap<String, String>()

  fun find(tool: String): File? = find(tool, SwiftSettings.getInstance().state.toolchainPath)

  internal fun find(tool: String, toolchainPath: String?): File? {
    if (!toolchainPath.isNullOrBlank()) {
      return File(toolchainPath, tool).takeIf { it.canExecute() }
    }
    return xcrunFind(tool) ?: PathEnvironmentVariableUtil.findInPath(tool)
  }

  private fun xcrunFind(tool: String): File? {
    if (!SystemInfo.isMac) return null
    val path = xcrunCache[tool]
      ?: runCatching { ExecUtil.execAndGetOutput(GeneralCommandLine("xcrun", "--find", tool), 10_000) }
        .getOrNull()?.takeIf { it.exitCode == 0 }?.stdout?.trim()?.takeIf { it.isNotEmpty() }
        ?.also { xcrunCache[tool] = it }
    return path?.let(::File)?.takeIf { it.canExecute() }
  }
}
