// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.projectImport.ProjectImportProvider
import com.intellij.projectImport.ProjectOpenProcessor
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class RustProjectOpenProcessorTest : BasePlatformTestCase() {
  private val processor get() = ProjectOpenProcessor.EXTENSION_POINT_NAME.findExtensionOrFail(RustProjectOpenProcessor::class.java)

  fun testPackageFolderAndCargoTomlOpenTheFolder() {
    val manifest = myFixture.addFileToProject("pkg/Cargo.toml", "[package]\nname = \"pkg\"\n").virtualFile
    val dir = manifest.parent
    assertTrue(processor.canOpenProject(dir))
    assertTrue(processor.canOpenProject(manifest))
    assertEquals(dir, RustProjectOpenProcessor.projectDirectory(manifest))
  }

  fun testOtherFoldersAndFilesAreNotCargoProjects() {
    val dir = myFixture.tempDirFixture.findOrCreateDir("plain")
    val file = myFixture.addFileToProject("plain/main.rs", "").virtualFile
    assertFalse(processor.canOpenProject(dir))
    assertFalse(processor.canOpenProject(file))
  }

  // Import project from external model lists the provider, which hands the folder to the open processor
  fun testImportProviderOpensWithTheProcessor() {
    val provider = ProjectImportProvider.PROJECT_IMPORT_PROVIDER.findExtensionOrFail(CargoProjectImportProvider::class.java)
    assertEquals("Rust (Cargo)", provider.name)
    val manifest = myFixture.addFileToProject("app/Cargo.toml", "[package]\nname = \"app\"\n").virtualFile
    assertTrue(provider.canImport(manifest, null))
    assertTrue(provider.canImport(manifest.parent, null))
    assertFalse(provider.canImport(myFixture.tempDirFixture.findOrCreateDir("empty"), null))
    assertSame(processor, (provider.builder as CargoProjectImportBuilder).getProjectOpenProcessor())
  }
}
