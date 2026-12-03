// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt

/** Foreground color (ARGB) of the text at an offset; offsets are asked for in increasing order. */
fun interface TokenColors {
  fun at(offset: Int): Int
}

/**
 * Draws text into a minimap image: one pixel per column and [pixelsPerRow] pixels per visual row. Row r starts at
 * starts[r] and ends at the next line break or the next row's start, so folded text and soft-wrapped tails stay out.
 */
object MinimapRenderer {
  const val TAB_SIZE = 4
  private const val MAX_IMAGE_HEIGHT = 8000
  private const val ALPHA = 0xC0 shl 24

  fun pixelsPerRow(rows: Int): Int = if (rows * 2 <= MAX_IMAGE_HEIGHT) 2 else 1

  fun newImage(width: Int, rows: Int): BufferedImage =
    BufferedImage(width.coerceAtLeast(1), (rows * pixelsPerRow(rows)).coerceAtLeast(1), BufferedImage.TYPE_INT_ARGB)

  fun render(image: BufferedImage, text: CharSequence, starts: IntArray, fromRow: Int, toRow: Int, colors: TokenColors) {
    val pixels = (image.raster.dataBuffer as DataBufferInt).data
    val width = image.width
    val ppr = pixelsPerRow(starts.size)
    for (row in fromRow.coerceAtLeast(0) until toRow.coerceAtMost(starts.size)) {
      val top = row * ppr
      if (top + ppr > image.height) break
      pixels.fill(0, top * width, (top + ppr) * width)
      val end = if (row + 1 < starts.size) starts[row + 1] else text.length
      drawRow(pixels, width, top, ppr, text, starts[row], end, colors)
    }
  }

  private fun drawRow(pixels: IntArray, width: Int, top: Int, ppr: Int, text: CharSequence, start: Int, end: Int, colors: TokenColors) {
    var column = 0
    var offset = start
    while (offset < end && column < width) {
      val c = text[offset]
      if (c == '\n') break
      if (c == '\t') {
        column = (column / TAB_SIZE + 1) * TAB_SIZE
      } else {
        if (!c.isWhitespace()) {
          val argb = ALPHA or (colors.at(offset) and 0xFFFFFF)
          for (dy in 0 until ppr) pixels[(top + dy) * width + column] = argb
        }
        column++
      }
      offset++
    }
  }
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

  fun rowAt(y: Int, imageOffset: Int, pixelsPerRow: Int): Int = ((y + imageOffset) / pixelsPerRow).coerceAtLeast(0)

  /** The row containing [offset]: the last row starting at or before it. */
  fun rowOf(starts: IntArray, offset: Int): Int {
    val i = starts.binarySearch(offset)
    return if (i >= 0) i else (-i - 2).coerceAtLeast(0)
  }
}