// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.icons.AllIcons
import com.intellij.openapi.fileTypes.LanguageFileType
import dev.phantom.swift.lang.SwiftLanguage
import javax.swing.Icon

/**
 * .swift files: the plugin's lexer colors them and matches braces and comments; SourceKit-LSP adds semantic tokens,
 * completion and navigation through LSP4IJ. Phantom ships no Swift TextMate grammar.
 */
class SwiftFileType private constructor() : LanguageFileType(SwiftLanguage) {
  override fun getName(): String = "Swift"

  override fun getDescription(): String = SwiftBundle.message("filetype.description")

  override fun getDefaultExtension(): String = "swift"

  override fun getIcon(): Icon = AllIcons.FileTypes.Text

  companion object {
    @JvmField
    val INSTANCE = SwiftFileType()
  }
}
