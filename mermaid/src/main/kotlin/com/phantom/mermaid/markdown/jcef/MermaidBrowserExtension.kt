// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
// Modified by Phantom contributors, 2026; see the Git history of https://github.com/newkayak12/Phantom-plugins.
package com.phantom.mermaid.markdown.jcef

import com.phantom.mermaid.markdown.preview.MermaidPreviewStaticServer

import org.intellij.plugins.markdown.extensions.MarkdownBrowserPreviewExtension
import org.intellij.plugins.markdown.ui.preview.MarkdownHtmlPanel
import org.intellij.plugins.markdown.ui.preview.ResourceProvider

private const val THEME_DEFINITION_FILENAME = "mermaid/themeDefinition.js"

internal class MermaidBrowserExtension : MarkdownBrowserPreviewExtension, ResourceProvider {

  override val scripts: List<String> = listOf(
    THEME_DEFINITION_FILENAME,
    "mermaid.js",
  )

  override val styles: List<String> = listOf("mermaid.css")

  // phantom-idea: mermaid.js.map is not packaged (5 MB only the browser's dev tools read), so it is not offered either
  override fun canProvide(resourceName: String): Boolean {
    return resourceName in scripts || resourceName in styles
  }

  override fun loadResource(resourceName: String): ResourceProvider.Resource? {
    return when (resourceName) {
      THEME_DEFINITION_FILENAME -> ResourceProvider.Resource(
        "window.mermaidTheme = '${determineMermaidTheme()}';".toByteArray()
      )

      // Phantom: the same in-memory copy the diagram preview uses, not mermaid.js read again for every Markdown preview
      else -> MermaidPreviewStaticServer.obtainWebApplicationResource(resourceName)?.let { ResourceProvider.Resource(it) }
    }
  }

  override val resourceProvider: ResourceProvider = this

  override fun dispose() {}

  class Provider : MarkdownBrowserPreviewExtension.Provider {
    override fun createBrowserExtension(panel: MarkdownHtmlPanel): MarkdownBrowserPreviewExtension {
      return MermaidBrowserExtension()
    }
  }
}
