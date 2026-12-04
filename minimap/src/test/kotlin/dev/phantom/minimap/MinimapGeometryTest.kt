// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import org.junit.Assert.assertEquals
import org.junit.Test

class MinimapGeometryTest {
  @Test
  fun `scroll fraction runs from top to bottom`() {
    assertEquals(0.0, MinimapGeometry.scrollFraction(0, 1000, 200), 0.0)
    assertEquals(0.5, MinimapGeometry.scrollFraction(400, 1000, 200), 0.0)
    assertEquals(1.0, MinimapGeometry.scrollFraction(800, 1000, 200), 0.0)
    assertEquals(0.0, MinimapGeometry.scrollFraction(0, 100, 200), 0.0)
  }

  @Test
  fun `image scrolls only when taller than the panel`() {
    assertEquals(0, MinimapGeometry.imageOffset(300, 500, 0.7))
    assertEquals(250, MinimapGeometry.imageOffset(1000, 500, 0.5))
  }

  @Test
  fun `rows under the mouse and around an offset`() {
    assertEquals(55, MinimapGeometry.rowAt(10, 100, 2))
    val starts = intArrayOf(0, 5, 9)
    assertEquals(0, MinimapGeometry.rowOf(starts, 3))
    assertEquals(1, MinimapGeometry.rowOf(starts, 5))
    assertEquals(2, MinimapGeometry.rowOf(starts, 20))
  }

  @Test
  fun `proportional clicks map the panel height onto the scroll range`() {
    assertEquals(0, MinimapGeometry.proportionalScroll(0, 200, 1200, 200))
    assertEquals(500, MinimapGeometry.proportionalScroll(100, 200, 1200, 200))
    assertEquals(1000, MinimapGeometry.proportionalScroll(400, 200, 1200, 200))
  }
}
