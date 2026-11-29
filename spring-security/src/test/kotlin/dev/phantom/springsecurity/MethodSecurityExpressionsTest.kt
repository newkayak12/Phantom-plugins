// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.springsecurity

import com.intellij.psi.PsiParameter
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase
import dev.phantom.springsecurity.core.UnknownSecurityFunctionInspection

class MethodSecurityExpressionsTest : LightJavaCodeInsightFixtureTestCase() {
  override fun getProjectDescriptor() = RealJdk

  override fun setUp() {
    super.setUp()
    myFixture.addClass("package org.springframework.security.access.prepost; public @interface PreAuthorize { String value(); }")
    myFixture.addClass("package org.springframework.security.core.parameters; public @interface P { String value(); }")
    myFixture.enableInspections(UnknownSecurityFunctionInspection::class.java)
  }

  private fun configure(expression: String, parameters: String = "long id, @P(\"acct\") String account") =
    myFixture.configureByText("Service.java", """
      import org.springframework.security.access.prepost.PreAuthorize;
      import org.springframework.security.core.parameters.P;
      public class Service {
          @PreAuthorize("$expression")
          void update($parameters) {}
          String plain() { return "hasRoles('X')"; }
      }
    """.trimIndent())

  fun testUnknownFunctionIsReported() {
    configure("hasRoles('ADMIN') or isAuthenticated() and @guard.check(#id) and not(hasRole('x')) and T(java.lang.Math).abs(1) > 0 and 'f(' == 'f('")
    val problems = myFixture.doHighlighting().filter { it.inspectionToolId == "PhantomUnknownSecurityFunction" }
      .map { myFixture.file.text.substring(it.startOffset, it.endOffset) + ": " + it.description }
    assertEquals(listOf("hasRoles: Spring Security has no expression function 'hasRoles'"), problems)
  }

  fun testParameterReferenceResolvesByNameAndByP() {
    configure("#id > 0 and #acct != null and #root != null")
    val text = myFixture.file.text
    val id = myFixture.file.findReferenceAt(text.indexOf("#id") + 1)?.resolve() as? PsiParameter
    assertEquals("id", id?.name)
    val account = myFixture.file.findReferenceAt(text.indexOf("#acct") + 1)?.resolve() as? PsiParameter
    assertEquals("account", account?.name)
    assertNull(myFixture.file.findReferenceAt(text.indexOf("#root") + 1)?.resolve())
  }
}
