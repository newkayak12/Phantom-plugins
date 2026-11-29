// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.springsecurity

import com.intellij.openapi.util.text.StringUtil
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase
import dev.phantom.springsecurity.core.EndpointRules

class EndpointRulesTest : LightJavaCodeInsightFixtureTestCase() {
  override fun getProjectDescriptor() = RealJdk

  override fun setUp() {
    super.setUp()
    SecurityStubs.add(myFixture)
    myFixture.addClass("package org.springframework.web.bind.annotation; public @interface RequestMapping { String[] value() default {}; RequestMethod[] method() default {}; }")
    myFixture.addClass("package org.springframework.web.bind.annotation; public @interface GetMapping { String[] value() default {}; }")
    myFixture.addClass("package org.springframework.web.bind.annotation; public @interface PostMapping { String[] value() default {}; }")
    myFixture.addClass("package org.springframework.web.bind.annotation; public enum RequestMethod { GET, POST }")
    myFixture.addClass("""
      import org.springframework.context.annotation.Bean;
      import org.springframework.core.annotation.Order;
      import org.springframework.http.HttpMethod;
      import org.springframework.security.config.annotation.web.builders.HttpSecurity;
      import org.springframework.security.web.SecurityFilterChain;
      public class SecurityConfig {
          @Bean @Order(1)
          SecurityFilterChain api(HttpSecurity http) {
              return http.securityMatcher("/api/**").authorizeHttpRequests(auth -> auth
                  .requestMatchers(HttpMethod.POST, "/api/users/*").hasRole("ADMIN")
                  .requestMatchers("/api/users/{id}").authenticated()).build();
          }
          @Bean @Order(2)
          SecurityFilterChain web(HttpSecurity http) {
              return http.authorizeHttpRequests(auth -> auth.requestMatchers("/").permitAll().anyRequest().denyAll()).build();
          }
      }
    """.trimIndent())
  }

  fun testPatterns() {
    assertTrue(EndpointRules.matches("/api/**", "/api"))
    assertTrue(EndpointRules.matches("/api/**", "/api/a/b"))
    assertFalse(EndpointRules.matches("/api/**", "/apis"))
    assertTrue(EndpointRules.matches("/users/*", "/users/{id}"))
    assertFalse(EndpointRules.matches("/users/*", "/users/1/x"))
    assertTrue(EndpointRules.matches("/file?.txt", "/file1.txt"))
  }

  fun testGutterNamesChainAndRule() {
    myFixture.configureByText("UserController.java", """
      import org.springframework.web.bind.annotation.*;
      @RequestMapping("/api/users")
      public class UserController {
          @PostMapping("/{id}") void update() {}
          @GetMapping("/{id}") void show() {}
          @GetMapping("/{id}/photo") void photo() {}
          void helper() {}
      }
    """.trimIndent())
    myFixture.doHighlighting()
    val tooltips = myFixture.findAllGutters().mapNotNull { it.tooltipText }.sorted()
    assertEquals(
      listOf(
        "GET /api/users/{id}/photo: filter chain 'api' (1), no authorizeHttpRequests rule matches",
        "GET /api/users/{id}: filter chain 'api' (1), rule /api/users/{id} → authenticated()",
        "POST /api/users/{id}: filter chain 'api' (1), rule POST /api/users/* → hasRole(\"ADMIN\")",
      ),
      tooltips.map { StringUtil.unescapeXmlEntities(it.removePrefix("<html>").removeSuffix("</html>")) },
    )
  }

  fun testRequestMappingWithoutMethodFallsToAnyRequest() {
    myFixture.configureByText("Home.java", """
      import org.springframework.web.bind.annotation.*;
      public class Home {
          @RequestMapping("/home") void home() {}
          @RequestMapping(value = "/", method = RequestMethod.GET) void root() {}
      }
    """.trimIndent())
    myFixture.doHighlighting()
    val tooltips = myFixture.findAllGutters().mapNotNull { it.tooltipText }.sorted()
    assertEquals(
      listOf("<html>/home: filter chain 'web' (2), rule anyRequest() → denyAll()</html>", "<html>GET /: filter chain 'web' (2), rule / → permitAll()</html>"),
      tooltips.map(StringUtil::unescapeXmlEntities),
    )
  }
}
