// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.officeviewer

import org.apache.poi.hslf.usermodel.HSLFSlideShow
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.ss.usermodel.Workbook
import org.apache.poi.xslf.usermodel.XMLSlideShow
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.apache.poi.xwpf.usermodel.Document
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.apache.poi.util.Units
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Rectangle
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class OfficeParserTest {
  @Test
  fun `xlsx sheets and formatted cells`() = checkWorkbook("xlsx", XSSFWorkbook())

  @Test
  fun `xls sheets and formatted cells`() = checkWorkbook("xls", HSSFWorkbook())

  private fun checkWorkbook(extension: String, workbook: Workbook) {
    val bytes = workbook.use {
      val first = it.createSheet("Prices")
      first.createRow(0).apply {
        createCell(0).setCellValue("Item")
        createCell(1).setCellValue("Price")
      }
      first.createRow(1).apply {
        createCell(0).setCellValue("Tea")
        createCell(1).apply {
          setCellValue(1234.5)
          cellStyle = it.createCellStyle().apply { dataFormat = it.createDataFormat().getFormat("#,##0.00") }
        }
        createCell(2).cellFormula = "B2*2"
      }
      it.createSheet("Empty")
      ByteArrayOutputStream().also(it::write).toByteArray()
    }

    val document = OfficeParser.parse(extension, ByteArrayInputStream(bytes)) as OfficeDocument.Workbook

    assertEquals(listOf("Prices", "Empty"), document.sheets.map { it.name })
    assertEquals(listOf(listOf("Item", "Price", ""), listOf("Tea", "1,234.50", "2469")), document.sheets[0].rows)
    assertEquals(2, document.sheets[0].totalRows)
  }

  @Test
  fun `sheet rows are capped`() {
    val bytes = XSSFWorkbook().use {
      val sheet = it.createSheet("Big")
      repeat(5) { index -> sheet.createRow(index).createCell(0).setCellValue("r$index") }
      ByteArrayOutputStream().also(it::write).toByteArray()
    }

    val sheet = (OfficeParser.parse("xlsx", ByteArrayInputStream(bytes), maxSheetRows = 3) as OfficeDocument.Workbook).sheets.single()

    assertEquals(listOf(listOf("r0"), listOf("r1"), listOf("r2")), sheet.rows)
    assertEquals(5, sheet.totalRows)
  }

  @Test
  fun `docx paragraphs, tables and images`() {
    val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
    val bytes = XWPFDocument().use {
      it.createParagraph().createRun().setText("Hello docx")
      it.createTable(2, 2).apply {
        getRow(0).getCell(0).text = "a"
        getRow(0).getCell(1).text = "b"
        getRow(1).getCell(0).text = "c"
        getRow(1).getCell(1).text = "d"
      }
      it.createParagraph().createRun().addPicture(ByteArrayInputStream(png), Document.PICTURE_TYPE_PNG, "dot.png", Units.toEMU(2.0), Units.toEMU(2.0))
      ByteArrayOutputStream().also(it::write).toByteArray()
    }

    val blocks = (OfficeParser.parse("docx", ByteArrayInputStream(bytes)) as OfficeDocument.TextDocument).blocks

    assertEquals(OfficeDocument.Block.Paragraph("Hello docx"), blocks[0])
    assertEquals(OfficeDocument.Block.Table(listOf(listOf("a", "b"), listOf("c", "d"))), blocks[1])
    val image = blocks.filterIsInstance<OfficeDocument.Block.Image>().single()
    assertTrue(png.contentEquals(image.bytes))
  }

  @Test
  fun `doc paragraphs`() {
    // POI cannot write a Word 97 file, so this one was made once with macOS textutil from two HTML paragraphs.
    val document = javaClass.getResourceAsStream("/sample.doc")!!.use { OfficeParser.parse("doc", it) } as OfficeDocument.TextDocument

    val texts = document.blocks.map { (it as OfficeDocument.Block.Paragraph).text }.filter { it.isNotBlank() }
    assertEquals(listOf("Hello from Word 97", "Second paragraph"), texts)
  }

  @Test
  fun `pptx slide texts and images`() {
    val bytes = XMLSlideShow().use { show ->
      show.createSlide().createTextBox().apply {
        anchor = Rectangle(50, 50, 400, 100)
        text = "First slide"
      }
      show.createSlide().createTextBox().apply {
        anchor = Rectangle(50, 50, 400, 100)
        text = "Second slide"
      }
      ByteArrayOutputStream().also(show::write).toByteArray()
    }

    val slides = (OfficeParser.parse("pptx", ByteArrayInputStream(bytes)) as OfficeDocument.Presentation).slides

    assertEquals(listOf(listOf("First slide"), listOf("Second slide")), slides.map { it.texts })
    assertNotNull(slides[0].image)
    assertEquals(960, slides[0].image!!.width)
  }

  @Test
  fun `ppt slide texts`() {
    val bytes = HSLFSlideShow().use { show ->
      show.createSlide().createTextBox().apply {
        anchor = Rectangle(50, 50, 400, 100)
        text = "Old slide"
      }
      ByteArrayOutputStream().also(show::write).toByteArray()
    }

    val slides = (OfficeParser.parse("ppt", ByteArrayInputStream(bytes)) as OfficeDocument.Presentation).slides

    assertEquals(listOf(listOf("Old slide")), slides.map { it.texts })
    assertNotNull(slides[0].image)
  }

  @Test
  fun `column names`() {
    assertEquals(listOf("A", "Z", "AA", "AZ", "BA"), listOf(0, 25, 26, 51, 52).map(::columnName))
  }
}
