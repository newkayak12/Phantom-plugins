// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import org.junit.Assert.assertEquals
import org.junit.Test

class MinimapRendererTest {
  private val red = 0xFF0000
  private val pixel = 0xC0FF0000.toInt()

  private fun render(text: String, starts: IntArray, width: Int = 10) =
    MinimapRenderer.newImage(width, starts.size).also { MinimapRenderer.render(it, text, starts, 0, starts.size) { red } }

  @Test
  fun `characters become pixels and whitespace stays empty`() {
    val image = render("a b\ncd", intArrayOf(0, 4))
    assertEquals(pixel, image.getRGB(0, 0))
    assertEquals(0, image.getRGB(1, 0))
    assertEquals(pixel, image.getRGB(2, 1))
    assertEquals(pixel, image.getRGB(1, 2))
    assertEquals(0, image.getRGB(2, 2))
  }

  @Test
  fun `a tab advances to the next tab stop`() {
    val image = render("\tx", intArrayOf(0))
    assertEquals(0, image.getRGB(0, 0))
    assertEquals(pixel, image.getRGB(MinimapRenderer.TAB_SIZE, 0))
  }

  @Test
  fun `text past the width is cut`() {
    val image = render("abcdef", intArrayOf(0), width = 3)
    assertEquals(3, image.width)
    assertEquals(pixel, image.getRGB(2, 0))
  }

  @Test
  fun `a soft-wrapped row stops where the next row starts`() {
    val image = render("abcd", intArrayOf(0, 2))
    assertEquals(0, image.getRGB(2, 0))
    assertEquals(pixel, image.getRGB(0, 2))
  }

  @Test
  fun `tall files get one pixel per row`() {
    assertEquals(2, MinimapRenderer.pixelsPerRow(100))
    assertEquals(1, MinimapRenderer.pixelsPerRow(20_000))
  }
}
