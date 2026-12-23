// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.externalSystem.model.ProjectSystemId
import com.intellij.openapi.externalSystem.model.execution.ExternalSystemTaskExecutionSettings
import com.intellij.openapi.externalSystem.service.execution.ProgressExecutionMode
import com.intellij.openapi.externalSystem.task.TaskCallback
import com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil
import com.intellij.openapi.externalSystem.util.ExternalSystemUtil
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.util.execution.ParametersListUtil
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries

/**
 * Puts the resolved dependencies of each Android module (AndroidX and the rest) into a module library. Phantom's Gradle
 * import does not understand the Android Gradle plugin, so the jars and AARs are missing from its model; an init script
 * run with the project's own Gradle and JDK resolves them through the plugin's artifact transforms.
 */
object AndroidDependencies {
  const val LIBRARY_NAME = "Android dependencies"
  const val TASK = "phantomAndroidDependencies"
  const val OUTPUT_PROPERTY = "phantomAndroidDependenciesOutput"
  private const val MODULE_MARKER = "PHANTOM-ANDROID-MODULE "
  private const val CLASSES_MARKER = "PHANTOM-ANDROID-CLASSES "
  private const val WARNING_MARKER = "PHANTOM-ANDROID-WARNING "
  private val LOG = logger<AndroidDependencies>()

  /** Gradle roots whose init script run has not finished, so an import finishing twice does not start a second run. */
  private val running: MutableSet<Path> = ConcurrentHashMap.newKeySet()

  /** The Gradle plugin's system id; referring to it by name keeps this plugin free of a compile dependency on Gradle. */
  private val GRADLE = ProjectSystemId("GRADLE")

  fun initScript(): String = AndroidDependencies::class.java.getResource("android-dependencies.gradle")!!.readText()

  /** The classes of each module directory in the init script's output; lines without a marker are skipped. */
  fun parse(lines: List<String>): Map<Path, List<Path>> {
    val result = LinkedHashMap<Path, LinkedHashSet<Path>>()
    var current: LinkedHashSet<Path>? = null
    for (line in lines.map(String::trim)) {
      when {
        line.startsWith(MODULE_MARKER) -> current = result.getOrPut(path(line, MODULE_MARKER)) { LinkedHashSet() }
        line.startsWith(CLASSES_MARKER) -> current?.add(path(line, CLASSES_MARKER))
      }
    }
    return result.mapValues { it.value.toList() }
  }

  /** The warnings in the init script's output, such as AARs left out because no classes jar came out of them. */
  fun warnings(lines: List<String>): List<String> =
    lines.map(String::trim).filter { it.startsWith(WARNING_MARKER) }.map { it.removePrefix(WARNING_MARKER).trim() }

  private fun path(line: String, marker: String) = Path.of(line.removePrefix(marker).trim()).normalize()

  /**
   * Runs the init script once per Gradle build holding an Android module, in the background with a cancellable progress.
   * A build whose previous run has not finished is skipped.
   */
  fun schedule(project: Project, gradleRoots: Collection<Path>) {
    gradleRoots.map(Path::normalize).distinct().filter(running::add).forEach { run(project, it) }
  }

  /** Reads the files the init script wrote into [dir], one per Android project. */
  fun readOutput(dir: Path): Map<Path, List<Path>> =
    dir.listDirectoryEntries("*.txt").filter { it.isRegularFile() }.sorted().fold(LinkedHashMap()) { all, file ->
      val lines = Files.readAllLines(file)
      warnings(lines).forEach { LOG.warn("$file: $it") }
      all.apply { putAll(parse(lines)) }
    }

  private fun run(project: Project, root: Path) {
    val script = Files.createTempFile("phantom-android-dependencies", ".gradle")
    Files.writeString(script, initScript())
    val output = Files.createTempDirectory("phantom-android-dependencies")
    // The bare task name is a selector: Gradle runs the task in every project that has it.
    val settings = ExternalSystemTaskExecutionSettings().apply {
      externalProjectPath = root.toString()
      taskNames = listOf(TASK)
      externalSystemIdString = GRADLE.id
      scriptParameters = ParametersListUtil.join("--init-script", script.toString(), "-P$OUTPUT_PROPERTY=$output")
    }
    fun cleanUp() {
      Files.deleteIfExists(script)
      output.toFile().deleteRecursively()
      running.remove(root)
    }
    ExternalSystemUtil.runTask(
      settings, DefaultRunExecutor.EXECUTOR_ID, project, GRADLE,
      object : TaskCallback {
        override fun onSuccess() {
          val found = try {
            readOutput(output)
          } finally {
            cleanUp()
          }
          apply(project, found)
        }

        override fun onFailure() {
          cleanUp()
        }
      },
      ProgressExecutionMode.IN_BACKGROUND_ASYNC,
      false,
    )
  }

  fun apply(project: Project, classesByDir: Map<Path, List<Path>>) {
    val targets = ReadAction.compute<List<Pair<Module, List<Path>>>, RuntimeException> {
      ModuleManager.getInstance(project).modules.filter { !it.isDisposed }.mapNotNull { module ->
        val dir = ExternalSystemApiUtil.getExternalProjectPath(module)?.let { Path.of(it).normalize() }
        classesByDir[dir]?.let { module to it }
      }
    }
    val matched = targets.map { ExternalSystemApiUtil.getExternalProjectPath(it.first)?.let { p -> Path.of(p).normalize() } }.toSet()
    (classesByDir.keys - matched).forEach { ANDROID_LOG.info("Android dependencies: no module has the Gradle project folder $it") }
    if (targets.isEmpty()) return
    WriteAction.runAndWait<RuntimeException> {
      for ((module, classes) in targets) {
        if (module.isDisposed) continue
        ModuleRootModificationUtil.updateModel(module) { AndroidClasspathSync.replaceLibrary(it, LIBRARY_NAME, classes) }
        ANDROID_LOG.info("Android dependencies: module ${module.name}: ${classes.size} classpath entries")
      }
    }
  }
}
