// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.bookmarks

import com.intellij.ide.bookmark.Bookmark
import com.intellij.ide.bookmark.BookmarkGroup
import com.intellij.ide.bookmark.BookmarksListener
import com.intellij.ide.bookmark.BookmarksManager
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorCustomElementRenderer
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.Inlay
import com.intellij.openapi.editor.colors.EditorFontType
import com.intellij.openapi.editor.event.EditorFactoryEvent
import com.intellij.openapi.editor.event.EditorFactoryListener
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.Key
import com.intellij.ui.JBColor
import java.awt.Graphics
import java.awt.Rectangle

private val NOTE_INLAYS = Key.create<List<Inlay<*>>>("dev.phantom.bookmarks.noteInlays")

/** Shows each line bookmark's note after the end of its line. */
@Service(Service.Level.PROJECT)
class NoteInlays(private val project: Project) {
  fun refresh(editor: Editor) {
    editor.getUserData(NOTE_INLAYS)?.forEach(Disposer::dispose)
    editor.putUserData(NOTE_INLAYS, null)
    val file = FileDocumentManager.getInstance().getFile(editor.document) ?: return
    val manager = BookmarksManager.getInstance(project) ?: return
    val document = editor.document
    val inlays = lineBookmarks(manager)
      .filter { it.file == file && it.line < document.lineCount }
      .mapNotNull { bookmark ->
        val note = noteOf(manager, bookmark) ?: return@mapNotNull null
        editor.inlayModel.addAfterLineEndElement(document.getLineEndOffset(bookmark.line), true, NoteRenderer(note))
      }
    if (inlays.isNotEmpty()) editor.putUserData(NOTE_INLAYS, inlays)
  }

  fun refreshAll() {
    EditorFactory.getInstance().allEditors.filter { it.project == project && !it.isDisposed }.forEach(::refresh)
  }
}

internal class NoteRenderer(val note: String) : EditorCustomElementRenderer {
  private val text = "  $note"

  override fun calcWidthInPixels(inlay: Inlay<*>): Int {
    val editor = inlay.editor
    return editor.contentComponent.getFontMetrics(editor.colorsScheme.getFont(EditorFontType.ITALIC)).stringWidth(text)
  }

  override fun paint(inlay: Inlay<*>, g: Graphics, targetRegion: Rectangle, textAttributes: TextAttributes) {
    val editor = inlay.editor
    val font = editor.colorsScheme.getFont(EditorFontType.ITALIC)
    val metrics = editor.contentComponent.getFontMetrics(font)
    val attributes = editor.colorsScheme.getAttributes(DefaultLanguageHighlighterColors.INLAY_TEXT_WITHOUT_BACKGROUND)
    g.font = font
    g.color = attributes?.foregroundColor ?: JBColor.GRAY
    g.drawString(text, targetRegion.x, targetRegion.y + (targetRegion.height - metrics.height) / 2 + metrics.ascent)
  }
}

/** Redraws the notes when a bookmark, its note or its line changes. */
internal class NoteInlayRefresher(private val project: Project) : BookmarksListener {
  private fun schedule() {
    ApplicationManager.getApplication().invokeLater({ project.service<NoteInlays>().refreshAll() }, project.disposed)
  }

  override fun bookmarkAdded(group: BookmarkGroup, bookmark: Bookmark) = schedule()

  override fun bookmarkRemoved(group: BookmarkGroup, bookmark: Bookmark) = schedule()

  override fun bookmarkChanged(group: BookmarkGroup, bookmark: Bookmark) = schedule()

  override fun groupRemoved(group: BookmarkGroup) = schedule()

  override fun structureChanged(node: Any?) = schedule()
}

/** Draws the notes of a file when its editor opens; editors without line bookmarks get nothing. */
internal class NoteInlayEditorListener : EditorFactoryListener {
  override fun editorCreated(event: EditorFactoryEvent) {
    val project = event.editor.project ?: return
    if (project.isDisposed) return
    project.service<NoteInlays>().refresh(event.editor)
  }
}
