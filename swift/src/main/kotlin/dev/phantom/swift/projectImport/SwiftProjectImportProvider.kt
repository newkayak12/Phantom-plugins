// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.projectImport

import com.intellij.openapi.module.ModifiableModuleModel
import com.intellij.openapi.module.Module
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ui.configuration.ModulesProvider
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.packaging.artifacts.ModifiableArtifactModel
import com.intellij.projectImport.DeprecatedProjectBuilderForImport
import com.intellij.projectImport.ProjectImportBuilder
import com.intellij.projectImport.ProjectImportProvider
import com.intellij.projectImport.ProjectOpenProcessor
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.SwiftFileType
import dev.phantom.swift.SwiftProjectOpenProcessor
import javax.swing.Icon

/**
 * Lists Swift under Project from Existing Sources > Import project from external model. That list is
 * ImportModuleAction's projectImportProvider extensions, not the projectOpenProcessor ones, and its extension point
 * lives in the Java plugin's intellij.java.ui module, so this content module loads only where Java is installed.
 * The builder is a [DeprecatedProjectBuilderForImport]: ImportModuleAction then skips the wizard's own project
 * creation and opens the folder through [SwiftProjectOpenProcessor], exactly as File > Open does (Gradle's
 * JavaGradleProjectImportProvider works the same way).
 */
class SwiftProjectImportProvider : ProjectImportProvider(SwiftProjectImportBuilder()) {
  override fun canImport(fileOrDirectory: VirtualFile, project: Project?): Boolean =
    SwiftProjectOpenProcessor.projectDirectory(fileOrDirectory) != null

  override fun getPathToBeImported(file: VirtualFile): String =
    SwiftProjectOpenProcessor.projectDirectory(file)?.path ?: getDefaultPath(file)

  // Attaching a Swift package as a module of an open project has no meaning; only a new project is offered.
  override fun canImportModule(): Boolean = false

  override fun getFileSample(): String = SwiftBundle.message("project.import.file.sample")
}

class SwiftProjectImportBuilder : ProjectImportBuilder<Any>(), DeprecatedProjectBuilderForImport {
  override fun getName(): String = SwiftBundle.message("project.open.processor.name")

  override fun getIcon(): Icon = SwiftFileType.INSTANCE.icon

  override fun isMarked(element: Any): Boolean = true

  override fun setOpenProjectSettingsAfter(on: Boolean) = Unit

  // With several providers the wizard passes the chosen file itself; an .xcodeproj or Package.swift opens its folder.
  override fun setFileToImport(path: String) {
    val file = LocalFileSystem.getInstance().refreshAndFindFileByPath(path)
    super.setFileToImport(file?.let(SwiftProjectOpenProcessor::projectDirectory)?.path ?: path)
  }

  // Not reached for a new project (ImportModuleAction opens it through getProjectOpenProcessor); nothing to set up.
  override fun commit(
    project: Project,
    model: ModifiableModuleModel?,
    modulesProvider: ModulesProvider?,
    artifactModel: ModifiableArtifactModel?,
  ): List<Module> = emptyList()

  override fun getProjectOpenProcessor(): ProjectOpenProcessor =
    ProjectOpenProcessor.EXTENSION_POINT_NAME.findExtensionOrFail(SwiftProjectOpenProcessor::class.java)
}
