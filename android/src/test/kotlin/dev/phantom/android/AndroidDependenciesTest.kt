// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.openapi.roots.LibraryOrderEntry
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.roots.OrderRootType
import com.intellij.testFramework.HeavyPlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

class AndroidDependenciesTest : HeavyPlatformTestCase() {
  fun testParseSkipsGradleNoiseAndDuplicates() {
    val output = listOf(
      "> Task :phantomAndroidDependencies",
      "PHANTOM-ANDROID-MODULE /work/app",
      "PHANTOM-ANDROID-CLASSES /cache/transforms/abc/transformed/core-1.13.0/jars/classes.jar",
      "PHANTOM-ANDROID-CLASSES /repo/kotlin-stdlib-2.0.0.jar",
      "PHANTOM-ANDROID-CLASSES /repo/kotlin-stdlib-2.0.0.jar",
      "PHANTOM-ANDROID-CLASSES without a module before it is kept only after one",
      "  PHANTOM-ANDROID-MODULE /work/lib/../empty  ",
      "BUILD SUCCESSFUL in 1s",
    )
    assertEquals(
      mapOf(
        Path.of("/work/app") to listOf(
          Path.of("/cache/transforms/abc/transformed/core-1.13.0/jars/classes.jar"),
          Path.of("/repo/kotlin-stdlib-2.0.0.jar"),
          Path.of("without a module before it is kept only after one"),
        ),
        Path.of("/work/empty") to emptyList(),
      ),
      AndroidDependencies.parse(output),
    )
    assertEquals(emptyMap<Path, List<Path>>(), AndroidDependencies.parse(listOf("PHANTOM-ANDROID-CLASSES /orphan.jar")))
  }

  fun testWarningsAreReadNextToTheClasses() {
    val output = listOf(
      "PHANTOM-ANDROID-MODULE /work/app",
      "  PHANTOM-ANDROID-WARNING 2 AAR libraries of debugCompileClasspath have no classes jar; only plain jars are used ",
      "PHANTOM-ANDROID-CLASSES /repo/kotlin-stdlib-2.0.0.jar",
    )
    assertEquals(
      listOf("2 AAR libraries of debugCompileClasspath have no classes jar; only plain jars are used"),
      AndroidDependencies.warnings(output),
    )
    assertEquals(mapOf(Path.of("/work/app") to listOf(Path.of("/repo/kotlin-stdlib-2.0.0.jar"))), AndroidDependencies.parse(output))
  }

  fun testLibraryIsReplacedOnReRunNextToTheSdkLibrary() {
    val dir = Files.createTempDirectory("android-dependencies")
    try {
      val jars = (1..3).map { dir.resolve("lib$it.jar").also(::emptyJar) }
      ModuleRootModificationUtil.updateModel(module) {
        AndroidClasspathSync.replaceLibrary(it, AndroidClasspathSync.LIBRARY_NAME, listOf(jars[0]))
      }
      ModuleRootModificationUtil.updateModel(module) { AndroidClasspathSync.replaceLibrary(it, AndroidDependencies.LIBRARY_NAME, jars) }
      ModuleRootModificationUtil.updateModel(module) {
        AndroidClasspathSync.replaceLibrary(it, AndroidDependencies.LIBRARY_NAME, jars.drop(1))
      }

      val libraries = ModuleRootManager.getInstance(module).orderEntries.filterIsInstance<LibraryOrderEntry>()
      assertEquals(listOf(AndroidClasspathSync.LIBRARY_NAME, AndroidDependencies.LIBRARY_NAME), libraries.map { it.libraryName })
      assertEquals(2, libraries[1].library!!.getUrls(OrderRootType.CLASSES).size)
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  private fun emptyJar(path: Path) {
    java.util.zip.ZipOutputStream(Files.newOutputStream(path)).use { it.putNextEntry(java.util.zip.ZipEntry("META-INF/")) }
  }
}
