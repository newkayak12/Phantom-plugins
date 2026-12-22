// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.xcode

import com.google.gson.JsonParser
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VfsUtilCore
import java.io.File
import java.nio.file.Path

/**
 * sourcekit-lsp has no build settings for a folder with only an .xcodeproj or .xcworkspace, so it offers no semantic
 * features there. xcode-build-server (github.com/SolaWing/xcode-build-server) answers sourcekit-lsp's build server
 * protocol from Xcode's build logs once `xcode-build-server config` has written buildServer.json next to the project.
 */
object XcodeBuildServer {
  const val TOOL = "xcode-build-server"
  const val CONFIG = "buildServer.json"

  // Homebrew's directories: an IDE started from the Dock may not have them on its PATH
  private val BREW_BINS = listOf("/opt/homebrew/bin", "/usr/local/bin")

  /** Runs nothing; null when xcode-build-server is not installed. */
  fun findTool(): File? =
    PathEnvironmentVariableUtil.findInPath(TOOL) ?: BREW_BINS.map { File(it, TOOL) }.firstOrNull { it.canExecute() }

  /**
   * The folder of [file] that holds an .xcodeproj or .xcworkspace and no buildServer.json, looking up to [root]. Null when
   * the nearest project folder is a Swift package (sourcekit-lsp reads Package.swift itself) or is already set up.
   */
  fun folderNeedingSetup(file: VirtualFile, root: VirtualFile): VirtualFile? {
    if (!VfsUtilCore.isAncestor(root, file, false)) return null
    var dir = file.parent
    while (dir != null && VfsUtilCore.isAncestor(root, dir, false)) {
      if (dir.findChild("Package.swift") != null) return null
      if (container(dir) != null) return dir.takeIf { it.findChild(CONFIG) == null }
      dir = dir.parent
    }
    return null
  }

  /** The workspace if there is one (it includes the project and its dependencies), else the project. */
  fun container(dir: VirtualFile): VirtualFile? {
    val containers = dir.children.filter { it.isDirectory }
    return containers.firstOrNull { it.extension == "xcworkspace" } ?: containers.firstOrNull { it.extension == "xcodeproj" }
  }

  private fun kind(container: String) = if (container.endsWith(".xcworkspace")) "-workspace" else "-project"

  /** Lists the schemes; xcodebuild needs Xcode, not only the Command Line Tools. */
  fun listCommand(dir: Path, container: String): GeneralCommandLine =
    GeneralCommandLine("xcodebuild", "-list", "-json", kind(container), container).withWorkingDirectory(dir)

  /** Writes buildServer.json into [dir]. */
  fun configCommand(tool: File, dir: Path, container: String, scheme: String): GeneralCommandLine =
    GeneralCommandLine(tool.path, "config", kind(container), container, "-scheme", scheme).withWorkingDirectory(dir)

  /** `xcodebuild -list -json`: {"project": {"schemes": [...]}} or {"workspace": {"schemes": [...]}}. */
  fun parseSchemes(json: String): List<String> {
    val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return emptyList()
    val container = root.getAsJsonObject("workspace") ?: root.getAsJsonObject("project") ?: return emptyList()
    return container.getAsJsonArray("schemes")?.map { it.asString }.orEmpty()
  }
}
