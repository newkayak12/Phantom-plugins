// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.xcode

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.io.File
import java.nio.file.Path

// xcodebuild and xcode-build-server need Xcode, so these check the folder detection and the commands, not a real run
class XcodeBuildServerTest : BasePlatformTestCase() {
  fun testFolderWithOnlyAnXcodeProjectNeedsSetup() {
    myFixture.addFileToProject("App/App.xcodeproj/project.pbxproj", "")
    val swift = myFixture.addFileToProject("App/Sources/View.swift", "").virtualFile
    val root = swift.parent.parent.parent
    assertEquals("App", XcodeBuildServer.folderNeedingSetup(swift, root)?.name)

    myFixture.addFileToProject("App/buildServer.json", "{}")
    assertNull(XcodeBuildServer.folderNeedingSetup(swift, root))
  }

  fun testPackageNeedsNoSetup() {
    myFixture.addFileToProject("Pkg/Package.swift", "")
    myFixture.addFileToProject("Pkg/Demo.xcodeproj/project.pbxproj", "")
    val swift = myFixture.addFileToProject("Pkg/Sources/Lib/Lib.swift", "").virtualFile
    assertNull(XcodeBuildServer.folderNeedingSetup(swift, swift.parent.parent.parent.parent))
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
    val config = XcodeBuildServer.configCommand(File("/opt/homebrew/bin/xcode-build-server"), dir, "App.xcodeproj", "My App")
    assertEquals(listOf("/opt/homebrew/bin/xcode-build-server", "config", "-project", "App.xcodeproj", "-scheme", "My App"), config.getCommandLineList(null))
    assertEquals(dir, config.workingDirectory)
  }

  fun testSchemesFromXcodebuildList() {
    val project = """{"project": {"configurations": ["Debug", "Release"], "name": "App", "schemes": ["App", "App Tests"], "targets": ["App"]}}"""
    assertEquals(listOf("App", "App Tests"), XcodeBuildServer.parseSchemes(project))
    assertEquals(listOf("W"), XcodeBuildServer.parseSchemes("""{"workspace": {"name": "W", "schemes": ["W"]}}"""))
    assertEquals(emptyList<String>(), XcodeBuildServer.parseSchemes("xcodebuild: error: requires Xcode"))
  }
}
