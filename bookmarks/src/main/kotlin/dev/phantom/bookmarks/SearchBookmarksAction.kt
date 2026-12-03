// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.bookmarks

import com.intellij.ide.bookmark.Bookmark
import com.intellij.ide.bookmark.BookmarksManager
import com.intellij.ide.bookmark.LineBookmark
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.util.TextRange
import com.intellij.ui.SimpleListCellRenderer

internal data class BookmarkEntry(val bookmark: Bookmark, val group: String, val note: String?, val location: String, val lineText: String?) {
  /** What the popup's speed search matches: note, file and line, the bookmarked line's text and the group. */
  val searchText: String get() = listOfNotNull(note, location, lineText, group).joinToString(" ")

  val display: String get() = listOfNotNull(note, location, lineText).joinToString("  ·  ")
}

/**
 * The text of a line bookmark's line: the one the platform persists once it has seen the line, else the line of a loaded
 * document. Files that are not loaded are not read, so the popup opens at once.
 */
private fun lineText(bookmark: Bookmark): String? {
  bookmark.attributes["lineText"]?.let { return it }
  if (bookmark !is LineBookmark) return null
  val document = FileDocumentManager.getInstance().getCachedDocument(bookmark.file) ?: return null
  if (bookmark.line >= document.lineCount) return null
  return document.getText(TextRange(document.getLineStartOffset(bookmark.line), document.getLineEndOffset(bookmark.line)))
}

/** Every bookmark of every group; a bookmark in two groups is listed twice, once per group. */
internal fun bookmarkEntries(project: Project, manager: BookmarksManager): List<BookmarkEntry> =
  manager.groups.flatMap { group ->
    group.getBookmarks().map { bookmark ->
      BookmarkEntry(
        bookmark = bookmark,
        group = group.name,
        note = group.getDescription(bookmark)?.takeIf { it.isNotBlank() },
        location = location(project, bookmark),
        lineText = lineText(bookmark)?.trim()?.takeIf { it.isNotEmpty() },
      )
    }
  }

/** A popup over the bookmarks of all groups, filtered as the user types, that jumps to the chosen one. */
class SearchBookmarksAction : DumbAwareAction() {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabled = e.project != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val manager = BookmarksManager.getInstance(project) ?: return
    val entries = bookmarkEntries(project, manager)
    JBPopupFactory.getInstance().createPopupChooserBuilder(entries)
      .setTitle(BookmarksBundle.message("search.popup.title"))
      .setRenderer(SimpleListCellRenderer.create { label, entry, _ -> label.text = "${entry.display}  [${entry.group}]" })
      .setNamerForFiltering { it.searchText }
      .setItemChosenCallback { if (it.bookmark.canNavigate()) it.bookmark.navigate(true) }
      .createPopup()
      .showCenteredInCurrentWindow(project)
  }
}
