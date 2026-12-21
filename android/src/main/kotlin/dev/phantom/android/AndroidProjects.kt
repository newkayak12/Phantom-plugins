// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/**
 * A project is an Android project when a Gradle build file in its root or a direct subfolder, or its version catalog,
 * names the Android Gradle plugin. Only these few files are read, so the check is cheap enough for tool window
 * availability; no Gradle sync or project model is needed.
 */
object AndroidProjects {
  private val ANDROID_PLUGIN = Regex("""com\.android\.(application|library)""")
  private val BUILD_FILES = listOf("build.gradle", "build.gradle.kts")

  fun isAndroidProject(baseDir: Path): Boolean {
    if (!baseDir.isDirectory()) return false
    val catalog = baseDir.resolve("gradle").resolve("libs.versions.toml")
    val modules = Files.list(baseDir).use { dirs -> dirs.filter { it.isDirectory() && !it.name.startsWith(".") }.toList() }
    val files = sequenceOf(catalog) + (sequenceOf(baseDir) + modules).flatMap { dir -> BUILD_FILES.map(dir::resolve) }
    return files.any { it.isRegularFile() && ANDROID_PLUGIN.containsMatchIn(Files.readString(it)) }
  }
}
