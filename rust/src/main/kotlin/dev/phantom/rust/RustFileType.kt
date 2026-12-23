// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.icons.AllIcons
import com.intellij.openapi.fileTypes.LanguageFileType
import dev.phantom.rust.lang.RustLanguage
import javax.swing.Icon

/**
 * .rs files: the plugin's lexer colors them and matches braces and comments; rust-analyzer adds semantic tokens,
 * completion and navigation through LSP4IJ.
 */
class RustFileType private constructor() : LanguageFileType(RustLanguage) {
  override fun getName(): String = "Rust"

  override fun getDescription(): String = RustBundle.message("filetype.description")

  override fun getDefaultExtension(): String = "rs"

  override fun getIcon(): Icon = AllIcons.FileTypes.Text

  companion object {
    @JvmField
    val INSTANCE = RustFileType()
  }
}
