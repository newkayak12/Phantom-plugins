// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.bookmarks

import com.intellij.ide.bookmark.BookmarksManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.DumbAwareAction

internal data class Spot(val path: String, val line: Int) : Comparable<Spot> {
  override fun compareTo(other: Spot): Int = compareValuesBy(this, other, Spot::path, Spot::line)
}

/** The next spot after [here] in path and line order, wrapping around; null when there is no other spot. */
internal fun nextSpot(spots: Collection<Spot>, here: Spot, forward: Boolean): Spot? {
  val others = spots.filter { it != here }.sorted()
  if (others.isEmpty()) return null
  return if (forward) others.firstOrNull { it > here } ?: others.first() else others.lastOrNull { it < here } ?: others.last()
}

/**
 * Goes to the next or previous line bookmark of all groups, in the current file or the whole project, ordered by path
 * and line. The platform's own Next/Previous Bookmark follow the order of one bookmark list instead.
 */
abstract class GotoBookmarkAction(private val forward: Boolean, private val inFile: Boolean) : DumbAwareAction() {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabled = e.project != null && (!inFile || e.getData(CommonDataKeys.VIRTUAL_FILE) != null)
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val manager = BookmarksManager.getInstance(project) ?: return
    val file = e.getData(CommonDataKeys.VIRTUAL_FILE)
    val line = e.getData(CommonDataKeys.EDITOR)?.caretModel?.logicalPosition?.line ?: -1
    val bookmarks = lineBookmarks(manager).filter { it.file.isValid && (!inFile || it.file == file) }
    val here = Spot(file?.path.orEmpty(), line)
    val target = nextSpot(bookmarks.map { Spot(it.file.path, it.line) }, here, forward) ?: return
    val bookmark = bookmarks.first { it.file.path == target.path && it.line == target.line }
    OpenFileDescriptor(project, bookmark.file, bookmark.line, 0).navigate(true)
  }
}

class NextBookmarkInFileAction : GotoBookmarkAction(forward = true, inFile = true)

class PreviousBookmarkInFileAction : GotoBookmarkAction(forward = false, inFile = true)

class NextBookmarkInProjectAction : GotoBookmarkAction(forward = true, inFile = false)

class PreviousBookmarkInProjectAction : GotoBookmarkAction(forward = false, inFile = false)
