// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.bookmarks

import com.intellij.ide.bookmark.Bookmark
import com.intellij.ide.bookmark.BookmarksManager
import com.intellij.ide.bookmark.FileBookmark
import com.intellij.ide.bookmark.LineBookmark
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.ui.Messages

private const val LISTED_STALE = 20

/** A bookmark whose file is gone, or whose line no longer exists or could not be found again after an edit. */
internal fun isStale(bookmark: Bookmark): Boolean {
  // The Bookmarks Manager replaces a line bookmark it cannot place any more with its internal InvalidBookmark class
  if (bookmark.javaClass.simpleName == "InvalidBookmark") return true
  if (bookmark !is FileBookmark) return false
  val file = bookmark.file
  if (!file.isValid || !file.exists()) return true
  if (bookmark !is LineBookmark) return false
  val document = FileDocumentManager.getInstance().getDocument(file) ?: return false
  return bookmark.line >= document.lineCount
}

internal fun staleBookmarks(manager: BookmarksManager): List<Bookmark> = manager.bookmarks.filter(::isStale)

/** Lists the stale bookmarks of all groups and removes them after one confirmation. */
class CleanStaleBookmarksAction : DumbAwareAction() {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabled = e.project != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val manager = BookmarksManager.getInstance(project) ?: return
    val stale = staleBookmarks(manager)
    val title = BookmarksBundle.message("stale.dialog.title")
    if (stale.isEmpty()) {
      Messages.showInfoMessage(project, BookmarksBundle.message("stale.none"), title)
      return
    }
    val listed = stale.take(LISTED_STALE).joinToString("\n") { location(project, it) }
    val more = if (stale.size > LISTED_STALE) "\n" + BookmarksBundle.message("stale.more", stale.size - LISTED_STALE) else ""
    val answer = Messages.showYesNoDialog(
      project,
      BookmarksBundle.message("stale.confirm", stale.size) + "\n\n" + listed + more,
      title,
      Messages.getQuestionIcon(),
    )
    if (answer == Messages.YES) stale.forEach(manager::remove)
  }
}
