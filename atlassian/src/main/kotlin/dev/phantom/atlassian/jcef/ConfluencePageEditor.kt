// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian.jcef

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import dev.phantom.atlassian.AtlassianBundle
import dev.phantom.atlassian.AtlassianSettings
import dev.phantom.atlassian.AtlassianText
import dev.phantom.atlassian.ui.ConfluencePageFile

class ConfluencePageEditorProvider : FileEditorProvider, DumbAware {
  override fun accept(project: Project, file: VirtualFile): Boolean = file is ConfluencePageFile

  override fun createEditor(project: Project, file: VirtualFile): FileEditor = ConfluencePageEditor(project, file as ConfluencePageFile)

  override fun getEditorTypeId(): String = "dev.phantom.atlassian.confluence.page"

  override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.HIDE_DEFAULT_EDITOR
}

/** A Confluence page as Confluence renders it for export: macros (tables of contents, panels, code) are already HTML. */
class ConfluencePageEditor(project: Project, private val page: ConfluencePageFile) : AtlassianHtmlEditor(project, page) {
  override fun fetch(): Rendered {
    val client = AtlassianSettings.getInstance().confluence()
    val (found, html) = client.rendered(page.pageId)
    val body = client.inlineImages(html, site())
    return Rendered(document(found.title, "<h1>${escape(found.title)}</h1>$body"), AtlassianText.fromHtml(body))
  }

  override fun getName(): String = AtlassianBundle.message("tab.confluence")
}
