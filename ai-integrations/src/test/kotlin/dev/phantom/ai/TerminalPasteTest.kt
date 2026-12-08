// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai

import com.intellij.ide.dnd.FileFlavorProvider
import dev.phantom.ai.terminal.TerminalDrop
import dev.phantom.ai.terminal.TerminalPaste
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** What a paste and a drag give an agent terminal: files as paths, an image as a PNG's path, text left to the terminal. */
class TerminalPasteTest {
  private fun transferable(vararg data: Pair<DataFlavor, Any>) = object : Transferable {
    override fun getTransferDataFlavors() = data.map { it.first }.toTypedArray()
    override fun isDataFlavorSupported(flavor: DataFlavor) = data.any { it.first == flavor }
    override fun getTransferData(flavor: DataFlavor) = data.first { it.first == flavor }.second
  }

  @Test fun textIsLeftToTheTerminal() {
    assertNull(TerminalPaste.text(StringSelection("hello")))
    assertNull(TerminalPaste.text(null))
  }

  @Test fun copiedFilesAreTypedAsPaths() {
    val files = listOf(File("/tmp/a.txt"), File("/tmp/my notes.md"))
    assertEquals("/tmp/a.txt '/tmp/my notes.md' ", TerminalPaste.text(transferable(DataFlavor.javaFileListFlavor to files)))
  }

  @Test fun copiedImageBecomesAPngTypedAsAnAttachment() {
    val image = BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB)
    val typed = TerminalPaste.text(transferable(DataFlavor.imageFlavor to image))
    assertNotNull(typed)
    assertTrue(typed, typed!!.startsWith("\u001b[200~") && typed.endsWith("pasted-image.png\u001b[201~ "))
    val file = File(typed.removePrefix("\u001b[200~").removeSuffix("\u001b[201~ "))
    assertEquals(3, ImageIO.read(file).width)
    file.delete()
    file.parentFile.delete()
  }

  @Test fun textWithARenderingOfItIsStillText() {
    val image = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
    assertNull(TerminalPaste.text(transferable(DataFlavor.stringFlavor to "cell", DataFlavor.imageFlavor to image)))
  }

  /** A drag from outside the IDE shows only its flavors until it is dropped; one from the Project view attaches its files. */
  @Test fun aDragOfFilesIsAcceptedBeforeItsFilesCanBeRead() {
    assertTrue(TerminalDrop.droppable(fileListFlavor = true, attached = null))
    assertTrue(TerminalDrop.droppable(fileListFlavor = false, attached = FileFlavorProvider { listOf(File("/tmp/a.txt")) }))
    assertFalse(TerminalDrop.droppable(fileListFlavor = false, attached = "text"))
  }
}
