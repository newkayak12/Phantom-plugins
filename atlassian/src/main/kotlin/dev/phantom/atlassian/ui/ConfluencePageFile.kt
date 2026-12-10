// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.ui

import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.testFramework.LightVirtualFile

/** A Confluence page opened as an editor tab; one tab per page id. The JCEF view is in the `dev.phantom.atlassian.jcef` module. */
class ConfluencePageFile(val pageId: String, title: String) : LightVirtualFile(title) {
  init {
    isWritable = false
  }

  override fun equals(other: Any?): Boolean = other is ConfluencePageFile && other.pageId == pageId

  override fun hashCode(): Int = pageId.hashCode()

  companion object {
    fun open(project: Project, pageId: String, title: String, edit: Boolean = false) {
      val editors = FileEditorManager.getInstance(project).openFile(ConfluencePageFile(pageId, title), true)
      if (edit) editors.filterIsInstance<ConfluencePageEditing>().forEach { it.startEditing() }
    }
  }
}

/** The page tab, which lives in the optional JCEF module; without JCEF a page opens as text and cannot be edited there. */
interface ConfluencePageEditing {
  fun startEditing()
}

/** Pure: the page id a link of the site points at, from `/wiki/spaces/<key>/pages/<id>/...` or `?pageId=<id>`. */
object ConfluenceLinks {
  private val PATH = Regex("""/wiki/spaces/[^/]+/pages/(\d+)""")
  private val QUERY = Regex("""[?&]pageId=(\d+)""")

  fun pageId(url: String, site: String): String? {
    if (site.isEmpty() || !(url.startsWith("$site/") || url.startsWith("/wiki/"))) return null
    return (PATH.find(url) ?: QUERY.find(url))?.groupValues?.get(1)
  }
}
