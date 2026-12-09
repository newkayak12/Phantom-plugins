// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.ui

import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.testFramework.LightVirtualFile

/** A Jira issue opened as an editor tab; one tab per issue key. The JCEF view is in the `dev.phantom.atlassian.jcef` module. */
class JiraIssueFile(val key: String) : LightVirtualFile(key) {
  init {
    isWritable = false
  }

  override fun equals(other: Any?): Boolean = other is JiraIssueFile && other.key == key

  override fun hashCode(): Int = key.hashCode()

  companion object {
    fun open(project: Project, key: String) {
      FileEditorManager.getInstance(project).openFile(JiraIssueFile(key), true)
    }
  }
}

/** Pure: the issue key a link of the site points at (`/browse/APP-7`, `?selectedIssue=APP-7`). */
object JiraLinks {
  private val BROWSE = Regex("""/browse/([A-Z][A-Z0-9_]*-\d+)""")
  private val SELECTED = Regex("""[?&]selectedIssue=([A-Z][A-Z0-9_]*-\d+)""")

  fun issueKey(url: String, site: String): String? {
    if (site.isEmpty() || !(url.startsWith("$site/") || url.startsWith("/"))) return null
    return (BROWSE.find(url) ?: SELECTED.find(url))?.groupValues?.get(1)
  }
}
