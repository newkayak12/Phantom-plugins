// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.bookmarks

import com.intellij.ide.bookmark.Bookmark
import com.intellij.ide.bookmark.BookmarkProvider
import com.intellij.ide.bookmark.BookmarkType
import com.intellij.ide.bookmark.BookmarksManager
import com.intellij.ide.bookmark.FileBookmark
import com.intellij.ide.bookmark.LineBookmark
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile

internal fun lineBookmarks(manager: BookmarksManager): List<LineBookmark> = manager.bookmarks.filterIsInstance<LineBookmark>()

/** The note of a bookmark is its description in the Bookmarks tool window, so it is stored and moved with the bookmark. */
internal fun noteOf(manager: BookmarksManager, bookmark: Bookmark): String? =
  manager.getGroups(bookmark).firstNotNullOfOrNull { group -> group.getDescription(bookmark)?.takeIf { it.isNotBlank() } }

internal fun setNote(project: Project, manager: BookmarksManager, bookmark: Bookmark, note: String) {
  val groups = manager.getGroups(bookmark)
  if (groups.isNotEmpty()) {
    groups.forEach { it.setDescription(bookmark, note) }
    return
  }
  val group = manager.defaultGroup ?: manager.addGroup(project.name, true) ?: return
  group.add(bookmark, BookmarkType.DEFAULT, note)
}

/**
 * Creates a line bookmark through whichever provider understands the attributes the platform persists ("url", "line").
 * The line bookmark provider is internal to the Bookmarks Manager plugin, so it is found through the extension point.
 */
internal fun createLineBookmark(project: Project, file: VirtualFile, line: Int): LineBookmark? =
  BookmarkProvider.EP.getExtensions(project).firstNotNullOfOrNull {
    it.createBookmark(mapOf("url" to file.url, "line" to line.toString())) as? LineBookmark
  }

internal fun lineBookmarkAt(manager: BookmarksManager, file: VirtualFile, line: Int): LineBookmark? =
  lineBookmarks(manager).firstOrNull { it.file == file && it.line == line }

internal fun location(project: Project, bookmark: Bookmark): String {
  if (bookmark !is FileBookmark) return bookmark.prepareDefaultDescription() ?: bookmark.toString()
  val file = bookmark.file
  val path = project.guessProjectDir()?.let { VfsUtilCore.getRelativePath(file, it) } ?: file.name
  return if (bookmark is LineBookmark) "$path:${bookmark.line + 1}" else path
}
