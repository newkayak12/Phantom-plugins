// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package com.phantom.mermaid.markdown.jcef

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MermaidSourceMapTest {
  @Test
  fun `the source map is neither packaged nor offered to the preview`() {
    assertNotNull(MermaidBrowserExtension::class.java.getResource("mermaid.js"))
    assertNull(MermaidBrowserExtension::class.java.getResource("mermaid.js.map"))
    val extension = MermaidBrowserExtension()
    assertTrue(extension.canProvide("mermaid.js"))
    assertFalse(extension.canProvide("mermaid.js.map"))
  }
}
