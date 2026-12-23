// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.projectImport.ProjectImportProvider
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

class AndroidProjectImportTest : BasePlatformTestCase() {
  private lateinit var dir: Path

  override fun setUp() {
    super.setUp()
    dir = Files.createTempDirectory("android-import")
  }

  override fun tearDown() {
    try {
      dir.toFile().deleteRecursively()
    } finally {
      super.tearDown()
    }
  }

  private fun file(relative: String, text: String): VirtualFile {
    val path = dir.resolve(relative)
    Files.createDirectories(path.parent)
    Files.writeString(path, text)
    return LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path)!!
  }

  fun testAndroidSettingsBuildFileAndFolderOpenTheFolder() {
    val settings = file("app/settings.gradle.kts", "include(\":app\")\n")
    val build = file("app/app/build.gradle.kts", "plugins { id(\"com.android.application\") }\n")
    val root = settings.parent
    assertEquals(root, AndroidProjectOpenProcessor.projectDirectory(root))
    assertEquals(root, AndroidProjectOpenProcessor.projectDirectory(settings))
    // A module's build file opens the build it belongs to
    assertEquals(root, AndroidProjectOpenProcessor.projectDirectory(build))
    assertEquals(root, AndroidProjectOpenProcessor.projectDirectory(build.parent))
  }

  fun testPlainGradleAndOtherFilesAreNotAndroidProjects() {
    val build = file("jvm/build.gradle.kts", "plugins { java }\n")
    val other = file("jvm/notes.txt", "com.android.application")
    assertNull(AndroidProjectOpenProcessor.projectDirectory(build))
    assertNull(AndroidProjectOpenProcessor.projectDirectory(build.parent))
    assertNull(AndroidProjectOpenProcessor.projectDirectory(other))
  }

  // Import project from external model lists the provider, which hands the folder to the open processor
  fun testImportProviderIsListedAndOpensWithTheProcessor() {
    val provider = ProjectImportProvider.PROJECT_IMPORT_PROVIDER.findExtensionOrFail(AndroidProjectImportProvider::class.java)
    assertEquals("Android (Gradle)", provider.name)
    val settings = file("lib/settings.gradle", "include ':lib'\n")
    file("lib/lib/build.gradle", "plugins { id 'com.android.library' }\n")
    assertTrue(provider.canImport(settings, null))
    assertTrue(provider.canImport(settings.parent, null))
    assertTrue((provider.builder as AndroidProjectImportBuilder).getProjectOpenProcessor().canOpenProject(settings.parent))
  }
}
