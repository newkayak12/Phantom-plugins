// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.officeviewer

import org.apache.poi.hslf.usermodel.HSLFSlideShow
import org.apache.poi.hwpf.HWPFDocument
import org.apache.poi.sl.usermodel.Shape
import org.apache.poi.sl.usermodel.ShapeContainer
import org.apache.poi.sl.usermodel.SlideShow
import org.apache.poi.sl.usermodel.TableShape
import org.apache.poi.sl.usermodel.TextShape
import org.apache.poi.ss.usermodel.DataFormatter
import org.apache.poi.ss.usermodel.WorkbookFactory
import org.apache.poi.xslf.usermodel.XMLSlideShow
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.apache.poi.xwpf.usermodel.XWPFParagraph
import org.apache.poi.xwpf.usermodel.XWPFTable
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.InputStream

/** Reads Office files with Apache POI into [OfficeDocument]. Blocking; call it off the EDT. */
object OfficeParser {
  /** Slides are drawn this wide; the height follows the slide's aspect ratio. */
  private const val SLIDE_WIDTH = 960

  /** Rows shown per sheet. JBTable keeps every row in memory, so a sheet with a million rows would exhaust the heap. */
  const val MAX_SHEET_ROWS = 10_000

  fun parse(extension: String, input: InputStream, renderSlides: Boolean = true, maxSheetRows: Int = MAX_SHEET_ROWS): OfficeDocument =
    when (extension.lowercase()) {
      "xlsx", "xls" -> parseWorkbook(input, maxSheetRows)
      "docx" -> XWPFDocument(input).use(::parseDocx)
      "doc" -> HWPFDocument(input).use(::parseDoc)
      "pptx" -> XMLSlideShow(input).use { parseSlides(it, renderSlides) }
      "ppt" -> HSLFSlideShow(input).use { parseSlides(it, renderSlides) }
      else -> throw IllegalArgumentException("Not an Office extension: $extension")
    }

  private fun parseWorkbook(input: InputStream, maxRows: Int): OfficeDocument.Workbook = WorkbookFactory.create(input).use { workbook ->
    val formatter = DataFormatter()
    val evaluator = workbook.creationHelper.createFormulaEvaluator()
    OfficeDocument.Workbook(
      workbook.map { sheet ->
        val totalRows = sheet.lastRowNum + 1
        val rows = (0 until totalRows.coerceAtMost(maxRows)).map { index ->
          val row = sheet.getRow(index)
          if (row == null || row.lastCellNum < 0) {
            emptyList()
          } else {
            (0 until row.lastCellNum).map { column -> row.getCell(column)?.let { formatter.formatCellValue(it, evaluator) }.orEmpty() }
          }
        }
        val width = rows.maxOfOrNull { it.size } ?: 0
        OfficeDocument.Sheet(sheet.sheetName, rows.map { it + List(width - it.size) { "" } }, totalRows)
      },
    )
  }

  private fun parseDocx(document: XWPFDocument): OfficeDocument.TextDocument {
    val blocks = mutableListOf<OfficeDocument.Block>()
    for (element in document.bodyElements) {
      when (element) {
        is XWPFParagraph -> {
          blocks += OfficeDocument.Block.Paragraph(element.text)
          element.runs.flatMap { it.embeddedPictures }.forEach { blocks += OfficeDocument.Block.Image(it.pictureData.data) }
        }
        is XWPFTable -> blocks += OfficeDocument.Block.Table(element.rows.map { row -> row.tableCells.map { it.text } })
      }
    }
    return OfficeDocument.TextDocument(blocks)
  }

  private fun parseDoc(document: HWPFDocument): OfficeDocument.TextDocument {
    val range = document.range
    // HWPF ends each paragraph with \r and marks table cells with \u0007; both are dropped for display.
    val paragraphs = (0 until range.numParagraphs()).map { range.getParagraph(it).text().trimEnd('\r', '\n', '\u0007') }
    return OfficeDocument.TextDocument(paragraphs.map { OfficeDocument.Block.Paragraph(it) })
  }

  private fun parseSlides(slideShow: SlideShow<*, *>, render: Boolean): OfficeDocument.Presentation {
    val size = slideShow.pageSize
    val scale = SLIDE_WIDTH / size.getWidth()
    return OfficeDocument.Presentation(
      slideShow.slides.map { slide ->
        val image = if (render) {
          BufferedImage(SLIDE_WIDTH, (size.getHeight() * scale).toInt().coerceAtLeast(1), BufferedImage.TYPE_INT_RGB).also { image ->
            val graphics = image.createGraphics()
            try {
              graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
              graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
              graphics.scale(scale, scale)
              slide.draw(graphics)
            } finally {
              graphics.dispose()
            }
          }
        } else {
          null
        }
        OfficeDocument.Slide(texts(slide), image)
      },
    )
  }

  private fun texts(container: ShapeContainer<*, *>): List<String> = container.shapes.flatMap { shape: Shape<*, *> ->
    when (shape) {
      is TextShape<*, *> -> listOfNotNull(textOf(shape))
      is TableShape<*, *> -> (0 until shape.numberOfRows).flatMap { row ->
        (0 until shape.numberOfColumns).mapNotNull { column -> shape.getCell(row, column)?.let(::textOf) }
      }
      is ShapeContainer<*, *> -> texts(shape)
      else -> emptyList()
    }
  }

  private fun textOf(shape: TextShape<*, *>): String? {
    // PowerPoint stores soft line breaks as vertical tabs; Swing shows them as boxes.
    val text = shape.text?.replace('\u000B', '\n')
    return text?.takeIf { it.isNotBlank() }
  }
}
