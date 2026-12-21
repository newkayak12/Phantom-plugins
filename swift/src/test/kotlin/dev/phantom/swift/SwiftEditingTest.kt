// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.redhat.devtools.lsp4ij.LanguageServersRegistry
import java.nio.file.Files

class SwiftEditingTest : BasePlatformTestCase() {
  fun testSwiftFilesHaveTheSwiftFileType() {
    assertSame(SwiftFileType.INSTANCE, FileTypeManager.getInstance().getFileTypeByFileName("main.swift"))
  }

  fun testSourceKitLspIsRegisteredWithLsp4ij() {
    assertNotNull(LanguageServersRegistry.getInstance().getServerDefinition("dev.phantom.swift.sourcekit-lsp"))
  }

  fun testPackageSwiftMakesASwiftDirectory() {
    val dir = myFixture.tempDirFixture.findOrCreateDir("pkg")
    assertFalse(SwiftProjects.isSwiftDirectory(dir))
    myFixture.addFileToProject("pkg/Package.swift", "// swift-tools-version: 6.0")
    assertTrue(SwiftProjects.isSwiftDirectory(dir))
  }

  fun testXcodeProjectMakesASwiftDirectory() {
    val dir = myFixture.tempDirFixture.findOrCreateDir("app")
    myFixture.tempDirFixture.findOrCreateDir("app/App.xcodeproj")
    assertTrue(SwiftProjects.isSwiftDirectory(dir))
  }

  fun testPackagesInSubfoldersMakeASwiftProjectFolder() {
    val dir = myFixture.tempDirFixture.findOrCreateDir("projects")
    assertFalse(SwiftProjects.containsSwiftDirectory(dir))
    myFixture.addFileToProject("projects/apps/alpha/Package.swift", "// swift-tools-version: 6.0")
    assertTrue(SwiftProjects.containsSwiftDirectory(dir))
    assertFalse(SwiftProjects.containsSwiftDirectory(dir, depth = 1))
  }

  fun testToolchainDirectoryFromSettingsWins() {
    val dir = Files.createTempDirectory("toolchain")
    val tool = Files.createFile(dir.resolve("sourcekit-lsp")).toFile().apply { setExecutable(true) }
    assertEquals(tool, SwiftToolchain.find("sourcekit-lsp", dir.toString()))
    assertNull(SwiftToolchain.find("swift", dir.toString()))
  }
}
