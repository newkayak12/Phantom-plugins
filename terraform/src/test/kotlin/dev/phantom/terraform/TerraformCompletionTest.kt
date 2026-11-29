// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.terraform

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class TerraformCompletionTest : BasePlatformTestCase() {
  private fun complete(text: String): List<String> {
    myFixture.configureByText("main.tf", text)
    myFixture.completeBasic()
    return myFixture.lookupElementStrings.orEmpty()
  }

  fun testTopLevelBlockTypes() {
    val items = complete("mo<caret>")
    assertTrue(items.toString(), "module" in items && "moved" in items)
    assertFalse(items.toString(), "most_recent" in items)
  }

  fun testResourceTypesInTheFirstLabel() {
    val items = complete("resource \"aws_s3<caret>\" \"b\" {}")
    assertTrue(items.toString(), "aws_s3_bucket" in items)
    assertTrue(items.toString(), "aws_s3_bucket_policy" in items)
    assertFalse(items.toString(), "aws_ami" in items)
  }

  fun testArgumentsOfTheResourceType() {
    val items = complete("resource \"aws_instance\" \"web\" {\n  ami = \"x\"\n  in<caret>\n}")
    assertTrue(items.toString(), "instance_type" in items)
    assertTrue(items.toString(), "iam_instance_profile" in items)
    assertFalse(items.toString(), "bucket" in items)
  }

  fun testMetaArgumentsAndDataSources() {
    myFixture.configureByText("main.tf", "data \"aws_ami\" \"u\" {\n  <caret>\n}")
    myFixture.completeBasic()
    val items = myFixture.lookupElementStrings.orEmpty()
    assertTrue(items.toString(), "most_recent" in items && "count" in items)
  }

  fun testNoArgumentNamesInsideAnExpression() {
    val items = complete("resource \"aws_instance\" \"web\" {\n  ami = in<caret>\n}")
    assertFalse(items.toString(), "instance_type" in items)
  }
}
