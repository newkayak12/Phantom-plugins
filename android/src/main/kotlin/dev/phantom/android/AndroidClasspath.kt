// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/**
 * What an Android Gradle module needs on its classpath for code insight, read from files only. Phantom's Gradle import
 * does not run the Android Gradle plugin's model builder, so android.jar, the R classes and the debug variant's
 * generated sources are found on disk instead.
 */
data class AndroidModuleLayout(
  val classes: List<Path>,
  val sources: List<Path>,
  val testSources: List<Path>,
  val generatedSources: List<Path>,
)

object AndroidClasspath {
  private val BUILD_FILES = listOf("build.gradle.kts", "build.gradle")
  private val ANDROID_PLUGIN = Regex("""com\.android\.(application|library)|plugins\.android\.(application|library)""")
  private val DIRECT_SDK = Regex("""compileSdk(?:Version|Preview)?\s*(?:=\s*|\(\s*|\s+)["']?(?:android-)?(\d+)""")
  private val RELEASE_SDK = Regex("""compileSdk\s*\{[^}]*?release\(\s*(\d+)""")
  private val CATALOG_SDK = Regex("""compileSdk(?:Version)?\s*(?:=\s*|\(\s*|\s+)libs\.versions\.([\w.]+?)\.get\(\)""")
  private val SOURCE_SETS = listOf("main", "debug")
  private val TEST_SOURCE_SETS = listOf("test", "androidTest")
  private val LANGUAGES = listOf("java", "kotlin")

  // Relative to build/, each followed by the variant folder; the R jars sit below it in a folder named after the task.
  private val R_JAR_DIRS = listOf(
    "intermediates/compile_and_runtime_not_namespaced_r_class_jar",
    "intermediates/compile_r_class_jar",
  )
  private val GENERATED_DIRS = listOf(
    "generated/source/buildConfig" to "",
    "generated/aidl_source_output_dir" to "out",
    "generated/source/aidl" to "",
    "generated/ap_generated_sources" to "out",
    "generated/data_binding_base_class_source_out" to "out",
    "generated/ksp" to "java",
    "generated/ksp" to "kotlin",
  )

  /**
   * Whether [moduleDir] is an Android Gradle module: its build file names the Android Gradle plugin, or it has the main
   * manifest, which also catches modules that apply the plugin through a convention plugin (build-logic).
   */
  fun isAndroidModule(moduleDir: Path): Boolean =
    androidBuildFile(moduleDir) != null || moduleDir.resolve("src/main/AndroidManifest.xml").isRegularFile()

  /** The Android build file of [moduleDir], or null when the folder is not an Android Gradle module. */
  fun androidBuildFile(moduleDir: Path): Path? =
    BUILD_FILES.map(moduleDir::resolve).firstOrNull { it.isRegularFile() && ANDROID_PLUGIN.containsMatchIn(Files.readString(it)) }

  /** The compileSdk API level declared in [buildFileText], following a version catalog reference into [catalogText]. */
  fun compileSdk(buildFileText: String, catalogText: String?): String? {
    DIRECT_SDK.find(buildFileText)?.let { return it.groupValues[1] }
    RELEASE_SDK.find(buildFileText)?.let { return it.groupValues[1] }
    val key = CATALOG_SDK.find(buildFileText)?.groupValues?.get(1) ?: return null
    // Catalog accessors turn '-', '_' and '.' in a key into '.', so any of them may be in the file.
    val pattern = key.split('.').joinToString("[-_.]") { Regex.escape(it) }
    return Regex("""(?m)^\s*$pattern\s*=\s*["'](\d+)["']""").find(catalogText ?: return null)?.groupValues?.get(1)
  }

  /** android.jar of [api], or of the newest installed platform when [api] is unknown or not installed. */
  fun androidJar(sdk: Path, api: String?): Path? {
    val platforms = sdk.resolve("platforms")
    api?.let { platforms.resolve("android-$it").resolve("android.jar") }?.takeIf { it.isRegularFile() }?.let { return it }
    if (!platforms.isDirectory()) return null
    return Files.list(platforms).use { dirs ->
      dirs.map { it.resolve("android.jar") }.filter { it.isRegularFile() }.toList()
    }.maxByOrNull { it.parent.name.removePrefix("android-").toIntOrNull() ?: -1 }
  }

  /** The version catalog of the Gradle build containing [moduleDir], looked up from the module towards [root]. */
  fun catalog(moduleDir: Path, root: Path?): Path? =
    generateSequence(moduleDir) { dir -> dir.parent?.takeIf { root == null || it.startsWith(root) } }
      .map { it.resolve("gradle").resolve("libs.versions.toml") }
      .firstOrNull { it.isRegularFile() }

  /** The debug variant's R.jar files in [moduleDir]'s build folder; empty until the variant has been built. */
  fun rJars(moduleDir: Path): List<Path> {
    val build = moduleDir.resolve("build")
    return R_JAR_DIRS.mapNotNull { debugVariant(build.resolve(it)) }.flatMap { dir ->
      Files.walk(dir, 3).use { files -> files.filter { it.name == "R.jar" && it.isRegularFile() }.sorted().toList() }
    }
  }

  fun layout(moduleDir: Path, androidJar: Path?): AndroidModuleLayout {
    val build = moduleDir.resolve("build")
    val rJars = rJars(moduleDir)
    val generated = GENERATED_DIRS.mapNotNull { (base, sub) ->
      debugVariant(build.resolve(base))?.let { if (sub.isEmpty()) it else it.resolve(sub) }?.takeIf { it.isDirectory() }
    }
    return AndroidModuleLayout(
      classes = listOfNotNull(androidJar) + rJars,
      sources = sourceDirs(moduleDir, SOURCE_SETS),
      testSources = sourceDirs(moduleDir, TEST_SOURCE_SETS),
      generatedSources = generated,
    )
  }

  private fun sourceDirs(moduleDir: Path, sets: List<String>) =
    sets.flatMap { set -> LANGUAGES.map { moduleDir.resolve("src").resolve(set).resolve(it) } }.filter { it.isDirectory() }

  /** The debug variant's folder in [dir]: debug, or <flavor>Debug for a build with product flavors (first by name). */
  private fun debugVariant(dir: Path): Path? {
    if (!dir.isDirectory()) return null
    return Files.list(dir).use { dirs ->
      dirs.filter { it.isDirectory() && (it.name == "debug" || it.name.endsWith("Debug")) }.sorted().toList()
    }.firstOrNull()
  }
}
