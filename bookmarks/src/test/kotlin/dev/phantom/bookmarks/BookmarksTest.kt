// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.bookmarks

import com.intellij.ide.bookmark.BookmarksManager
import com.intellij.ide.bookmark.LineBookmark
import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.components.service
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class BookmarksTest : BasePlatformTestCase() {
  private val manager get() = BookmarksManager.getInstance(project)!!

  override fun tearDown() {
    try {
      manager.remove()
      manager.groups.forEach { it.remove() }
    } catch (e: Throwable) {
      addSuppressedException(e)
    } finally {
      super.tearDown()
    }
  }

  private fun bookmark(line: Int): LineBookmark = createLineBookmark(project, myFixture.file.virtualFile, line)!!

  fun testNoteIsTheDescriptionAndShowsAfterTheLine() {
    myFixture.configureByText("a.txt", "one\ntwo\nthree\n")
    val bookmark = bookmark(1)
    setNote(project, manager, bookmark, "check this")

    assertEquals("check this", noteOf(manager, bookmark))
    assertEquals("check this", manager.getGroups(bookmark).single().getDescription(bookmark))

    project.service<NoteInlays>().refresh(myFixture.editor)
    val inlays = myFixture.editor.inlayModel.getAfterLineEndElementsInRange(0, myFixture.editor.document.textLength)
    assertEquals(listOf("check this"), inlays.map { (it.renderer as NoteRenderer).note })
    assertEquals(1, myFixture.editor.document.getLineNumber(inlays.single().offset))

    setNote(project, manager, bookmark, "")
    project.service<NoteInlays>().refresh(myFixture.editor)
    assertEmpty(myFixture.editor.inlayModel.getAfterLineEndElementsInRange(0, myFixture.editor.document.textLength))
  }

  fun testSearchEntriesCoverNoteFileLineAndGroup() {
    myFixture.configureByText("Service.txt", "fun start() {}\nfun stop() {}\n")
    val bookmark = bookmark(1)
    val group = manager.addGroup("Work", false)!!
    group.add(bookmark, com.intellij.ide.bookmark.BookmarkType.DEFAULT, "teardown")

    val entry = bookmarkEntries(project, manager).single()
    assertEquals("Work", entry.group)
    assertEquals("teardown", entry.note)
    assertTrue(entry.location, entry.location.endsWith("Service.txt:2"))
    assertEquals("fun stop() {}", entry.lineText)
    assertTrue(entry.searchText.contains("Work"))
  }

  fun testNextSpotWrapsAndSkipsHere() {
    val spots = listOf(Spot("b", 3), Spot("a", 7), Spot("a", 2))
    assertEquals(Spot("a", 7), nextSpot(spots, Spot("a", 2), forward = true))
    assertEquals(Spot("b", 3), nextSpot(spots, Spot("a", 7), forward = true))
    assertEquals(Spot("a", 2), nextSpot(spots, Spot("b", 3), forward = true))
    assertEquals(Spot("b", 3), nextSpot(spots, Spot("a", 2), forward = false))
    assertEquals(Spot("a", 2), nextSpot(spots, Spot("a", 5), forward = false))
    assertEquals(Spot("a", 2), nextSpot(spots, Spot("", -1), forward = true))
    assertNull(nextSpot(listOf(Spot("a", 1)), Spot("a", 1), forward = true))
  }

  fun testBookmarkOnARemovedLineOrFileIsStale() {
    myFixture.configureByText("a.txt", "one\ntwo\nthree")
    val last = bookmark(2)
    val first = bookmark(0)
    assertFalse(isStale(last))
    WriteCommandAction.runWriteCommandAction(project) { myFixture.editor.document.setText("one") }
    assertTrue(isStale(last))
    assertFalse(isStale(first))

    val other = myFixture.addFileToProject("b.txt", "x").virtualFile
    val gone = createLineBookmark(project, other, 0)!!
    runWriteAction { other.delete(this) }
    assertTrue(isStale(gone))
  }

  fun testExportedGroupImportsWithNotes() {
    myFixture.configureByText("a.txt", "one\ntwo\n")
    val bookmark = bookmark(1)
    manager.addGroup("Review", false)!!.add(bookmark, com.intellij.ide.bookmark.BookmarkType.DEFAULT, "look here")
    val json = exportGroup(project, manager.getGroup("Review")!!)
    assertTrue(json, json.contains("\"look here\""))

    manager.getGroup("Review")!!.remove()
    assertNull(manager.getGroup("Review"))

    assertEquals(1, importGroup(project, json))
    val group = manager.getGroup("Review")!!
    val imported = group.getBookmarks().single() as LineBookmark
    assertEquals(1, imported.line)
    assertEquals(myFixture.file.virtualFile, imported.file)
    assertEquals("look here", group.getDescription(imported))
  }

  fun testImportRejectsOtherJson() {
    assertThrows(IllegalArgumentException::class.java) { importGroup(project, "{\"bookmarks\": []}") }
  }
}
