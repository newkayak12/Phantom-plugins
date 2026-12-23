// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.plist

import com.intellij.ide.highlighter.XmlFileType
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PlistTest : BasePlatformTestCase() {
  private val plist = """
    <?xml version="1.0" encoding="UTF-8"?>
    <plist version="1.0">
    <dict>
      <key>NSCamera<caret>UsageDescription</key>
      <string>Scan receipts</string>
      <key>MyOwnKey</key>
      <string>x</string>
    </dict>
    </plist>
  """.trimIndent()

  fun testPlistAndEntitlementsAreXml() {
    assertEquals(XmlFileType.INSTANCE, FileTypeManager.getInstance().getFileTypeByFileName("Info.plist"))
    assertEquals(XmlFileType.INSTANCE, FileTypeManager.getInstance().getFileTypeByFileName("App.entitlements"))
  }

  private fun docAtCaret(name: String, text: String): String? {
    myFixture.configureByText(name, text)
    val provider = PlistKeyDocumentationProvider()
    val context = myFixture.file.findElementAt(myFixture.caretOffset)
    val element = provider.getCustomDocumentationElement(myFixture.editor, myFixture.file, context, myFixture.caretOffset) ?: return null
    return provider.generateDoc(element, context)
  }

  fun testKnownKeyIsDocumented() {
    val doc = docAtCaret("Info.plist", plist)!!
    assertTrue(doc, doc.contains("NSCameraUsageDescription") && doc.contains("camera"))
  }

  fun testUnknownKeyAndOtherXmlHaveNoDocumentation() {
    assertNull(docAtCaret("Info.plist", plist.replace("NSCamera<caret>UsageDescription", "NSCameraUsageDescription").replace("MyOwn", "My<caret>Own")))
    assertNull(docAtCaret("pom.xml", plist))
  }

  fun testEveryKeyHasAMessage() {
    for (key in PlistKeyDocumentationProvider.KEYS) assertFalse(key, dev.phantom.swift.SwiftBundle.message("plist.key.$key").startsWith("!"))
  }
}
