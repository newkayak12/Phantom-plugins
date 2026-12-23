// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class SwiftMainRunLineMarkerTest : BasePlatformTestCase() {
  private fun markedNames(): List<String> {
    val contributor = SwiftTestRunLineMarkerContributor()
    return PsiTreeUtil.collectElements(myFixture.file) { it.firstChild == null && contributor.getInfo(it) != null }.map { it.text }
  }

  private fun runAt(text: String): SwiftPmRunConfiguration {
    val element = myFixture.file.findElementAt(myFixture.file.text.indexOf(text))!!
    return ConfigurationContext(element).configuration!!.configuration as SwiftPmRunConfiguration
  }

  override fun setUp() {
    super.setUp()
    myFixture.addFileToProject("pkg/Package.swift", "// swift-tools-version: 6.0\n")
  }

  // The first code of main.swift gets the icon, which runs swift run with the target folder as product
  fun testMainSwiftRunsItsTarget() {
    myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject("pkg/Sources/hello/main.swift", "// Entry\nimport Foundation\nprint(1)\n").virtualFile)
    assertEquals(listOf("import"), markedNames())
    val configuration = runAt("import")
    assertEquals(SwiftPmCommand.RUN, configuration.options.command)
    assertEquals("hello", configuration.options.product)
    assertTrue(configuration.options.packageDirectory!!.endsWith("/pkg"))
  }

  fun testMainAttributeRunsItsTarget() {
    myFixture.configureFromExistingVirtualFile(
      myFixture.addFileToProject("pkg/Sources/Tool/Commands/Tool.swift", "@main\nstruct Tool { static func main() {} }\n").virtualFile,
    )
    assertEquals(listOf("@main"), markedNames())
    assertEquals("Tool", runAt("@main").options.product)
  }

  // Outside Sources/<target> of a package there is no SwiftPM product to run
  fun testNoIconOutsideAPackageTarget() {
    myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject("app/main.swift", "@main struct App {}\n").virtualFile)
    assertEmpty(markedNames())
    myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject("pkg/Sources/Lib/Lib.swift", "public func f() {}\n").virtualFile)
    assertEmpty(markedNames())
  }
}
