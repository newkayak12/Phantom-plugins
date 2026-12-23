// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.platform.PlatformProjectOpenProcessor
import com.intellij.projectImport.ProjectOpenProcessor
import com.intellij.projectImport.ProjectOpenProcessor.ProjectOpenOptions
import javax.swing.Icon

/**
 * Names Cargo packages as a project kind, so Open and Import Project offer Rust. Opening is the same as opening the
 * folder: the work is passed to [PlatformProjectOpenProcessor]. A folder that already has .idea never gets here;
 * ProjectUtil.openOrImport opens it directly.
 */
class RustProjectOpenProcessor : ProjectOpenProcessor() {
  override val name: String
    get() = RustBundle.message("project.open.processor.name")

  override val icon: Icon
    get() = RustFileType.INSTANCE.icon

  override fun canOpenProject(file: VirtualFile): Boolean = projectDirectory(file) != null

  override suspend fun openProjectAsync(virtualFile: VirtualFile, projectOpenOptions: ProjectOpenOptions): Project? {
    val dir = projectDirectory(virtualFile) ?: return null
    return PlatformProjectOpenProcessor.getInstance().openProjectAsync(dir, projectOpenOptions)
  }

  companion object {
    /** The folder to open for a Cargo.toml, or a folder holding one. */
    fun projectDirectory(file: VirtualFile): VirtualFile? =
      when {
        file.isDirectory -> file.takeIf { it.findChild("Cargo.toml") != null }
        file.name == "Cargo.toml" -> file.parent
        else -> null
      }
  }
}
