// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.bookmarks

import com.intellij.ide.bookmark.BookmarksManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.ui.Messages

/** Adds or edits the note of the line bookmark at the caret, creating the bookmark when the line has none. */
class EditBookmarkNoteAction : DumbAwareAction() {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabledAndVisible =
      e.project != null && e.getData(CommonDataKeys.EDITOR) != null && e.getData(CommonDataKeys.VIRTUAL_FILE) != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val editor = e.getData(CommonDataKeys.EDITOR) ?: return
    val file = e.getData(CommonDataKeys.VIRTUAL_FILE) ?: return
    val manager = BookmarksManager.getInstance(project) ?: return
    val line = editor.caretModel.logicalPosition.line
    val bookmark = lineBookmarkAt(manager, file, line) ?: createLineBookmark(project, file, line) ?: return
    val note = Messages.showInputDialog(
      project,
      BookmarksBundle.message("note.dialog.message"),
      BookmarksBundle.message("note.dialog.title"),
      null,
      noteOf(manager, bookmark).orEmpty(),
      null,
    ) ?: return
    setNote(project, manager, bookmark, note.trim())
  }
}
