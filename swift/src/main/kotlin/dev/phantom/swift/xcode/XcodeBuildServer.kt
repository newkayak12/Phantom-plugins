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
  private const val XCODEGEN = "xcodegen"

  /** XcodeGen's spec; the .xcodeproj it generates is often not committed. */
  private const val XCODEGEN_SPEC = "project.yml"

  // SwiftPM's default target folders: a file outside them (an app next to a local package) is not part of the package
  private val PACKAGE_TARGET_DIRS = listOf("Sources", "Tests", "Plugins")

  // Homebrew's directories: an IDE started from the Dock may not have them on its PATH
  private val BREW_BINS = listOf("/opt/homebrew/bin", "/usr/local/bin")

  /** Runs nothing; null when xcode-build-server is not installed. */
  fun findTool(): File? = findInPath(TOOL)

  /** Runs nothing; null when xcodegen is not installed. */
  fun findXcodeGen(): File? = findInPath(XCODEGEN)

  private fun findInPath(name: String): File? =
    PathEnvironmentVariableUtil.findInPath(name) ?: BREW_BINS.map { File(it, name) }.firstOrNull { it.canExecute() }

  /** [folder] needs xcode-build-server; [generate] when it has only XcodeGen's project.yml and the .xcodeproj comes first. */
  data class Setup(val folder: VirtualFile, val generate: Boolean)

  /**
   * The nearest folder above [file], up to [root], with an .xcodeproj, .xcworkspace or project.yml and no buildServer.json.
   * Null when [file] is in a Swift package's target folders (sourcekit-lsp reads Package.swift itself) or the project is
   * already set up. A Package.swift whose targets do not hold [file] does not stop the walk, so an app that links a local
   * package from a subfolder or a parent folder still gets the banner.
   */
  fun setupNeeded(file: VirtualFile, root: VirtualFile): Setup? {
    if (!VfsUtilCore.isAncestor(root, file, false)) return null
    var dir = file.parent
    while (dir != null && VfsUtilCore.isAncestor(root, dir, false)) {
      if (dir.findChild("Package.swift") != null && inPackageTarget(file, dir)) return null
      val xcodeProject = container(dir) != null
      if (xcodeProject || dir.findChild(XCODEGEN_SPEC) != null) {
        return Setup(dir, generate = !xcodeProject).takeIf { dir.findChild(CONFIG) == null }
      }
      dir = dir.parent
    }
    return null
  }

  private fun inPackageTarget(file: VirtualFile, packageDir: VirtualFile): Boolean =
    PACKAGE_TARGET_DIRS.any { name -> packageDir.findChild(name)?.let { VfsUtilCore.isAncestor(it, file, true) } == true }

  /** Generates the .xcodeproj from project.yml in [dir]. */
  fun generateCommand(xcodegen: File, dir: Path): GeneralCommandLine =
    GeneralCommandLine(xcodegen.path, "generate").withWorkingDirectory(dir)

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
