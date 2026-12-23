// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.ide.fileTemplates.FileTemplateManager
import com.intellij.ide.fileTemplates.FileTemplateUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class NewSwiftFileTest : BasePlatformTestCase() {
  private fun create(template: String, name: String): String {
    val directory = myFixture.psiManager.findDirectory(myFixture.tempDirFixture.findOrCreateDir("src"))!!
    val internal = FileTemplateManager.getInstance(project).getInternalTemplate(template)
    return FileTemplateUtil.createFromTemplate(internal, name, null, directory).containingFile.text
  }

  fun testPlainSwiftFile() {
    assertEquals("import Foundation\n\n", create(NewSwiftFileAction.TEMPLATE_FILE, "Model"))
  }

  // #Preview is a Swift macro, not a Velocity directive: the template keeps it verbatim
  fun testSwiftUiViewIsNamedAfterTheFileAndHasAPreview() {
    val text = create(NewSwiftFileAction.TEMPLATE_SWIFTUI_VIEW, "ContentView")
    assertTrue(text, text.contains("struct ContentView: View {"))
    assertTrue(text, text.contains("#Preview {\n    ContentView()\n}"))
  }

  fun testXcTestCase() {
    val text = create(NewSwiftFileAction.TEMPLATE_XCTEST_CASE, "MathTests")
    assertTrue(text, text.contains("final class MathTests: XCTestCase {"))
  }
}
