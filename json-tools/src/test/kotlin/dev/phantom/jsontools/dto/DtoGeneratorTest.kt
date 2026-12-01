// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jsontools.dto

import junit.framework.TestCase

class DtoGeneratorTest : TestCase() {
  private val order = """
    {
      "id": 42,
      "total_amount": 19.5,
      "createdAt": "2026-12-01",
      "paid": true,
      "note": null,
      "customer": { "name": "Kim", "VIP": false },
      "items": [
        { "sku": "A1", "qty": 2, "big": 3000000000 },
        { "sku": "B2", "qty": 1 }
      ],
      "tags": ["new"],
      "class": "x",
      "1st": 1
    }
  """.trimIndent()

  fun testJavaRecordsWithNestedTypes() {
    assertEquals(
      """
      package com.example;

      import com.fasterxml.jackson.annotation.JsonProperty;
      import java.util.List;

      public record Order(
          int id,
          @JsonProperty("total_amount") double totalAmount,
          String createdAt,
          boolean paid,
          Object note,
          Customer customer,
          List<Item> items,
          List<String> tags,
          @JsonProperty("class") String class_,
          @JsonProperty("1st") int _1st
      ) {
        public record Customer(
            String name,
            @JsonProperty("VIP") boolean vip
        ) {
        }

        public record Item(
            String sku,
            int qty,
            Long big
        ) {
        }
      }

      """.trimIndent(),
      DtoGenerator.generate(order, "order", DtoLanguage.JAVA, "com.example"),
    )
  }

  fun testKotlinDataClasses() {
    assertEquals(
      """
      import com.fasterxml.jackson.annotation.JsonProperty

      data class Order(
        val id: Int,
        @JsonProperty("total_amount") val totalAmount: Double,
        val createdAt: String,
        val paid: Boolean,
        val note: Any?,
        val customer: Customer,
        val items: List<Item>,
        val tags: List<String>,
        @JsonProperty("class") val class_: String,
        @JsonProperty("1st") val _1st: Int,
      )

      data class Customer(
        val name: String,
        @JsonProperty("VIP") val vip: Boolean,
      )

      data class Item(
        val sku: String,
        val qty: Int,
        val big: Long?,
      )

      """.trimIndent(),
      DtoGenerator.generate(order, "Order", DtoLanguage.KOTLIN),
    )
  }

  fun testPastedDeclarationsUseQualifiedNames() {
    val text = DtoGenerator.generate("""[{"user-id": [1, 2]}]""", "User", DtoLanguage.JAVA, standalone = false)
    assertEquals(
      """
      public record User(
          @com.fasterxml.jackson.annotation.JsonProperty("user-id") java.util.List<Integer> userId
      ) {
      }

      """.trimIndent(),
      text,
    )
  }

  fun testSameNestedNameGetsSuffix() {
    val text = DtoGenerator.generate("""{"a": {"data": {"x": 1}}, "b": {"data": {"y": "s"}}}""", "Root", DtoLanguage.KOTLIN)
    assertTrue(text, text.contains("data class Data(") && text.contains("data class Data2("))
  }

  fun testRejectsScalarRoot() {
    try {
      DtoGenerator.generate("42", "X", DtoLanguage.JAVA)
      fail("scalar root accepted")
    } catch (_: IllegalArgumentException) {
    }
  }
}
