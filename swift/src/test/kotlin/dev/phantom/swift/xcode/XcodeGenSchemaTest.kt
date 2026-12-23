// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.xcode

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.jetbrains.yaml.schema.YamlJsonSchemaHighlightingInspection

class XcodeGenSchemaTest : BasePlatformTestCase() {
  override fun setUp() {
    super.setUp()
    myFixture.enableInspections(YamlJsonSchemaHighlightingInspection::class.java)
  }

  fun testOnlyProjectYmlWithTargetsOrIncludeIsXcodeGen() {
    assertTrue(XcodeGenSchemaProviderFactory.isXcodeGenSpec(myFixture.addFileToProject("a/project.yml", "name: App\ntargets: {}\n").virtualFile))
    assertTrue(XcodeGenSchemaProviderFactory.isXcodeGenSpec(myFixture.addFileToProject("b/project.yml", "include: [base.yml]\n").virtualFile))
    assertFalse(XcodeGenSchemaProviderFactory.isXcodeGenSpec(myFixture.addFileToProject("c/project.yml", "name: x\nversion: 1\n").virtualFile))
    assertFalse(XcodeGenSchemaProviderFactory.isXcodeGenSpec(myFixture.addFileToProject("d/other.yml", "targets: {}\n").virtualFile))
  }

  fun testTargetKeysAreCompleted() {
    myFixture.configureByText("project.yml", "name: App\ntargets:\n  App:\n    plat<caret>\n")
    myFixture.completeBasic()
    // the only variant is inserted at once, so there is no lookup list then
    val variants = myFixture.lookupElementStrings ?: listOf(myFixture.editor.document.text.lines().last { it.isNotBlank() }.trim())
    assertTrue(variants.toString(), variants.any { it.startsWith("platform") })
  }

  fun testUnknownTopLevelKeyAndTargetTypeAreReported() {
    myFixture.configureByText("project.yml", "name: App\ntarget: {}\ntargets:\n  App:\n    type: aplication\n    platform: iOS\n")
    val warnings = myFixture.doHighlighting(HighlightSeverity.WEAK_WARNING).mapNotNull { it.description }
    assertTrue(warnings.toString(), warnings.any { "target" in it })
    assertTrue(warnings.toString(), warnings.any { "aplication" in it || "Value should be one of" in it })
  }
}
