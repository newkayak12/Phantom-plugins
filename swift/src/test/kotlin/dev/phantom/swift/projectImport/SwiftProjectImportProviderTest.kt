// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.projectImport

import com.intellij.projectImport.DeprecatedProjectBuilderForImport
import com.intellij.projectImport.ProjectImportProvider
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.swift.SwiftProjectOpenProcessor

class SwiftProjectImportProviderTest : BasePlatformTestCase() {
  private val provider get() =
    ProjectImportProvider.PROJECT_IMPORT_PROVIDER.findExtensionOrFail(SwiftProjectImportProvider::class.java)

  fun testOffersNewProjectOnlyAndOpensThroughTheSwiftProcessor() {
    assertTrue(provider.canCreateNewProject())
    assertFalse(provider.canImportModule())
    val builder = provider.builder as DeprecatedProjectBuilderForImport
    assertInstanceOf(builder.getProjectOpenProcessor(), SwiftProjectOpenProcessor::class.java)
  }

  fun testPackageAndXcodeProjectImportTheirFolder() {
    val manifest = myFixture.addFileToProject("pkg/Package.swift", "// swift-tools-version: 6.0").virtualFile
    assertTrue(provider.canImport(manifest, null))
    assertEquals(manifest.parent.path, provider.getPathToBeImported(manifest))
    val app = myFixture.tempDirFixture.findOrCreateDir("app")
    val xcodeproj = myFixture.tempDirFixture.findOrCreateDir("app/App.xcodeproj")
    assertTrue(provider.canImport(xcodeproj, null))
    assertEquals(app.path, provider.getPathToBeImported(xcodeproj))
  }

  fun testOtherFoldersAreNotOffered() {
    val dir = myFixture.tempDirFixture.findOrCreateDir("plain")
    assertFalse(provider.canImport(dir, null))
  }
}
