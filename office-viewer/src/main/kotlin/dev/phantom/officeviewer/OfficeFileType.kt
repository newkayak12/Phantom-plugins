// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.officeviewer

import com.intellij.icons.AllIcons
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.vfs.VirtualFile
import javax.swing.Icon

/** Word, Excel and PowerPoint files: binary, shown by [OfficeFileEditorProvider] and never edited. */
class OfficeFileType private constructor() : FileType {
  override fun getName(): String = "Office Document"

  override fun getDescription(): String = OfficeViewerBundle.message("filetype.office.description")

  override fun getDefaultExtension(): String = "xlsx"

  override fun getIcon(): Icon = AllIcons.FileTypes.Any_type

  override fun isBinary(): Boolean = true

  override fun isReadOnly(): Boolean = true

  override fun getCharset(file: VirtualFile, content: ByteArray): String? = null

  companion object {
    @JvmField
    val INSTANCE = OfficeFileType()
  }
}
