// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.swift.simulator.SimulatorRunConfiguration

class SwiftTestRunLineMarkerTest : BasePlatformTestCase() {
  private val source = """
    import XCTest
    import Testing

    final class MathTests: XCTestCase {
      override func setUp() {}
      func testAdd() { XCTAssertEqual(1 + 1, 2) }
      private func helper() { let c = { 1 }; _ = c }
      func testAsync() async throws {}
    }

    class Plain { func testNotATest() {} }

    @Test func free() {}
    struct Suite {
      @Test("Named", .tags(.fast)) @MainActor func tagged() async {}
      func notMarked() {}
    }
  """.trimIndent()

  private fun markedNames(): List<String> {
    val contributor = SwiftTestRunLineMarkerContributor()
    return PsiTreeUtil.collectElements(myFixture.file) { it.firstChild == null && contributor.getInfo(it) != null }.map { it.text }
  }

  private fun element(name: String): PsiElement {
    val offset = Regex("""\b$name\b""").find(myFixture.file.text)!!.range.first
    return myFixture.file.findElementAt(offset)!!
  }

  fun testMarksXcTestAndSwiftTestingDeclarations() {
    myFixture.configureByText("MathTests.swift", source)
    assertEquals(listOf("MathTests", "testAdd", "testAsync", "free", "tagged"), markedNames())
    val tests = SwiftTestDeclarations.find(source).values.toList()
    assertTrue(tests.toString(), SwiftTestDeclaration("Suite", "tagged()", true) in tests)
    assertTrue(tests.toString(), SwiftTestDeclaration(null, "free()", true) in tests)
  }

  // Inside a package the icon runs swift test --filter in the package directory
  fun testPackageTestRunsSwiftTestFilter() {
    myFixture.addFileToProject("pkg/Package.swift", "// swift-tools-version: 6.0\n")
    myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject("pkg/Tests/MathTests/MathTests.swift", source).virtualFile)
    val configuration = ConfigurationContext(element("testAdd")).configuration!!.configuration as SwiftPmRunConfiguration
    assertEquals(SwiftPmCommand.TEST, configuration.options.command)
    assertEquals("MathTests/testAdd", configuration.options.product)
    assertTrue(configuration.options.packageDirectory!!.endsWith("/pkg"))
    val swiftTesting = ConfigurationContext(element("tagged")).configuration!!.configuration as SwiftPmRunConfiguration
    assertEquals("Suite/tagged\\(\\)", swiftTesting.options.product)
  }

  // In an Xcode project it runs xcodebuild test -only-testing with the file's folder as the test target
  fun testXcodeTestRunsOnlyTesting() {
    myFixture.tempDirFixture.findOrCreateDir("app/App.xcodeproj")
    myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject("app/AppTests/MathTests.swift", source).virtualFile)
    val configuration = ConfigurationContext(element("MathTests")).configuration!!.configuration as SimulatorRunConfiguration
    assertTrue(configuration.options.test)
    assertEquals("AppTests/MathTests", configuration.options.onlyTesting)
    assertEquals("App", configuration.options.scheme)
    assertTrue(configuration.options.container!!.endsWith("/App.xcodeproj"))
  }
}
