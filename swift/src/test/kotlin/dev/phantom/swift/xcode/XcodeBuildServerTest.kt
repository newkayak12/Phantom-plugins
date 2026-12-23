// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.xcode

import com.intellij.openapi.application.WriteAction
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.io.File
import java.nio.file.Path

// xcodebuild needs Xcode, so these check the folder detection and the commands, not a real run
class XcodeBuildServerTest : BasePlatformTestCase() {
  private val root get() = myFixture.tempDirFixture.getFile(".")!!

  fun testAppWithXcodeProjectNeedsSetup() {
    myFixture.addFileToProject("App/App.xcodeproj/project.pbxproj", "")
    val swift = myFixture.addFileToProject("App/Sources/View.swift", "").virtualFile
    val setup = XcodeBuildServer.setupNeeded(swift, root)!!
    assertEquals("App", setup.folder.name)
    assertFalse(setup.generate)
  }

  fun testAppWithBuildServerJsonNeedsNoSetup() {
    myFixture.addFileToProject("App/App.xcodeproj/project.pbxproj", "")
    myFixture.addFileToProject("App/buildServer.json", "{}")
    val swift = myFixture.addFileToProject("App/Sources/View.swift", "").virtualFile
    assertNull(XcodeBuildServer.setupNeeded(swift, root))
  }

  fun testCompileCommandsNeedNoSetupUntilTheProjectChanges() {
    val pbxproj = myFixture.addFileToProject("App/App.xcodeproj/project.pbxproj", "").virtualFile
    val commands = myFixture.addFileToProject("App/compile_commands.json", "[]").virtualFile
    val swift = myFixture.addFileToProject("App/Sources/View.swift", "").virtualFile
    WriteAction.runAndWait<Throwable> {
      pbxproj.setBinaryContent(ByteArray(0), -1, 1_000)
      commands.setBinaryContent("[]".toByteArray(), -1, 2_000)
    }
    assertNull(XcodeBuildServer.setupNeeded(swift, root))
    WriteAction.runAndWait<Throwable> { pbxproj.setBinaryContent(ByteArray(0), -1, 3_000) }
    val setup = XcodeBuildServer.setupNeeded(swift, root)!!
    assertTrue(setup.refresh)
    assertFalse(setup.generate)
  }

  // An XcodeGen app linking a local package from a subfolder: the app file needs the project generated, the package file nothing
  fun testXcodeGenAppNextToLocalPackage() {
    myFixture.addFileToProject("App/project.yml", "packages:\n  TKKit:\n    path: TKKit\n")
    myFixture.addFileToProject("App/TKKit/Package.swift", "")
    val app = myFixture.addFileToProject("App/App/RustCore.swift", "import TKKit").virtualFile
    val setup = XcodeBuildServer.setupNeeded(app, root)!!
    assertEquals("App", setup.folder.name)
    assertTrue(setup.generate)

    val lib = myFixture.addFileToProject("App/TKKit/Sources/TKKit/TKKit.swift", "").virtualFile
    assertNull(XcodeBuildServer.setupNeeded(lib, root))
  }

  fun testPackageSwiftOutsideTheTargetsDoesNotHideTheBanner() {
    myFixture.addFileToProject("Repo/Package.swift", "")
    myFixture.addFileToProject("Repo/App/App.xcodeproj/project.pbxproj", "")
    val app = myFixture.addFileToProject("Repo/App/Main.swift", "").virtualFile
    assertEquals("App", XcodeBuildServer.setupNeeded(app, root)?.folder?.name)
    val lib = myFixture.addFileToProject("Repo/Sources/Lib/Lib.swift", "").virtualFile
    assertNull(XcodeBuildServer.setupNeeded(lib, root))
  }

  fun testPackageNeedsNoSetup() {
    myFixture.addFileToProject("Pkg/Package.swift", "")
    myFixture.addFileToProject("Pkg/Demo.xcodeproj/project.pbxproj", "")
    val swift = myFixture.addFileToProject("Pkg/Sources/Lib/Lib.swift", "").virtualFile
    assertNull(XcodeBuildServer.setupNeeded(swift, root))
  }

  fun testWorkspaceIsPreferred() {
    myFixture.addFileToProject("W/App.xcodeproj/project.pbxproj", "")
    myFixture.addFileToProject("W/App.xcworkspace/contents.xcworkspacedata", "")
    val dir = myFixture.addFileToProject("W/a.swift", "").virtualFile.parent
    assertEquals("App.xcworkspace", XcodeBuildServer.container(dir)?.name)
  }

  fun testCommands() {
    val dir = Path.of("/work/App")
    assertEquals(
      listOf("xcodebuild", "-list", "-json", "-workspace", "App.xcworkspace"),
      XcodeBuildServer.listCommand(dir, "App.xcworkspace").getCommandLineList(null),
    )
    val build = XcodeBuildServer.buildCommand(dir, "App.xcodeproj", "My App", "generic/platform=iOS Simulator", Path.of("/dd"))
    assertEquals(
      listOf(
        "xcodebuild", "-project", "App.xcodeproj", "-scheme", "My App", "-destination", "generic/platform=iOS Simulator",
        "-derivedDataPath", "/dd", "CODE_SIGNING_ALLOWED=NO", "build",
      ),
      build.getCommandLineList(null),
    )
    assertEquals(dir, build.workingDirectory)
    assertFalse("-destination" in XcodeBuildServer.buildCommand(dir, "App.xcodeproj", "Mac", null, Path.of("/dd")).getCommandLineList(null))
    assertEquals(listOf("/opt/homebrew/bin/xcodegen", "generate"), XcodeBuildServer.generateCommand(File("/opt/homebrew/bin/xcodegen"), dir).getCommandLineList(null))
  }

  fun testSchemesFromXcodebuildList() {
    val project = """{"project": {"configurations": ["Debug", "Release"], "name": "App", "schemes": ["App", "App Tests"], "targets": ["App"]}}"""
    assertEquals(listOf("App", "App Tests"), XcodeBuildServer.parseSchemes(project))
    assertEquals(listOf("W"), XcodeBuildServer.parseSchemes("""{"workspace": {"name": "W", "schemes": ["W"]}}"""))
    assertEquals(emptyList<String>(), XcodeBuildServer.parseSchemes("xcodebuild: error: requires Xcode"))
  }
}
