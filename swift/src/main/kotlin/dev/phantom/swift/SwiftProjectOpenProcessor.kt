// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.platform.PlatformProjectOpenProcessor
import com.intellij.projectImport.ProjectOpenProcessor
import com.intellij.projectImport.ProjectOpenProcessor.ProjectOpenOptions
import javax.swing.Icon

/**
 * Names Swift packages and Xcode projects as a project kind, so Phantom's Project from Existing Sources lists Swift
 * next to Gradle. Opening is the same as opening the folder: the work is passed to [PlatformProjectOpenProcessor].
 * A folder that already has .idea never gets here; ProjectUtil.openOrImport opens it directly.
 */
class SwiftProjectOpenProcessor : ProjectOpenProcessor() {
  override val name: String
    get() = SwiftBundle.message("project.open.processor.name")

  override val icon: Icon
    get() = SwiftFileType.INSTANCE.icon

  override fun canOpenProject(file: VirtualFile): Boolean = projectDirectory(file) != null

  override suspend fun openProjectAsync(virtualFile: VirtualFile, projectOpenOptions: ProjectOpenOptions): Project? {
    val dir = projectDirectory(virtualFile) ?: return null
    return PlatformProjectOpenProcessor.getInstance().openProjectAsync(dir, projectOpenOptions)
  }

  companion object {
    /** The folder to open for Package.swift, an .xcodeproj or .xcworkspace, or a folder holding one of them. */
    fun projectDirectory(file: VirtualFile): VirtualFile? =
      when {
        file.isDirectory && file.extension in XCODE_BUNDLES -> file.parent
        file.isDirectory -> file.takeIf { SwiftProjects.isSwiftDirectory(it) }
        file.name == "Package.swift" -> file.parent
        else -> null
      }

    private val XCODE_BUNDLES = setOf("xcodeproj", "xcworkspace")
  }
}
