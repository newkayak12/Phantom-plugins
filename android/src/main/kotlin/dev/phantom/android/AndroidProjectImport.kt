// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.icons.AllIcons
import com.intellij.openapi.module.ModifiableModuleModel
import com.intellij.openapi.module.Module
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ui.configuration.ModulesProvider
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.packaging.artifacts.ModifiableArtifactModel
import com.intellij.platform.PlatformProjectOpenProcessor
import com.intellij.projectImport.DeprecatedProjectBuilderForImport
import com.intellij.projectImport.ProjectImportBuilder
import com.intellij.projectImport.ProjectImportProvider
import com.intellij.projectImport.ProjectOpenProcessor
import com.intellij.projectImport.ProjectOpenProcessor.ProjectOpenOptions
import javax.swing.Icon

/**
 * Opens an Android Gradle project by handing its folder to the Gradle plugin's open processor, so the Gradle import
 * (and after it the Android classpath sync) runs as for any Gradle project. It is deliberately not registered as a
 * projectOpenProcessor: Gradle's processor already accepts these folders, and two processors for one folder make
 * File | Open ask which one to use. It is reached only from [AndroidProjectImportProvider].
 */
class AndroidProjectOpenProcessor : ProjectOpenProcessor() {
  override val name: String
    get() = AndroidBundle.message("project.import.name")

  override val icon: Icon
    get() = AllIcons.Nodes.Module

  override fun canOpenProject(file: VirtualFile): Boolean = projectDirectory(file) != null

  override suspend fun openProjectAsync(virtualFile: VirtualFile, projectOpenOptions: ProjectOpenOptions): Project? {
    val dir = projectDirectory(virtualFile) ?: return null
    // Referring to Gradle's processor by class name keeps this plugin free of a compile dependency on Gradle.
    val gradle = ProjectOpenProcessor.EXTENSION_POINT_NAME.extensionList
      .firstOrNull { it.javaClass.name == GRADLE_PROCESSOR && it.canOpenProject(dir) }
    return (gradle ?: PlatformProjectOpenProcessor.getInstance()).openProjectAsync(dir, projectOpenOptions)
  }

  companion object {
    private const val GRADLE_PROCESSOR = "org.jetbrains.plugins.gradle.service.project.open.GradleProjectOpenProcessor"
    private val SETTINGS_FILES = setOf("settings.gradle", "settings.gradle.kts")
    private val GRADLE_FILES = setOf("settings.gradle", "settings.gradle.kts", "build.gradle", "build.gradle.kts")

    /** The folder to open for a Gradle settings or build file of an Android project, or for the project folder itself. */
    fun projectDirectory(file: VirtualFile): VirtualFile? {
      val dir = when {
        file.isDirectory -> file
        file.name in GRADLE_FILES -> file.parent
        else -> null
      } ?: return null
      if (GRADLE_FILES.none { dir.findChild(it) != null }) return null
      // A module's build file opens the whole build, the nearest folder above with a settings file, as Gradle would.
      val root = generateSequence(dir) { it.parent }.firstOrNull { d -> SETTINGS_FILES.any { d.findChild(it) != null } } ?: dir
      val path = root.fileSystem.getNioPath(root) ?: return null
      return root.takeIf { AndroidProjects.isAndroidProject(path) }
    }
  }
}

/**
 * Lists "Android (Gradle)" under Import project from external model in Project from Existing Sources (the Java
 * plugin's wizard). The builder is a [DeprecatedProjectBuilderForImport], so ImportModuleAction opens the folder with
 * [AndroidProjectOpenProcessor] instead of running wizard steps; the Gradle import creates the modules.
 */
class AndroidProjectImportProvider : ProjectImportProvider(AndroidProjectImportBuilder()) {
  override fun canImport(fileOrDirectory: VirtualFile, project: Project?): Boolean =
    AndroidProjectOpenProcessor.projectDirectory(fileOrDirectory) != null

  override fun canImportFromFile(file: VirtualFile): Boolean = AndroidProjectOpenProcessor.projectDirectory(file) != null

  override fun canImportModule(): Boolean = false
}

class AndroidProjectImportBuilder : ProjectImportBuilder<Any>(), DeprecatedProjectBuilderForImport {
  private val processor = AndroidProjectOpenProcessor()

  override fun getName(): String = AndroidBundle.message("project.import.name")

  override fun getIcon(): Icon = AllIcons.Nodes.Module

  override fun isMarked(element: Any?): Boolean = false

  override fun setOpenProjectSettingsAfter(on: Boolean) = Unit

  override fun commit(
    project: Project?,
    model: ModifiableModuleModel?,
    modulesProvider: ModulesProvider?,
    artifactModel: ModifiableArtifactModel?,
  ): List<Module> = emptyList()

  override fun getProjectOpenProcessor(): ProjectOpenProcessor = processor
}
