// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.officeviewer

import java.awt.image.BufferedImage

/** What the viewer shows of an Office file, read once off the EDT by [OfficeParser]. */
sealed interface OfficeDocument {
  data class Workbook(val sheets: List<Sheet>) : OfficeDocument

  /**
   * [rows] hold each cell's value as Excel displays it; short rows are padded to the widest one. [totalRows] counts the
   * sheet's rows before [OfficeParser.MAX_SHEET_ROWS] cut them.
   */
  data class Sheet(val name: String, val rows: List<List<String>>, val totalRows: Int = rows.size)

  data class TextDocument(val blocks: List<Block>) : OfficeDocument

  sealed interface Block {
    data class Paragraph(val text: String) : Block

    data class Table(val rows: List<List<String>>) : Block

    class Image(val bytes: ByteArray) : Block
  }

  data class Presentation(val slides: List<Slide>) : OfficeDocument

  /** [image] is the slide drawn by POI, or null when it was not rendered. */
  class Slide(val texts: List<String>, val image: BufferedImage?)
}
