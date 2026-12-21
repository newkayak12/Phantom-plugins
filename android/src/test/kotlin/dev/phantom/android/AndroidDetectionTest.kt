// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.testFramework.UsefulTestCase
import java.nio.file.Files
import java.nio.file.Path

class AndroidDetectionTest : UsefulTestCase() {
  private lateinit var dir: Path

  override fun setUp() {
    super.setUp()
    dir = Files.createTempDirectory("android-detection")
  }

  override fun tearDown() {
    try {
      dir.toFile().deleteRecursively()
    } finally {
      super.tearDown()
    }
  }

  fun testLocalPropertiesSdkDirIsUnescaped() {
    assertEquals("C:\\Users\\me\\Android", AndroidSdk.sdkDirFromLocalProperties("sdk.dir=C\\:\\\\Users\\\\me\\\\Android\n"))
    assertNull(AndroidSdk.sdkDirFromLocalProperties("ndk.dir=/x\n"))
  }

  fun testConfiguredPathWinsThenLocalPropertiesThenEnvironment() {
    val configured = Files.createDirectories(dir.resolve("configured"))
    val local = Files.createDirectories(dir.resolve("local"))
    val env = Files.createDirectories(dir.resolve("env"))
    val project = Files.createDirectories(dir.resolve("project"))
    Files.writeString(project.resolve("local.properties"), "sdk.dir=$local\n")
    val vars = mapOf("ANDROID_HOME" to env.toString())

    assertEquals(configured, AndroidSdk.resolve(configured.toString(), vars::get, project, null))
    assertEquals(local, AndroidSdk.resolve(null, vars::get, project, null))
    assertEquals(env, AndroidSdk.resolve("", vars::get, dir, null))
    assertEquals(env, AndroidSdk.resolve(dir.resolve("missing").toString(), vars::get, dir, null))
    assertNull(AndroidSdk.resolve(null, { null }, dir, null))
  }

  fun testSdkRootIsTheFallbackForAndroidHome() {
    val root = Files.createDirectories(dir.resolve("root"))
    assertEquals(root, AndroidSdk.resolve(null, mapOf("ANDROID_SDK_ROOT" to root.toString())::get, null, null))
  }

  fun testApplicationModuleMakesAnAndroidProject() {
    Files.writeString(dir.resolve("settings.gradle.kts"), "include(\":app\")\n")
    assertFalse(AndroidProjects.isAndroidProject(dir))
    Files.createDirectories(dir.resolve("app"))
    Files.writeString(dir.resolve("app/build.gradle.kts"), "plugins {\n  id(\"com.android.application\")\n}\n")
    assertTrue(AndroidProjects.isAndroidProject(dir))
  }

  fun testLibraryPluginInVersionCatalogMakesAnAndroidProject() {
    Files.createDirectories(dir.resolve("gradle"))
    Files.writeString(dir.resolve("gradle/libs.versions.toml"), "[plugins]\nandroid-library = { id = \"com.android.library\" }\n")
    assertTrue(AndroidProjects.isAndroidProject(dir))
  }

  fun testPlainJavaProjectIsNotAndroid() {
    Files.writeString(dir.resolve("build.gradle"), "plugins { id 'java' }\n")
    assertFalse(AndroidProjects.isAndroidProject(dir))
    assertFalse(AndroidProjects.isAndroidProject(dir.resolve("missing")))
  }
}
