// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.openapi.module.ModifiableModuleModel
import com.intellij.openapi.module.Module
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ui.configuration.ModulesProvider
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.packaging.artifacts.ModifiableArtifactModel
import com.intellij.projectImport.DeprecatedProjectBuilderForImport
import com.intellij.projectImport.ProjectImportBuilder
import com.intellij.projectImport.ProjectImportProvider
import com.intellij.projectImport.ProjectOpenProcessor
import javax.swing.Icon

/**
 * Lists "Rust (Cargo)" under Import project from external model in Project from Existing Sources (the Java plugin's
 * wizard). The builder is a [DeprecatedProjectBuilderForImport], so ImportModuleAction opens the folder with
 * [RustProjectOpenProcessor] instead of running wizard steps; there are no modules to create.
 */
class CargoProjectImportProvider : ProjectImportProvider(CargoProjectImportBuilder()) {
  override fun canImport(fileOrDirectory: VirtualFile, project: Project?): Boolean =
    RustProjectOpenProcessor.projectDirectory(fileOrDirectory) != null

  override fun canImportFromFile(file: VirtualFile): Boolean = file.name == "Cargo.toml"

  override fun canImportModule(): Boolean = false
}

class CargoProjectImportBuilder : ProjectImportBuilder<Any>(), DeprecatedProjectBuilderForImport {
  override fun getName(): String = RustBundle.message("project.import.name")

  override fun getIcon(): Icon = RustFileType.INSTANCE.icon

  override fun isMarked(element: Any?): Boolean = false

  override fun setOpenProjectSettingsAfter(on: Boolean) = Unit

  override fun commit(
    project: Project?,
    model: ModifiableModuleModel?,
    modulesProvider: ModulesProvider?,
    artifactModel: ModifiableArtifactModel?,
  ): List<Module> = emptyList()

  override fun getProjectOpenProcessor(): ProjectOpenProcessor =
    ProjectOpenProcessor.EXTENSION_POINT_NAME.findExtensionOrFail(RustProjectOpenProcessor::class.java)
}
