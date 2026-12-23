// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.externalSystem.ExternalSystemModulePropertyManager
import com.intellij.openapi.externalSystem.model.ProjectSystemId
import com.intellij.openapi.roots.LibraryOrderEntry
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.roots.OrderRootType
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.testFramework.HeavyPlatformTestCase
import com.intellij.testFramework.PsiTestUtil
import java.nio.file.Files
import java.nio.file.Path

class AndroidClasspathTest : HeavyPlatformTestCase() {
  private lateinit var dir: Path

  override fun setUp() {
    super.setUp()
    dir = Files.createTempDirectory("android-classpath")
  }

  override fun tearDown() {
    try {
      dir.toFile().deleteRecursively()
    } finally {
      super.tearDown()
    }
  }

  fun testCompileSdkForms() {
    assertEquals("34", AndroidClasspath.compileSdk("android {\n  compileSdk = 34\n}", null))
    assertEquals("33", AndroidClasspath.compileSdk("android {\n  compileSdkVersion 33\n}", null))
    assertEquals("31", AndroidClasspath.compileSdk("android { compileSdkVersion \"android-31\" }", null))
    assertEquals("36", AndroidClasspath.compileSdk("android {\n  compileSdk {\n    version = release(36)\n  }\n}", null))
    val catalog = "[versions]\nagp = \"8.5.0\"\ncompile-sdk = \"35\"\n"
    assertEquals("35", AndroidClasspath.compileSdk("compileSdk = libs.versions.compile.sdk.get().toInt()", catalog))
    assertNull(AndroidClasspath.compileSdk("android { namespace = \"a.b\" }", null))
  }

  fun testAndroidJarOfCompileSdkElseNewestPlatform() {
    val sdk = fakeSdk(33, 34)
    assertEquals(sdk.resolve("platforms/android-33/android.jar"), AndroidClasspath.androidJar(sdk, "33"))
    assertEquals(sdk.resolve("platforms/android-34/android.jar"), AndroidClasspath.androidJar(sdk, "99"))
    assertEquals(sdk.resolve("platforms/android-34/android.jar"), AndroidClasspath.androidJar(sdk, null))
    assertNull(AndroidClasspath.androidJar(dir.resolve("none"), "34"))
  }

  fun testLayoutOfRecordedAgpBuild() {
    val app = recordedApp(dir.resolve("app"))
    val jar = dir.resolve("android.jar")
    val layout = AndroidClasspath.layout(app, jar)
    val build = app.resolve("build")
    assertEquals(
      listOf(jar, build.resolve("intermediates/compile_and_runtime_not_namespaced_r_class_jar/debug/processDebugResources/R.jar")),
      layout.classes,
    )
    assertEquals(listOf(app.resolve("src/main/java"), app.resolve("src/main/kotlin")), layout.sources)
    assertEquals(listOf(app.resolve("src/test/kotlin")), layout.testSources)
    assertEquals(
      listOf(build.resolve("generated/source/buildConfig/debug"), build.resolve("generated/aidl_source_output_dir/debug/out")),
      layout.generatedSources,
    )
  }

  fun testFlavoredDebugVariant() {
    val app = dir.resolve("app")
    Files.createDirectories(app.resolve("build/generated/source/buildConfig/freeRelease"))
    Files.createDirectories(app.resolve("build/generated/source/buildConfig/freeDebug"))
    assertEquals(listOf(app.resolve("build/generated/source/buildConfig/freeDebug")), AndroidClasspath.layout(app, null).generatedSources)
  }

  fun testAndroidModulesInSubfolderBuildsAreRecognized() {
    val a = dir.resolve("one/app")
    Files.createDirectories(a)
    Files.writeString(a.resolve("build.gradle.kts"), "plugins {\n  alias(libs.plugins.android.application)\n}\n")
    val b = dir.resolve("two/lib")
    Files.createDirectories(b)
    Files.writeString(b.resolve("build.gradle"), "plugins { id 'com.android.library' }\n")
    val jvm = dir.resolve("two/jvm")
    Files.createDirectories(jvm)
    Files.writeString(jvm.resolve("build.gradle"), "plugins { id 'java' }\n")
    Files.createDirectories(dir.resolve("one/gradle"))
    Files.writeString(dir.resolve("one/gradle/libs.versions.toml"), "[versions]\ncompileSdk = \"34\"\n")

    assertNotNull(AndroidClasspath.androidBuildFile(a))
    assertNotNull(AndroidClasspath.androidBuildFile(b))
    assertNull(AndroidClasspath.androidBuildFile(jvm))
    assertEquals(dir.resolve("one/gradle/libs.versions.toml"), AndroidClasspath.catalog(a, dir.resolve("one")))
    assertNull(AndroidClasspath.catalog(b, dir.resolve("two")))
  }

  fun testApplyAddsLibraryAndSourceFoldersOnce() {
    val app = recordedApp(dir.resolve("app"))
    val layout = AndroidClasspath.layout(app, fakeSdk(34).resolve("platforms/android-34/android.jar"))
    repeat(2) { WriteAction.runAndWait<RuntimeException> { AndroidClasspathSync.apply(AndroidClasspathSync.Plan(module, true, layout, app, app)) } }

    val roots = ModuleRootManager.getInstance(module)
    val libraries = roots.orderEntries().librariesOnly().classes().roots.size
    assertEquals(2, libraries)
    val library = roots.orderEntries.filterIsInstance<LibraryOrderEntry>().single().library!!
    assertEquals(AndroidClasspathSync.LIBRARY_NAME, library.name)
    assertTrue(library.getUrls(OrderRootType.CLASSES).all { it.startsWith("jar://") && it.endsWith("!/") })
    val sourceUrls = roots.contentEntries.flatMap { it.sourceFolders.toList() }
    assertEquals(5, sourceUrls.size)
    assertEquals(listOf(app.resolve("src/test/kotlin").toString()), sourceUrls.filter { it.isTestSource }.map { it.file!!.path })
  }

  /**
   * What Phantom's Gradle import leaves for an Android app module: a holder module linked to the Gradle project folder,
   * with a content root there and no source folders, because the Android Gradle plugin adds no Java source sets. The app
   * applies the plugin through a convention plugin, so only its manifest says it is an Android module.
   */
  fun testImportedModuleWithoutSourceSetsGetsSourceFolders() {
    Files.writeString(dir.resolve("settings.gradle.kts"), "include(\":app\")\n")
    val app = Files.createDirectories(dir.resolve("app"))
    Files.writeString(app.resolve("build.gradle.kts"), "plugins { id(\"example.android.application\") }\n")
    Files.createDirectories(app.resolve("src/main/kotlin"))
    Files.writeString(app.resolve("src/main/AndroidManifest.xml"), "<manifest/>\n")
    WriteAction.runAndWait<RuntimeException> {
      ExternalSystemModulePropertyManager.getInstance(module).apply {
        setExternalId(ProjectSystemId("GRADLE"))
        setLinkedProjectPath(app.toString())
        setRootProjectPath(dir.toString())
      }
    }
    PsiTestUtil.addContentRoot(module, VfsUtil.findFile(app, true)!!)

    val plan = AndroidClasspathSync.plans(project).single()
    assertTrue(plan.ownsSources)
    assertEquals(dir, plan.gradleRoot)
    WriteAction.runAndWait<RuntimeException> { AndroidClasspathSync.apply(plan) }

    val entries = ModuleRootManager.getInstance(module).contentEntries
    assertEquals(listOf(app.toString()), entries.map { it.file!!.path })
    assertEquals(listOf(app.resolve("src/main/kotlin").toString()), entries.single().sourceFolders.map { it.file!!.path })
  }

  fun testModuleWithoutContentRootGetsModuleFolder() {
    val app = recordedApp(dir.resolve("app"))
    val layout = AndroidClasspath.layout(app, null)
    WriteAction.runAndWait<RuntimeException> { AndroidClasspathSync.apply(AndroidClasspathSync.Plan(module, true, layout, app, app)) }

    val roots = ModuleRootManager.getInstance(module)
    val moduleRoot = roots.contentEntries.single { it.file?.path == app.toString() }
    assertEquals(listOf(app.resolve("build").toString()), moduleRoot.excludeFolderUrls.map { VfsUtilCore.urlToPath(it) })
    assertTrue(roots.sourceRoots.any { it.path == app.resolve("src/main/kotlin").toString() })
    assertTrue(roots.sourceRoots.any { it.path == app.resolve("build/generated/source/buildConfig/debug").toString() })
  }

  private fun fakeSdk(vararg apis: Int): Path {
    val sdk = dir.resolve("sdk")
    for (api in apis) {
      val platform = Files.createDirectories(sdk.resolve("platforms/android-$api"))
      emptyJar(platform.resolve("android.jar"))
    }
    return sdk
  }

  /** The files an AGP 8 debug build leaves behind, reduced to what the classpath reads. */
  private fun recordedApp(app: Path): Path {
    Files.createDirectories(app.resolve("src/main/java"))
    Files.createDirectories(app.resolve("src/main/kotlin"))
    Files.createDirectories(app.resolve("src/test/kotlin"))
    Files.writeString(app.resolve("build.gradle.kts"), "plugins { id(\"com.android.application\") }\nandroid { compileSdk = 34 }\n")
    val build = app.resolve("build")
    val r = Files.createDirectories(build.resolve("intermediates/compile_and_runtime_not_namespaced_r_class_jar/debug/processDebugResources"))
    emptyJar(r.resolve("R.jar"))
    Files.createDirectories(build.resolve("intermediates/compile_and_runtime_not_namespaced_r_class_jar/release/processReleaseResources"))
    Files.createDirectories(build.resolve("generated/source/buildConfig/debug/com/example"))
    Files.createDirectories(build.resolve("generated/aidl_source_output_dir/debug/out"))
    return app
  }

  private fun emptyJar(path: Path) {
    java.util.zip.ZipOutputStream(Files.newOutputStream(path)).use { it.putNextEntry(java.util.zip.ZipEntry("META-INF/")) }
  }
}
