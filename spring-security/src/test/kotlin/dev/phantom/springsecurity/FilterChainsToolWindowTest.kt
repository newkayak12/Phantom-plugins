// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.springsecurity

import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase
import dev.phantom.springsecurity.core.FilterChainRows
import dev.phantom.springsecurity.core.FilterChainsToolWindowFactory
import kotlinx.coroutines.runBlocking

class FilterChainsToolWindowTest : LightJavaCodeInsightFixtureTestCase() {
  override fun getProjectDescriptor() = RealJdk

  fun testHiddenWithoutSpringSecurity() {
    assertFalse(runBlocking { FilterChainsToolWindowFactory().isApplicableAsync(project) })
  }

  fun testListsChainsInOrder() {
    SecurityStubs.add(myFixture)
    assertTrue(runBlocking { FilterChainsToolWindowFactory().isApplicableAsync(project) })
    myFixture.addClass("""
      import org.springframework.context.annotation.Bean;
      import org.springframework.core.annotation.Order;
      import org.springframework.security.config.annotation.web.builders.HttpSecurity;
      import org.springframework.security.web.SecurityFilterChain;
      public class SecurityConfig {
          @Bean SecurityFilterChain web(HttpSecurity http) { return http.build(); }
          @Bean @Order(1) SecurityFilterChain api(HttpSecurity http) { return http.securityMatcher("/api/**").build(); }
      }
    """.trimIndent())
    val rows = FilterChainRows.of(project)
    assertEquals(
      listOf("1. SecurityConfig.api, order 1. Applies to: /api/**", "2. SecurityConfig.web, order default (last). Applies to: every request"),
      rows.map { it.text },
    )
    assertEquals("api", rows[0].method.element?.name)
  }
}
