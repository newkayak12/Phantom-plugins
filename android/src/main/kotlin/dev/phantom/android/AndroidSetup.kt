// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.openapi.externalSystem.model.ProjectSystemId
import com.intellij.openapi.externalSystem.model.execution.ExternalSystemTaskExecutionSettings
import com.intellij.openapi.externalSystem.service.execution.ProgressExecutionMode
import com.intellij.openapi.externalSystem.task.TaskCallback
import com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil
import com.intellij.openapi.externalSystem.util.ExternalSystemUtil
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleUtilCore
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.LibraryOrderEntry
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import com.intellij.ui.EditorNotifications
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Function
import javax.swing.JComponent
import kotlin.io.path.isRegularFile

/** The first thing an Android module still lacks before code insight and builds work, in the order they depend on each other. */
enum class AndroidSetupStep { NO_SDK, WRITE_SDK_DIR, SYNC_CLASSPATH, GENERATE_R }

object AndroidSetup {
  /**
   * What the module at [moduleDir] of the Gradle build at [gradleRoot] needs next, or null when nothing is missing.
   * Only files are read, so the check is cheap enough for the editor banner.
   */
  fun nextStep(sdk: Path?, gradleRoot: Path, moduleDir: Path, hasLibrary: Boolean, env: (String) -> String?): AndroidSetupStep? =
    when {
      sdk == null || AndroidClasspath.androidJar(sdk, null) == null -> AndroidSetupStep.NO_SDK
      // The Android Gradle plugin finds the SDK only through sdk.dir or the environment; without them every build fails.
      !hasSdkDir(gradleRoot) && env("ANDROID_HOME") == null && env("ANDROID_SDK_ROOT") == null -> AndroidSetupStep.WRITE_SDK_DIR
      !hasLibrary -> AndroidSetupStep.SYNC_CLASSPATH
      AndroidClasspath.rJars(moduleDir).isEmpty() -> AndroidSetupStep.GENERATE_R
      else -> null
    }

  fun hasSdkDir(gradleRoot: Path): Boolean {
    val file = gradleRoot.resolve("local.properties")
    return file.isRegularFile() && AndroidSdk.sdkDirFromLocalProperties(Files.readString(file)) != null
  }

  /** [text] of local.properties with sdk.dir set to [sdk], escaped as Android Studio writes it so Windows paths survive. */
  fun withSdkDir(text: String, sdk: Path): String {
    val escaped = sdk.toString().replace("\\", "\\\\").replace(":", "\\:")
    val kept = text.lines().filterNot { it.trimStart().startsWith("sdk.dir") }.joinToString("\n").trimEnd()
    return (if (kept.isEmpty()) "" else kept + "\n") + "sdk.dir=$escaped\n"
  }

  fun writeSdkDir(gradleRoot: Path, sdk: Path) {
    val file = gradleRoot.resolve("local.properties")
    Files.writeString(file, withSdkDir(if (file.isRegularFile()) Files.readString(file) else "", sdk))
    LocalFileSystem.getInstance().refreshNioFiles(listOf(file))
  }

  /** Module folders whose generate run has not finished, so a second click does not start another build. */
  private val generating: MutableSet<Path> = ConcurrentHashMap.newKeySet()

  fun isGenerating(moduleDir: Path) = moduleDir in generating

  /**
   * Builds the debug variant of the module, which writes R.jar and BuildConfig, then syncs the classpath so they
   * resolve. assembleDebug is the task every variant layout has (with flavors it builds each <flavor>Debug); it runs
   * only on this click and may download what the build declares, as any Gradle build does.
   */
  fun generate(project: Project, gradleRoot: Path, moduleDir: Path) {
    if (!generating.add(moduleDir)) return
    val settings = ExternalSystemTaskExecutionSettings().apply {
      externalProjectPath = moduleDir.toString()
      taskNames = listOf(GENERATE_TASK)
      externalSystemIdString = GRADLE.id
    }
    ExternalSystemUtil.runTask(
      settings, DefaultRunExecutor.EXECUTOR_ID, project, GRADLE,
      object : TaskCallback {
        override fun onSuccess() {
          generating.remove(moduleDir)
          AndroidClasspathSync.schedule(project, gradleRoot)
        }

        override fun onFailure() {
          generating.remove(moduleDir)
          EditorNotifications.getInstance(project).updateAllNotifications()
        }
      },
      ProgressExecutionMode.IN_BACKGROUND_ASYNC,
      false,
    )
    EditorNotifications.getInstance(project).updateAllNotifications()
  }

  const val GENERATE_TASK = "assembleDebug"

  /** The Gradle plugin's system id; referring to it by name keeps this plugin free of a compile dependency on Gradle. */
  private val GRADLE = ProjectSystemId("GRADLE")
}

/**
 * Offers the next setup step in files of Android modules. The checks run when an editor's banners are collected, so
 * nothing happens at startup or project open; every step runs only when the user clicks it.
 */
class AndroidSetupNotificationProvider : EditorNotificationProvider, DumbAware {
  override fun collectNotificationData(project: Project, file: VirtualFile): Function<in FileEditor, out JComponent?>? {
    if (!file.isInLocalFileSystem) return null
    val module = ModuleUtilCore.findModuleForFile(file, project) ?: return null
    val moduleDir = ExternalSystemApiUtil.getExternalProjectPath(module)?.let { Path.of(it).normalize() } ?: return null
    if (!AndroidClasspath.isAndroidModule(moduleDir) || AndroidSetup.isGenerating(moduleDir)) return null
    val root = AndroidClasspathSync.gradleRoot(moduleDir)
    val sdk = AndroidSdk.resolve(AndroidSettings.getInstance().state.sdkPath, System::getenv, root, System.getProperty("user.home")?.let(Path::of))
    val step = AndroidSetup.nextStep(sdk, root, moduleDir, hasLibrary(module), System::getenv) ?: return null
    return Function { editor ->
      val panel = EditorNotificationPanel(editor, EditorNotificationPanel.Status.Info)
      when (step) {
        AndroidSetupStep.NO_SDK -> {
          panel.text(AndroidBundle.message("setup.no.sdk")).createActionLabel(AndroidBundle.message("setup.no.sdk.action")) {
            ShowSettingsUtil.getInstance().showSettingsDialog(project, AndroidSettingsConfigurable::class.java)
          }
          panel.createActionLabel(AndroidBundle.message("sdk.install.action")) {
            val catalog = AndroidClasspath.catalog(moduleDir, root)?.toFile()?.readText()
            val api = AndroidClasspath.androidBuildFile(moduleDir)?.let { AndroidClasspath.compileSdk(Files.readString(it), catalog) }
            AndroidSdkInstaller.start(project, AndroidSettings.getInstance().state.sdkPath, api, root)
          }
        }
        AndroidSetupStep.WRITE_SDK_DIR -> panel.text(AndroidBundle.message("setup.sdk.dir", sdk!!)).createActionLabel(AndroidBundle.message("setup.sdk.dir.action")) {
          AndroidSetup.writeSdkDir(root, sdk)
          EditorNotifications.getInstance(project).updateAllNotifications()
        }
        AndroidSetupStep.SYNC_CLASSPATH -> panel.text(AndroidBundle.message("setup.sync")).createActionLabel(AndroidBundle.message("setup.sync.action")) {
          AndroidClasspathSync.schedule(project, root)
        }
        AndroidSetupStep.GENERATE_R -> panel.text(AndroidBundle.message("setup.generate")).createActionLabel(AndroidBundle.message("setup.generate.action")) {
          AndroidSetup.generate(project, root, moduleDir)
        }
      }
      panel
    }
  }

  // The sync puts the library into every module of the folder, so the one holding this file is enough to ask.
  private fun hasLibrary(module: Module) =
    ModuleRootManager.getInstance(module).orderEntries.any { it is LibraryOrderEntry && it.libraryName == AndroidClasspathSync.LIBRARY_NAME }
}
