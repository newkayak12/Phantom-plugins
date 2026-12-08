// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.ai.terminal

import com.intellij.ide.dnd.DnDDropHandler
import com.intellij.ide.dnd.DnDSupport
import com.intellij.ide.dnd.FileCopyPasteUtil
import com.intellij.ide.dnd.FileFlavorProvider
import com.intellij.openapi.Disposable
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.util.SystemInfo
import com.intellij.terminal.JBTerminalPanel
import com.intellij.util.ui.ImageUtil
import dev.phantom.ai.core.bestEffort
import java.awt.Image
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO
import javax.swing.JComponent

/**
 * What a drop of files on an agent terminal types, as Orca does (`terminal-drop-path-writer.ts`): an image as a
 * bracketed paste of its path, which Claude and Codex take as an image attachment; any other file as its shell-escaped
 * path. Paths are separated by a space, except between two image pastes.
 */
object TerminalDropText {
  private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "svg", "webp", "bmp", "ico")
  private val SAFE = Regex("^[a-zA-Z0-9_./@:-]+$")
  private val SPECIAL = Regex("""[ "'`$;&|<>(){}\[\]*?!#\\]""")
  private const val PASTE_START = "\u001b[200~"
  private const val PASTE_END = "\u001b[201~"

  fun isImage(path: String): Boolean = path.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS

  fun of(paths: List<String>): String {
    val out = StringBuilder()
    paths.forEachIndexed { i, path ->
      val image = isImage(path) && path.none { it.isISOControl() }
      if (image) {
        // Claude strips only one quote pair and Codex shlex-splits a raw spaced path: backslashes, never quotes
        out.append(PASTE_START).append(path.replace(SPECIAL) { "\\" + it.value }).append(PASTE_END)
        val next = paths.getOrNull(i + 1)
        if (next == null || !isImage(next)) out.append(' ')
      } else {
        out.append(shellEscape(path)).append(' ')
      }
    }
    return out.toString()
  }

  /** POSIX: bare when only safe characters, else single-quoted. */
  fun shellEscape(path: String): String = if (SAFE.matches(path)) path else "'" + path.replace("'", "'\\''") + "'"
}

/**
 * Lets an agent terminal take files dropped from Finder or the IDE (Project view, editor tabs): their paths are typed
 * into the terminal ([TerminalDropText]). A macOS screenshot dragged from its floating preview lives in a temporary
 * item macOS deletes soon after, so it is copied to a temp file of ours first.
 */
object TerminalDrop {
  private val LOG = logger<TerminalDrop>()

  fun install(component: JComponent, parent: Disposable, type: (String) -> Unit) {
    DnDSupport.createBuilder(component)
      .disableAsSource()
      .enableAsNativeTarget()
      .setTargetChecker { event ->
        // only the flavors are asked while the drag is over the terminal: the files of a drag from outside the IDE
        // cannot be read before the drop, and FileCopyPasteUtil turns that failure into "no files"
        event.isDropPossible = droppable(FileCopyPasteUtil.isFileListFlavorAvailable(event), event.attachedObject)
        // DnDTargetChecker: true hands the event to the parent component, which is right only for what is not ours
        !event.isDropPossible
      }
      .setDropHandler(DnDDropHandler { event ->
        val files = FileCopyPasteUtil.getFileListFromAttachedObject(event.attachedObject)
        if (files.isEmpty()) return@DnDDropHandler
        val paths = files.map { keep(it).path }
        type(TerminalDropText.of(paths))
        component.requestFocusInWindow()
      })
      .setDisposableParent(parent)
      .install()
  }

  /** Pure: a drag carries files when it offers a file list flavor, or is one from inside the IDE that can give files. */
  fun droppable(fileListFlavor: Boolean, attached: Any?): Boolean = fileListFlavor || attached is FileFlavorProvider

  /** A file under macOS's `TemporaryItems/NSIRD_*` (a screenshot preview) is copied out; any other file is used as is. */
  private fun keep(file: File): File {
    if (!file.path.contains("/TemporaryItems/NSIRD_")) return file
    return bestEffort {
      val dir = Files.createTempDirectory("phantom-drop-")
      Files.copy(file.toPath(), dir.resolve(file.name), StandardCopyOption.REPLACE_EXISTING).toFile()
    }.onFailure { LOG.debug("copying the dropped screenshot failed", it) }.getOrDefault(file)
  }
}

/**
 * What Paste types into an agent terminal when the clipboard holds no text: files copied in Finder or the Project view
 * as their paths, and a copied image or screenshot as the path of a PNG written for it ([TerminalDropText], so the agent
 * takes an image as an attachment). JediTerm's own paste knows only text and would paste nothing.
 */
object TerminalPaste {
  private val LOG = logger<TerminalPaste>()

  /** The text to type for [clipboard]; null when the terminal's own paste should run (text, or nothing we know). */
  fun text(clipboard: Transferable?): String? {
    if (clipboard == null) return null
    val files = FileCopyPasteUtil.getFileList(clipboard).orEmpty()
    if (files.isNotEmpty()) return TerminalDropText.of(files.map { it.path })
    // a copied piece of text may come with a rendering of it: text wins
    if (clipboard.isDataFlavorSupported(DataFlavor.stringFlavor) || !clipboard.isDataFlavorSupported(DataFlavor.imageFlavor)) return null
    return bestEffort {
      val image = ImageUtil.toBufferedImage(clipboard.getTransferData(DataFlavor.imageFlavor) as Image)
      val file = Files.createTempDirectory("phantom-paste-").resolve("pasted-image.png").toFile()
      ImageIO.write(image, "png", file)
      TerminalDropText.of(listOf(file.path))
    }.onFailure { LOG.debug("writing the pasted image failed", it) }.getOrNull()
  }

  /** Paste on this system: Cmd+V on macOS, Ctrl+Shift+V elsewhere (Ctrl+V is the agent's own key). */
  fun isPasteKey(e: KeyEvent): Boolean {
    if (e.id != KeyEvent.KEY_PRESSED || e.keyCode != KeyEvent.VK_V) return false
    val wanted = if (SystemInfo.isMac) InputEvent.META_DOWN_MASK else InputEvent.CTRL_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK
    val all = InputEvent.META_DOWN_MASK or InputEvent.CTRL_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK or InputEvent.ALT_DOWN_MASK
    return e.modifiersEx and all == wanted
  }

  /**
   * Runs before the panel's own key handling, as Esc does ([escapeBeforeThePanel]): a paste of files or of an image is
   * typed by [type] and consumed; a paste of text is left to the terminal.
   */
  fun install(panel: JBTerminalPanel, clipboard: () -> Transferable? = { CopyPasteManager.getInstance().contents }, type: (String) -> Unit) {
    panel.addPreKeyEventHandler { e ->
      if (!isPasteKey(e)) return@addPreKeyEventHandler
      val text = text(clipboard()) ?: return@addPreKeyEventHandler
      type(text)
      e.consume()
    }
  }
}
