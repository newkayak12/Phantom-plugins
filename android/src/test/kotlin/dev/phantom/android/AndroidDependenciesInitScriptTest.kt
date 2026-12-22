// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

/**
 * Runs the init script with a Gradle distribution already in the wrapper cache, offline, against a build whose "app"
 * stands in for an Android project (an android extension and a debugCompileClasspath) with a library from a local
 * Maven folder. No Android Gradle plugin takes part, so this checks the script's selection and output, not AGP's transforms.
 */
class AndroidDependenciesInitScriptTest {
  @Test
  fun printsDebugCompileClasspathOfAndroidProjects() {
    val gradle = cachedGradle()
    assumeTrue("no Gradle distribution in ~/.gradle/wrapper/dists", gradle != null)
    val dir = Files.createTempDirectory("android-init-script").toRealPath()
    try {
      val lib = Files.createDirectories(dir.resolve("repo/com/example/lib/1.0"))
      java.util.zip.ZipOutputStream(Files.newOutputStream(lib.resolve("lib-1.0.jar"))).use { it.putNextEntry(java.util.zip.ZipEntry("META-INF/")) }
      Files.writeString(
        lib.resolve("lib-1.0.pom"),
        "<project><modelVersion>4.0.0</modelVersion><groupId>com.example</groupId><artifactId>lib</artifactId><version>1.0</version></project>",
      )
      val aar = Files.createDirectories(dir.resolve("repo/com/example/widget/1.0"))
      java.util.zip.ZipOutputStream(Files.newOutputStream(aar.resolve("widget-1.0.aar"))).use { it.putNextEntry(java.util.zip.ZipEntry("classes.jar")) }
      Files.writeString(
        aar.resolve("widget-1.0.pom"),
        "<project><modelVersion>4.0.0</modelVersion><groupId>com.example</groupId><artifactId>widget</artifactId><version>1.0</version>" +
          "<packaging>aar</packaging></project>",
      )
      Files.writeString(dir.resolve("settings.gradle"), "include 'app', 'plain'\n")
      Files.createDirectories(dir.resolve("plain"))
      Files.createDirectories(dir.resolve("app"))
      Files.writeString(
        dir.resolve("app/build.gradle"),
        """
        extensions.add('android', 'stand-in')
        repositories { maven { url = rootProject.file('repo') } }
        configurations { freeDebugCompileClasspath; debugUnitTestCompileClasspath }
        dependencies { freeDebugCompileClasspath 'com.example:lib:1.0'; freeDebugCompileClasspath 'com.example:widget:1.0@aar' }
        """.trimIndent(),
      )
      val script = dir.resolve("init.gradle").also { Files.writeString(it, AndroidDependencies.initScript()) }
      val out = dir.resolve("out")
      val result = CapturingProcessHandler(
        GeneralCommandLine(gradle.toString(), "--offline", "--no-daemon", "--warning-mode=fail", "--init-script", script.toString(),
          "-P${AndroidDependencies.OUTPUT_PROPERTY}=$out", AndroidDependencies.TASK)
          .withWorkDirectory(dir.toFile()).withEnvironment(mapOf("GRADLE_USER_HOME" to System.getProperty("user.home") + "/.gradle", "JAVA_HOME" to System.getProperty("java.home"))),
      ).runProcess(PROCESS_TIMEOUT_MS)
      assertEquals(result.stdout + result.stderr, 0, result.exitCode)
      assertEquals(
        mapOf(dir.resolve("app") to listOf(lib.resolve("lib-1.0.jar"))),
        AndroidDependencies.readOutput(out),
      )
      // Without the Android Gradle plugin no classes jar comes out of the AAR, which the output says instead of dropping it.
      assertEquals(
        listOf("1 AAR libraries of freeDebugCompileClasspath have no classes jar; only plain jars are used"),
        AndroidDependencies.warnings(Files.readAllLines(out.resolve("app.txt"))),
      )
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  /** The newest gradle launcher in the wrapper cache, which the repository's own builds fill. */
  private fun cachedGradle(): Path? {
    val dists = Path.of(System.getProperty("user.home"), ".gradle", "wrapper", "dists")
    if (!dists.isDirectory()) return null
    return Files.walk(dists, 5).use { files ->
      files.filter { it.fileName.toString() == "gradle" && it.parent.fileName.toString() == "bin" && it.isRegularFile() }.toList()
    }.maxByOrNull { Regex("""gradle-(\d+)\.(\d+)""").find(it.toString())?.let { m -> m.groupValues[1].toInt() * 1000 + m.groupValues[2].toInt() } ?: 0 }
  }

  private companion object {
    const val PROCESS_TIMEOUT_MS = 180_000
  }
}
