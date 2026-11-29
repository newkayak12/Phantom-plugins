// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.springcloud

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase
import dev.phantom.springcloud.yaml.GatewayUnknownFactoryInspection

class GatewayRoutesTest : LightJavaCodeInsightFixtureTestCase() {
  override fun setUp() {
    super.setUp()
    myFixture.enableInspections(GatewayUnknownFactoryInspection::class.java)
  }

  private fun addGateway() {
    myFixture.addClass("package org.springframework.cloud.gateway.filter.factory; public interface GatewayFilterFactory<C> {}")
    myFixture.addClass("package org.springframework.cloud.gateway.handler.predicate; public interface RoutePredicateFactory<C> {}")
    myFixture.addClass("package demo; public class TenantGatewayFilterFactory implements org.springframework.cloud.gateway.filter.factory.GatewayFilterFactory<Object> {}")
  }

  private val routes = """
    spring:
      cloud:
        gateway:
          routes:
            - id: users
              uri: lb://users
              predicates:
                - Path=/users/**
                - Paths=/x
              filters:
                - StripPrefix=1
                - Tenant
                - StripPrefixes=1
                - name: RequestRateLimiter
                - name: RateLimiter
    other:
      filters:
        - Nope
  """.trimIndent()

  private fun problems(): List<String> = myFixture.doHighlighting(HighlightSeverity.ERROR)
    .filter { it.inspectionToolId == "PhantomGatewayUnknownFactory" }
    .map { myFixture.file.text.substring(it.startOffset, it.endOffset) + ": " + it.description }

  fun testUnknownPredicatesAndFilters() {
    addGateway()
    myFixture.configureByText("application.yml", routes)
    assertEquals(
      listOf(
        "Paths: Spring Cloud Gateway has no predicate 'Paths': no PathsRoutePredicateFactory",
        "StripPrefixes: Spring Cloud Gateway has no filter 'StripPrefixes': no StripPrefixesGatewayFilterFactory",
        "RateLimiter: Spring Cloud Gateway has no filter 'RateLimiter': no RateLimiterGatewayFilterFactory",
      ),
      problems(),
    )
  }

  fun testNothingWithoutGateway() {
    myFixture.configureByText("application.yml", routes)
    assertEquals(emptyList<String>(), problems())
  }

  fun testNewPropertyPrefix() {
    addGateway()
    myFixture.configureByText("application.yml", "spring.cloud.gateway.server.webflux.routes:\n  - id: a\n    filters:\n      - Bogus\n")
    assertEquals(listOf("Bogus: Spring Cloud Gateway has no filter 'Bogus': no BogusGatewayFilterFactory"), problems())
  }

  fun testCompletion() {
    addGateway()
    myFixture.configureByText("application.yml", "spring.cloud.gateway.routes:\n  - id: a\n    filters:\n      - Strip<caret>\n")
    myFixture.completeBasic()
    assertEquals("StripPrefix", myFixture.file.text.substringAfterLast("- ").substringBefore("\n"))
  }

  fun testCompletionListsCustomFactories() {
    addGateway()
    myFixture.configureByText("application.yml", "spring.cloud.gateway.routes:\n  - id: a\n    filters:\n      - Te<caret>\n")
    myFixture.completeBasic()
    assertTrue(myFixture.lookupElementStrings.orEmpty().contains("Tenant"))
  }
}
