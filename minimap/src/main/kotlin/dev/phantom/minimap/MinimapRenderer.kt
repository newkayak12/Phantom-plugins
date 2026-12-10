// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt

/** Foreground color (ARGB) of the text at an offset; offsets are asked for in increasing order. */
fun interface TokenColors {
  fun at(offset: Int): Int
}

/**
 * Pixels per visual row and per column, and how the text is drawn. [rowsPerPixel] above 1 (files taller than the image may
 * be) draws that many rows into each pixel row, at one pixel per row.
 */
data class MinimapScale(
  val pixelsPerRow: Int,
  val pixelsPerColumn: Int = 1,
  val style: RenderStyle = RenderStyle.CODE,
  val rowsPerPixel: Int = 1,
) {
  /** The image y of [row]'s top. */
  fun rowY(row: Int): Int = row * pixelsPerRow / rowsPerPixel

  /** The image height of [rows] rows, at least one pixel. */
  fun height(rows: Int): Int = (rows * pixelsPerRow / rowsPerPixel).coerceAtLeast(1)
}

/**
 * Draws text into a minimap image: [MinimapScale.pixelsPerColumn] pixels per column and [MinimapScale.pixelsPerRow]
 * pixels per visual row. Row r starts at starts[r] and ends at the next line break or the next row's start, so folded
 * text and soft-wrapped tails stay out.
 */
object MinimapRenderer {
  const val TAB_SIZE = 4
  private const val MAX_IMAGE_HEIGHT = 8000
  private const val ALPHA = 0xC0 shl 24
  private const val BLOCK_ALPHA = 0x90 shl 24

  /** The preferred height of a row, lowered for tall files so the image stays at most MAX_IMAGE_HEIGHT pixels high. */
  fun pixelsPerRow(rows: Int, preferred: Int = DEFAULT_PIXELS_PER_LINE): Int =
    preferred.coerceIn(1, MAX_SCALE).coerceAtMost(MAX_IMAGE_HEIGHT / rows.coerceAtLeast(1)).coerceAtLeast(1)

  /** Rows drawn into one pixel row: 1 until a file has more rows than MAX_IMAGE_HEIGHT, then enough to stay within it. */
  fun rowsPerPixel(rows: Int): Int = ((rows + MAX_IMAGE_HEIGHT - 1) / MAX_IMAGE_HEIGHT).coerceAtLeast(1)

  fun newImage(width: Int, rows: Int, pixelsPerRow: Int, rowsPerPixel: Int = 1): BufferedImage =
    BufferedImage(width.coerceAtLeast(1), MinimapScale(pixelsPerRow, rowsPerPixel = rowsPerPixel.coerceAtLeast(1)).height(rows + rowsPerPixel - 1),
                  BufferedImage.TYPE_INT_ARGB)

  fun render(image: BufferedImage, text: CharSequence, starts: IntArray, fromRow: Int, toRow: Int, scale: MinimapScale, colors: TokenColors) {
    val pixels = (image.raster.dataBuffer as DataBufferInt).data
    val width = image.width
    val ppr = scale.pixelsPerRow
    val rpp = scale.rowsPerPixel
    // rows sharing a pixel row are redrawn together, so a change to one of them does not wipe the others
    val first = fromRow.coerceAtLeast(0) / rpp * rpp
    for (row in first until toRow.coerceAtMost(starts.size)) {
      val top = scale.rowY(row)
      if (top + ppr > image.height) break
      if (row % rpp == 0) pixels.fill(0, top * width, (top + ppr) * width)
      val end = if (row + 1 < starts.size) starts[row + 1] else text.length
      drawRow(pixels, width, top, scale, text, starts[row], end, colors)
    }
  }

  private fun drawRow(pixels: IntArray, width: Int, top: Int, scale: MinimapScale, text: CharSequence, start: Int, end: Int, colors: TokenColors) {
    val ppc = scale.pixelsPerColumn
    val blocks = scale.style == RenderStyle.BLOCKS
    // Blocks leave the last pixel row of a line empty so neighbouring lines read as separate bars.
    val height = if (blocks && scale.pixelsPerRow > 1) scale.pixelsPerRow - 1 else scale.pixelsPerRow
    var column = 0
    var offset = start
    var wordColor = 0
    var inWord = false
    while (offset < end && column * ppc < width) {
      val c = text[offset]
      if (c == '\n') break
      if (c == '\t') {
        column = (column / TAB_SIZE + 1) * TAB_SIZE
        inWord = false
      } else if (c.isWhitespace()) {
        column++
        inWord = false
      } else {
        if (blocks && !inWord) wordColor = BLOCK_ALPHA or (colors.at(offset) and 0xFFFFFF)
        inWord = true
        val argb = if (blocks) wordColor else ALPHA or (colors.at(offset) and 0xFFFFFF)
        fill(pixels, width, column * ppc, top, ppc, height, argb)
        column++
      }
      offset++
    }
  }
}
private fun fill(pixels: IntArray, width: Int, x: Int, y: Int, w: Int, h: Int, argb: Int) {
  val right = minOf(x + w, width)
  for (dy in 0 until h) pixels.fill(argb, (y + dy) * width + x, (y + dy) * width + right)
}

/** Mapping between the editor's scroll position and the minimap's pixels. */
object MinimapGeometry {
  /** How far the editor is scrolled, from 0 at the top to 1 at the bottom. */
  fun scrollFraction(visibleTop: Int, contentHeight: Int, visibleHeight: Int): Double {
    val range = contentHeight - visibleHeight
    return if (range <= 0) 0.0 else (visibleTop.toDouble() / range).coerceIn(0.0, 1.0)
  }

  /** The image scrolls along with the editor when it is taller than the panel. */
  fun imageOffset(imageHeight: Int, panelHeight: Int, fraction: Double): Int =
    if (imageHeight <= panelHeight) 0 else ((imageHeight - panelHeight) * fraction).toInt()

  fun rowAt(y: Int, imageOffset: Int, pixelsPerRow: Int, rowsPerPixel: Int = 1): Int =
    ((y + imageOffset) * rowsPerPixel / pixelsPerRow).coerceAtLeast(0)

  /** The row containing [offset]: the last row starting at or before it. */
  fun rowOf(starts: IntArray, offset: Int): Int {
    val i = starts.binarySearch(offset)
    return if (i >= 0) i else (-i - 2).coerceAtLeast(0)
  }

  /** Editor scroll position for a click at [y] when clicks scroll in proportion: the panel's top is the file's top. */
  fun proportionalScroll(y: Int, panelHeight: Int, contentHeight: Int, visibleHeight: Int): Int {
    if (panelHeight <= 0) return 0
    val fraction = (y.toDouble() / panelHeight).coerceIn(0.0, 1.0)
    return ((contentHeight - visibleHeight).coerceAtLeast(0) * fraction).toInt()
  }
}
