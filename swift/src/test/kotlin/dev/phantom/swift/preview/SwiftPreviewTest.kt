// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.preview

import com.intellij.openapi.util.SystemInfo
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.io.File
import java.nio.file.Files

class SwiftPreviewTest : BasePlatformTestCase() {
  private val source = """
    |import SwiftUI
    |
    |struct Card: View {
    |  var title: String
    |  var body: some View { Text(title) }
    |}
    |
    |#Preview {
    |  Card(title: "One")
    |}
    |
    |#Preview("Dark", traits: .sizeThatFitsLayout) {
    |  @Previewable @State var on = true
    |  VStack { Card(title: "\(on)") }
    |}
    |
    |struct Card_Previews: PreviewProvider {
    |  static var previews: some View { Card(title: "Old") }
    |}
    |// #Preview { in a comment }
    |""".trimMargin()

  fun testFindsPreviewMacrosAndProviders() {
    val previews = SwiftPreviews.find(source)
    assertEquals(listOf("Preview 1", "Dark", "Card_Previews"), previews.map { it.name })
    assertEquals("\n  Card(title: \"One\")\n", previews[0].body)
    assertTrue(previews[1].body!!.contains("VStack { Card(title: \"\\(on)\") }"))
    assertEquals("Card_Previews", previews[2].provider)
    assertEquals(source.indexOf("#Preview"), previews[0].offset)
    assertEquals(source.indexOf("Card_Previews"), previews[2].offset)
  }

  // A preview still being typed has no closing brace yet and is left out
  fun testUnfinishedPreviewIsSkipped() {
    assertEmpty(SwiftPreviews.find("#Preview {\n  Text(\"a\")\n"))
  }

  fun testPreviewLibrarySourceKeepsLinesAndAddsThunks() {
    val text = "@main\nstruct App: App {}\n" + source
    val previews = SwiftPreviews.find(text)
    val dylib = PreviewSource.dylib(text, "My-App", previews)
    val lines = dylib.lines()
    assertTrue(lines[0].startsWith("@testable import My_App; import SwiftUI; import UIKit; "))
    // Every line of the file keeps its number, so compiler errors point at the user's file
    assertEquals(text.lines().indexOfFirst { "Card_Previews" in it }, lines.indexOfFirst { "Card_Previews" in it })
    assertEquals(text.lines().last(), lines[text.lines().size - 1])
    assertEquals("     ", lines[0].substringAfter("import UIKit; "))
    assertFalse(dylib.substringBefore("@MainActor @ViewBuilder").contains("#Preview(\"Dark\""))
    assertFalse(dylib.substringBefore("@MainActor @ViewBuilder").contains("Card(title: \"One\")"))
    assertTrue(dylib.contains("struct Card_Previews: PreviewProvider"))
    assertTrue(dylib.contains("private func phantomPreview0() -> some View {\n  Card(title: \"One\")\n}"))
    assertTrue(dylib.contains("  @State var on = true"))
    assertFalse(dylib.contains("@Previewable"))
    assertTrue(dylib.contains("private func phantomPreview2() -> some View { Card_Previews.previews }"))
    assertTrue(dylib.contains("@_cdecl(\"phantom_preview_2\")"))
    assertTrue(dylib.contains("UIHostingController(rootView: AnyView(phantomPreview1()))"))
  }

  fun testMainAttributeAfterOtherAttributes() {
    val dylib = PreviewSource.dylib("@MainActor @main\nstruct A {}\nlet s = \"@main\"\n", "A", emptyList())
    assertTrue(dylib.contains("@MainActor      \n"))
    assertTrue(dylib.contains("let s = \"@main\""))
  }

  fun testBuildErrorsAreKeptAndNamedAfterTheUsersFile() {
    val output = "/gen/Preview3.swift:3:5: \u001B[1;31merror: \u001B[0mcannot find 'Car' in scope\nwarning: x\n"
    assertEquals("/src/Card.swift:3:5: error: cannot find 'Car' in scope", PreviewSource.errors(output, "/gen/Preview3.swift", "/src/Card.swift"))
  }

  private val log = """
    |SwiftDriver Cards normal arm64 com.apple.xcode.tools.swift.compiler (in target 'Cards' from project 'Cards')
    |    cd /Users/me/My\ Cards
    |    builtin-SwiftDriver -- /Applications/Xcode.app/Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr/bin/swiftc -module-name Cards -Onone @/d/Cards.SwiftFileList -DDEBUG -sdk /X/iPhoneSimulator18.2.sdk -target arm64-apple-ios17.0-simulator -I /d/Products/Debug-iphonesimulator -I/d/include -F /d/Frameworks -o /d/out.o -c -j10
    |SwiftDriver App normal arm64 com.apple.xcode.tools.swift.compiler
    |    builtin-SwiftDriver -- swiftc -module-name App /Users/me/My\ Cards/App/AppView.swift "/Users/me/My Cards/App/Other.swift" -target arm64-apple-ios17.0-simulator
    |Ld /d/App normal
    |""".trimMargin()

  fun testParsesSwiftCompilesOfAnXcodebuildLog() {
    val modules = PreviewCommands.parseDriverCommands(log)
    assertEquals(listOf("Cards", "App"), modules.map { it.module })
    val cards = modules[0]
    assertEquals("arm64-apple-ios17.0-simulator", cards.target)
    assertEquals("/X/iPhoneSimulator18.2.sdk", cards.sdk)
    assertEquals(listOf("/d/Products/Debug-iphonesimulator", "/d/include"), cards.searchPaths)
    assertEquals(listOf("/d/Frameworks"), cards.frameworkPaths)
    assertEquals("/d/Cards.SwiftFileList", cards.fileList)
    assertEquals(listOf("/Users/me/My Cards/App/AppView.swift", "/Users/me/My Cards/App/Other.swift"), modules[1].files)
    val fileLists = mapOf("/d/Cards.SwiftFileList" to listOf("/Users/me/My Cards/Sources/Cards/Card.swift"))
    assertEquals("Cards", PreviewCommands.moduleOf("/Users/me/My Cards/Sources/Cards/Card.swift", modules) { fileLists[it].orEmpty() }?.module)
    assertEquals("App", PreviewCommands.moduleOf("/Users/me/My Cards/App/Other.swift", modules) { emptyList() }?.module)
    assertNull(PreviewCommands.moduleOf("/elsewhere.swift", modules) { emptyList() })
  }

  fun testFindsModuleWhenXcodeResolvesSourceSymlinks() {
    if (SystemInfo.isWindows) return
    val dir = Files.createTempDirectory("swift-source-path").toFile()
    try {
      val source = File(dir, "Card.swift").apply { createNewFile() }
      val alias = Files.createSymbolicLink(dir.toPath().resolve("Alias.swift"), source.toPath())
      val modules = PreviewCommands.parseDriverCommands(log)
      val readFileList: (String) -> List<String> = { listOf(source.canonicalPath) }
      assertEquals("Cards", PreviewCommands.moduleOf(alias.toString(), modules, readFileList)?.module)
    }
    finally {
      dir.deleteRecursively()
    }
  }

  fun testXcodebuildCommands() {
    val pkg = PreviewProject("/p", null, "Cards")
    val build = PreviewCommands.xcodebuild(pkg, "Cards-Package", "UDID", "/p/.build/phantom-preview/DerivedData")
    assertEquals(
      listOf(
        "xcodebuild", "-scheme", "Cards-Package", "-configuration", "Debug", "-destination", "platform=iOS Simulator,id=UDID",
        "-derivedDataPath", "/p/.build/phantom-preview/DerivedData", "build", "ENABLE_TESTABILITY=YES", "ONLY_ACTIVE_ARCH=YES",
        "COMPILER_INDEX_STORE_ENABLE=NO",
      ),
      build.getCommandLineList(null),
    )
    val app = PreviewProject("/a", "App.xcworkspace")
    val settings = PreviewCommands.xcodebuild(app, "App", "U", "/d", settings = true).getCommandLineList(null)
    assertEquals(listOf("xcodebuild", "-workspace", "App.xcworkspace", "-scheme", "App"), settings.take(5))
    assertTrue(settings.containsAll(listOf("-showBuildSettings", "-json")))
    assertEquals(listOf("xcodebuild", "-list", "-json"), PreviewCommands.list(pkg).getCommandLineList(null))
    assertEquals("-project", PreviewCommands.list(PreviewProject("/a", "App.xcodeproj")).getCommandLineList(null)[3])
  }

  fun testSchemeAndAppChoice() {
    assertEquals("Cards-Package", PreviewCommands.scheme(listOf("Cards", "Cards-Package"), PreviewProject("/p", null, "Cards")))
    assertEquals("App", PreviewCommands.scheme(listOf("Widgets", "App"), PreviewProject("/a", "App.xcodeproj")))
    assertEquals("Widgets", PreviewCommands.scheme(listOf("Widgets"), PreviewProject("/a", "App.xcodeproj")))
    assertNull(PreviewCommands.scheme(emptyList(), PreviewProject("/a", "App.xcodeproj")))
    val json = """[{"target": "Kit", "buildSettings": {"WRAPPER_EXTENSION": "framework"}},
      {"target": "App", "buildSettings": {"WRAPPER_EXTENSION": "app", "CODESIGNING_FOLDER_PATH": "/d/App.app", "PRODUCT_BUNDLE_IDENTIFIER": "com.x.app"}}]"""
    assertEquals("/d/App.app" to "com.x.app", PreviewCommands.app(json))
    assertNull(PreviewCommands.app("not json"))
  }

  fun testPreviewLibraryAndSimulatorCommands() {
    val module = PreviewCommands.parseDriverCommands(log)[0]
    val dylib = PreviewCommands.dylib(module, "arm64", "/d/Products", "/g/Preview4.swift", "/g/Preview4.dylib", listOf("/d/Products/Cards.o"))
      .getCommandLineList(null)
    assertEquals(listOf("xcrun", "--sdk", "iphonesimulator", "swiftc", "-emit-library"), dylib.take(5))
    assertEquals("Preview4_Cards", dylib[dylib.indexOf("-module-name") + 1])
    assertEquals("arm64-apple-ios17.0-simulator", dylib[dylib.indexOf("-target") + 1])
    assertTrue(dylib.joinToString(" ").contains("-Xlinker -undefined -Xlinker dynamic_lookup /d/Products/Cards.o /g/Preview4.swift -o /g/Preview4.dylib"))
    assertEquals(1, dylib.count { it == "/d/Products" } - 1)
    val launch = PreviewCommands.launch("U", "com.x.app", "/c/agent.dylib", "/p/.build/phantom-preview")
    assertEquals(listOf("xcrun", "simctl", "launch", "--terminate-running-process", "U", "com.x.app"), launch.getCommandLineList(null))
    assertEquals("/c/agent.dylib", launch.environment["SIMCTL_CHILD_DYLD_INSERT_LIBRARIES"])
    assertEquals("/p/.build/phantom-preview", launch.environment["SIMCTL_CHILD_PHANTOM_PREVIEW_DIR"])
    assertEquals("arm64-apple-ios16.0-simulator", PreviewCommands.agent("arm64", "a.swift", "i.c", "/c")[1].getCommandLineList(null).let { it[it.indexOf("-target") + 1] })
    assertTrue(PreviewCommands.hostInfoPlist().contains("<string>dev.phantom.PreviewHost</string>"))
  }

  fun testAgentProtocol() {
    assertEquals("7\tload\t/a b/P.dylib\tphantom_preview_1", PreviewCommands.command(7, "load", "/a b/P.dylib", PreviewSource.symbol(1)))
    assertNull(PreviewCommands.status("6\tok", 7))
    assertTrue(PreviewCommands.status("7\tok\n", 7)!!.isSuccess)
    assertEquals("symbol not found", PreviewCommands.status("7\terror\tsymbol not found", 7)!!.exceptionOrNull()!!.message)
  }

  fun testFullXcodeIsRequired() {
    assertTrue(PreviewCommands.isFullXcode("/Applications/Xcode.app/Contents/Developer\n"))
    assertFalse(PreviewCommands.isFullXcode("/Library/Developer/CommandLineTools"))
    assertFalse(PreviewCommands.isFullXcode(""))
  }

  fun testSavePlans() {
    val file = "/p/Card.swift"
    assertEquals(PreviewPlan(build = true, launch = true), PreviewCommands.plan(false, emptyList(), file, isPackage = true, injectFailed = false))
    assertEquals(PreviewPlan(build = false, launch = false), PreviewCommands.plan(true, listOf(file), file, isPackage = false, injectFailed = false))
    assertEquals(PreviewPlan(build = true, launch = false), PreviewCommands.plan(true, listOf(file, "/p/Model.swift"), file, isPackage = true, injectFailed = false))
    assertEquals(PreviewPlan(build = true, launch = true), PreviewCommands.plan(true, listOf("/p/Model.swift"), file, isPackage = false, injectFailed = false))
    assertEquals(PreviewPlan(build = true, launch = true), PreviewCommands.plan(true, listOf(file), file, isPackage = false, injectFailed = true))
  }

  fun testGutterIconsAndProject() {
    myFixture.addFileToProject("pkg/Package.swift", "// swift-tools-version: 5.9\n")
    val file = myFixture.addFileToProject("pkg/Sources/Views/Card.swift", source)
    myFixture.configureFromExistingVirtualFile(file.virtualFile)
    val marked = PsiTreeUtil.collectElements(myFixture.file) { it.firstChild == null && SwiftPreviewLineMarkerProvider.indexAt(it) != null }
    assertEquals(listOf("#Preview", "#Preview", "Card_Previews"), marked.map { it.text })
    val pkg = PreviewProject.of(file.virtualFile, null)!!
    assertEquals("Views", pkg.target)
    assertTrue(pkg.isPackage)
    myFixture.tempDirFixture.findOrCreateDir("app/App.xcodeproj")
    val appFile = myFixture.addFileToProject("app/App/View.swift", "").virtualFile
    assertEquals("App.xcodeproj", PreviewProject.of(appFile, null)!!.container)
    assertNull(PreviewProject.of(myFixture.addFileToProject("other/View.swift", "").virtualFile, null))
  }

  /**
   * The whole path on a Mac with Xcode and an iOS simulator: build a package, launch the host, inject a preview, switch
   * to another and take a screenshot. Skipped elsewhere (CI runs on Linux; Command Line Tools have no simulator).
   */
  fun testRunsPackagePreviewInSimulator() {
    if (!SystemInfo.isMac || SwiftPreviewSession.xcodeProblem() != null) return
    val device = runCatching { dev.phantom.swift.simulator.Simctl.devices() }.getOrDefault(emptyList())
      .filter { it.runtime.startsWith("iOS") }.minByOrNull { !it.booted } ?: return
    val dir = Files.createTempDirectory("phantom-preview").toFile()
    try {
      File(dir, "Package.swift").writeText(
        """
        |// swift-tools-version:5.9
        |import PackageDescription
        |let package = Package(name: "Cards", platforms: [.iOS(.v17)], products: [.library(name: "Cards", targets: ["Cards"])], targets: [.target(name: "Cards")])
        |""".trimMargin(),
      )
      val card = File(dir, "Sources/Cards/Card.swift").apply { parentFile.mkdirs() }
      card.writeText(source)
      val session = SwiftPreviewSession()
      val request = SwiftPreviewSession.Request(PreviewProject(dir.path, null, "Cards"), card.path, source, SwiftPreviews.find(source), 0, device.udid, emptySet())
      val result = session.preview(request)
      assertTrue((result as? PreviewResult.Failure)?.message, result is PreviewResult.Live)
      assertTrue(session.show(1) is PreviewResult.Live)
      assertNotNull(session.screenshot())
      val broken = source.replace("Card(title: \"One\")", "Car(title: 1)")
      val failure = session.preview(request.copy(text = broken, previews = SwiftPreviews.find(broken), saved = setOf(card.path)))
      assertTrue((failure as PreviewResult.Failure).message, failure.message.contains(card.path))
    } finally {
      File(dir.path).deleteRecursively()
    }
  }
}
