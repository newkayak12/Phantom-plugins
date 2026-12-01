// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jsontools.jackson

import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase

class JacksonPropertyInspectionTest : LightJavaCodeInsightFixtureTestCase() {
  override fun getProjectDescriptor() = JAVA_LATEST

  override fun setUp() {
    super.setUp()
    myFixture.addClass("package com.fasterxml.jackson.annotation; public @interface JsonProperty { String value() default \"\"; }")
    myFixture.addClass("package com.fasterxml.jackson.annotation; public @interface JsonIgnore { boolean value() default true; }")
    myFixture.enableInspections(JacksonPropertyInspection())
  }

  fun testDuplicateNames() {
    myFixture.configureByText(
      "User.java",
      """
      import com.fasterxml.jackson.annotation.JsonProperty;
      class User {
        @JsonProperty("user_id") long id;
        <warning descr="Another field already maps to JSON property 'user_id'">@JsonProperty("user_id")</warning> long userId;
        @JsonProperty int name;
        <warning descr="Another field already maps to JSON property 'name'">@JsonProperty("name")</warning> int fullName;
        @JsonProperty("other") int other;
        static @JsonProperty("other") int CONSTANT;
      }
      record Point(@JsonProperty("x") int a, <warning descr="Another field already maps to JSON property 'x'">@JsonProperty("x")</warning> int b) {}
      """.trimIndent(),
    )
    myFixture.checkHighlighting()
  }

  fun testPropertyOnIgnoredField() {
    myFixture.configureByText(
      "Account.java",
      """
      import com.fasterxml.jackson.annotation.*;
      class Account {
        @JsonIgnore <warning descr="@JsonProperty has no effect: @JsonIgnore also marks this field">@JsonProperty("secret")</warning> int secret;
        @JsonIgnore(false) @JsonProperty("visible") int visible;
        @JsonIgnore int hidden;
      }
      """.trimIndent(),
    )
    myFixture.checkHighlighting()
  }
}
