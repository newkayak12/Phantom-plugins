// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.graphql.run

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunGraphQLQueryTest {
  @Test
  fun requestBodyEscapesQuery() {
    val query = "query {\n\tbook(id: \"1\") { title } # a\\b\u0001\n}"
    assertEquals(
      "{\"query\":\"query {\\n\\tbook(id: \\\"1\\\") { title } # a\\\\b\\u0001\\n}\"}",
      requestBody(query),
    )
  }

  @Test
  fun onlyHttpEndpointsAreAccepted() {
    assertTrue(isHttpUrl("http://localhost:8080/graphql"))
    assertTrue(isHttpUrl("https://example.com/graphql"))
    assertFalse(isHttpUrl("file:///etc/passwd"))
    assertFalse(isHttpUrl("localhost:8080/graphql"))
  }
}
