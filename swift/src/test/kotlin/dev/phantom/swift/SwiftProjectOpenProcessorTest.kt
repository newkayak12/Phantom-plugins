// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.projectImport.ProjectOpenProcessor
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class SwiftProjectOpenProcessorTest : BasePlatformTestCase() {
  private val processor get() = ProjectOpenProcessor.EXTENSION_POINT_NAME.findExtensionOrFail(SwiftProjectOpenProcessor::class.java)

  fun testPackageFolderAndPackageSwiftOpenTheFolder() {
    val manifest = myFixture.addFileToProject("pkg/Package.swift", "// swift-tools-version: 6.0").virtualFile
    val dir = manifest.parent
    assertTrue(processor.canOpenProject(dir))
    assertTrue(processor.canOpenProject(manifest))
    assertEquals(dir, SwiftProjectOpenProcessor.projectDirectory(manifest))
  }

  fun testXcodeProjectOpensItsParent() {
    val dir = myFixture.tempDirFixture.findOrCreateDir("app")
    val xcodeproj = myFixture.tempDirFixture.findOrCreateDir("app/App.xcodeproj")
    assertEquals(dir, SwiftProjectOpenProcessor.projectDirectory(xcodeproj))
    assertTrue(processor.canOpenProject(dir))
  }

  fun testOtherFoldersAndFilesAreNotSwiftProjects() {
    val dir = myFixture.tempDirFixture.findOrCreateDir("plain")
    val file = myFixture.addFileToProject("plain/main.swift", "").virtualFile
    assertFalse(processor.canOpenProject(dir))
    assertFalse(processor.canOpenProject(file))
  }
}
