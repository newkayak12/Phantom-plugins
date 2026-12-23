// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.preview

import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProvider
import com.intellij.icons.AllIcons
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.util.SystemInfo
import com.intellij.psi.PsiElement
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.lang.SwiftFile

/** A Show Preview icon on each `#Preview` and `PreviewProvider` type; it opens the SwiftUI Preview tool window there. */
class SwiftPreviewLineMarkerProvider : LineMarkerProvider {
  override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? {
    if (!SystemInfo.isMac || element.firstChild != null) return null
    val index = indexAt(element) ?: return null
    return LineMarkerInfo(
      element,
      element.textRange,
      AllIcons.Actions.Preview,
      { SwiftBundle.message("preview.show") },
      { _, target -> target.containingFile.virtualFile?.let { SwiftPreviewToolWindowFactory.show(target.project, it, index) } },
      GutterIconRenderer.Alignment.LEFT,
      { SwiftBundle.message("preview.show") },
    )
  }

  companion object {
    /** The index of the preview starting at [element] among its file's previews. */
    fun indexAt(element: PsiElement): Int? {
      val file = element.containingFile as? SwiftFile ?: return null
      val previews = CachedValuesManager.getCachedValue(file) { CachedValueProvider.Result.create(SwiftPreviews.find(file.viewProvider.contents), file) }
      return previews.indexOfFirst { it.offset == element.textRange.startOffset }.takeIf { it >= 0 }
    }
  }
}
