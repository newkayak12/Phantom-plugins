// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.externalSystem.service.project.manage.ProjectDataImportListener
import com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ModifiableRootModel
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.roots.OrderRootType
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.ui.EditorNotifications
import com.intellij.util.concurrency.AppExecutorUtil
import org.jetbrains.jps.model.java.JavaSourceRootType
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

/**
 * Gives Android Gradle modules android.jar, their R classes and source folders after each Gradle import. Phantom's
 * Gradle import knows nothing of the Android Gradle plugin, so without this android.* and R do not resolve.
 */
/** The idea.log category of what the Android sync did, so a missing source root or library can be traced. */
internal val ANDROID_LOG = Logger.getInstance("dev.phantom.android")

object AndroidClasspathSync {
  const val LIBRARY_NAME = "Android SDK and generated classes"

  class Plan(val module: Module, val ownsSources: Boolean, val layout: AndroidModuleLayout, val gradleRoot: Path, val moduleDir: Path)

  /** Syncs the Android modules of the Gradle build at [importedPath], or of every build when it is null. */
  fun schedule(project: Project, importedPath: Path? = null) {
    ReadAction.nonBlocking<List<Plan>> {
      plans(project).filter { importedPath == null || it.gradleRoot.startsWith(importedPath) || importedPath.startsWith(it.gradleRoot) }
    }
      .finishOnUiThread(ModalityState.nonModal()) { plans ->
        WriteAction.run<RuntimeException> { plans.forEach(::apply) }
        AndroidDependencies.schedule(project, plans.map { it.gradleRoot }.distinct())
        // The setup banner reads the module libraries just written.
        EditorNotifications.getInstance(project).updateAllNotifications()
      }
      .expireWith(project)
      .submit(AppExecutorUtil.getAppExecutorService())
  }

  fun plans(project: Project): List<Plan> {
    val byDir = ModuleManager.getInstance(project).modules
      .filter { !it.isDisposed }
      .groupBy { ExternalSystemApiUtil.getExternalProjectPath(it) }
    return byDir.flatMap { (path, modules) ->
      val dir = path?.let { Path.of(it).normalize() } ?: return@flatMap emptyList()
      if (!AndroidClasspath.isAndroidModule(dir)) return@flatMap emptyList()
      val root = gradleRoot(dir)
      val catalog = AndroidClasspath.catalog(dir, root)?.toFile()?.readText()
      // A module configured by a convention plugin has no compileSdk of its own; the newest platform is used then.
      val buildFile = AndroidClasspath.androidBuildFile(dir)
      val api = buildFile?.let { AndroidClasspath.compileSdk(it.toFile().readText(), catalog) }
      val sdk = AndroidSdk.resolve(
        AndroidSettings.getInstance().state.sdkPath,
        System::getenv,
        root,
        System.getProperty("user.home")?.let(Path::of),
      )
      val layout = AndroidClasspath.layout(dir, sdk?.let { AndroidClasspath.androidJar(it, api) })
      // A Gradle import with source sets makes <module>.main; without them only the holder module has the folder.
      val owner = modules.firstOrNull { it.name.endsWith(".main") } ?: modules.minBy { it.name.length }
      modules.map { Plan(it, it == owner, layout, root, dir) }
    }
  }

  fun apply(plan: Plan) {
    if (plan.module.isDisposed) return
    ModuleRootModificationUtil.updateModel(plan.module) { model ->
      replaceLibrary(model, LIBRARY_NAME, plan.layout.classes)
      if (plan.ownsSources) addSourceFolders(model, plan.moduleDir, plan.layout)
    }
    ANDROID_LOG.info(
      "Android sync: module ${plan.module.name} (${plan.moduleDir}): classes ${plan.layout.classes}" +
        if (plan.ownsSources) {
          ", sources ${plan.layout.sources}, generated ${plan.layout.generatedSources}, tests ${plan.layout.testSources}"
        } else {
          ""
        },
    )
  }

  /** Replaces the module library [name] with one holding [classes], so a re-run leaves no duplicates. */
  fun replaceLibrary(model: ModifiableRootModel, name: String, classes: List<Path>) {
    val table = model.moduleLibraryTable
    table.getLibraryByName(name)?.let(table::removeLibrary)
    if (classes.isEmpty()) return
    val library = table.createLibrary(name)
    library.modifiableModel.apply {
      classes.forEach { addRoot(rootUrl(it), OrderRootType.CLASSES) }
      commit()
    }
  }

  // A transform can hand out a classes directory instead of a jar.
  private fun rootUrl(path: Path): String {
    val url = VfsUtilCore.pathToUrl(path.toString())
    return if (path.isDirectory()) url else "jar" + url.removePrefix("file") + "!/"
  }

  private fun addSourceFolders(model: ModifiableRootModel, moduleDir: Path, layout: AndroidModuleLayout) {
    // The Gradle import gives a module without Java source sets (the Android Gradle plugin adds none) a content root at
    // the project folder or none at all; make sure there is one, with build/ excluded as Gradle would.
    val moduleUrl = VfsUtilCore.pathToUrl(moduleDir.toString())
    if (model.contentEntries.none { VfsUtilCore.isEqualOrAncestor(it.url, moduleUrl) }) {
      VirtualFileManager.getInstance().refreshAndFindFileByUrl(moduleUrl)
      model.addContentEntry(moduleUrl).addExcludeFolder(VfsUtilCore.pathToUrl(moduleDir.resolve("build").toString()))
    }
    val existing = model.contentEntries.flatMap { it.sourceFolders.toList() }.map { it.url }.toSet()
    val roots = layout.sources.map { it to false } + layout.generatedSources.map { it to false } + layout.testSources.map { it to true }
    for ((dir, test) in roots) {
      val url = VfsUtilCore.pathToUrl(dir.toString())
      if (url in existing) continue
      VirtualFileManager.getInstance().refreshAndFindFileByUrl(url)
      // Generated sources live in build/, which the Gradle import excludes; a content root of their own takes precedence.
      val entry = model.contentEntries.firstOrNull { VfsUtilCore.isEqualOrAncestor(it.url, url) && !isExcluded(it, url) }
        ?: model.addContentEntry(url)
      entry.addSourceFolder(url, if (test) JavaSourceRootType.TEST_SOURCE else JavaSourceRootType.SOURCE)
    }
  }

  private fun isExcluded(entry: com.intellij.openapi.roots.ContentEntry, url: String) =
    entry.excludeFolderUrls.any { VfsUtilCore.isEqualOrAncestor(it, url) }

  /** The folder of the Gradle build holding [moduleDir], where local.properties and the settings file are. */
  fun gradleRoot(moduleDir: Path): Path =
    generateSequence(moduleDir) { it.parent }.firstOrNull { dir ->
      listOf("settings.gradle.kts", "settings.gradle").any { dir.resolve(it).isRegularFile() }
    } ?: moduleDir
}

/** Redoes the Android classpath after a Gradle import or refresh finishes. */
class AndroidImportListener(private val project: Project) : ProjectDataImportListener {
  override fun onImportFinished(projectPath: String?) {
    AndroidClasspathSync.schedule(project, projectPath?.let { Path.of(it).normalize() })
  }
}

class SyncAndroidClasspathAction : DumbAwareAction() {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabledAndVisible = e.project != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    AndroidClasspathSync.schedule(e.project ?: return)
  }
}
