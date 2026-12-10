// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MinimapRendererTest {
  private val red = 0xFF0000
  private val blue = 0x0000FF
  private val pixel = 0xC0FF0000.toInt()

  private fun render(text: String, starts: IntArray, width: Int = 10) =
    render(text, starts, MinimapScale(MinimapRenderer.pixelsPerRow(starts.size)), width)

  private fun render(text: String, starts: IntArray, scale: MinimapScale, width: Int = 10) =
    MinimapRenderer.newImage(width, starts.size, scale.pixelsPerRow).also {
      MinimapRenderer.render(it, text, starts, 0, starts.size, scale) { offset -> if (text[offset] == 'q') blue else red }
    }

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
    assertEquals(3, MinimapRenderer.pixelsPerRow(100, 3))
    assertEquals(2, MinimapRenderer.pixelsPerRow(3000, 3))
  }

  @Test
  fun `columns and lines take the configured number of pixels`() {
    val image = render("aq", intArrayOf(0), MinimapScale(3, 2))
    assertEquals(3, image.height)
    assertEquals(pixel, image.getRGB(1, 2))
    assertEquals(0xC00000FF.toInt(), image.getRGB(2, 0))
    assertEquals(0xC00000FF.toInt(), image.getRGB(3, 2))
    assertEquals(0, image.getRGB(4, 0))
  }

  @Test
  fun `blocks draw each word as one bar in the color of its first character`() {
    val image = render("aa qa", intArrayOf(0), MinimapScale(2, 1, RenderStyle.BLOCKS))
    val redBar = 0x90FF0000.toInt()
    val blueBar = 0x900000FF.toInt()
    assertEquals(redBar, image.getRGB(0, 0))
    assertEquals(redBar, image.getRGB(1, 0))
    assertEquals(0, image.getRGB(2, 0))
    assertEquals(blueBar, image.getRGB(3, 0))
    assertEquals(blueBar, image.getRGB(4, 0))
    assertEquals(0, image.getRGB(0, 1))
  }

  @Test
  fun `files taller than the image share pixel rows and the image stays within its height`() {
    val rows = 20_000
    val text = "x\n".repeat(rows)
    val starts = IntArray(rows) { it * 2 }
    val rpp = MinimapRenderer.rowsPerPixel(rows)
    assertEquals(3, rpp)
    assertEquals(1, MinimapRenderer.rowsPerPixel(0))
    val scale = MinimapScale(MinimapRenderer.pixelsPerRow(rows), rowsPerPixel = rpp)
    val image = MinimapRenderer.newImage(10, rows, scale.pixelsPerRow, rpp)
    MinimapRenderer.render(image, text, starts, 0, rows, scale) { red }
    assertTrue(image.height <= 8000)
    // the last row is drawn too, not cut off at the image's bottom
    assertEquals(pixel, image.getRGB(0, scale.rowY(rows - 1)))
    // redrawing one row of a shared pixel row keeps the others' pixels
    MinimapRenderer.render(image, text, starts, 4, 5, scale) { red }
    assertEquals(pixel, image.getRGB(0, scale.rowY(3)))
    assertEquals(6666, MinimapGeometry.rowAt(2222, 0, 1, rpp))
  }
}
