// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.officeviewer

import com.intellij.openapi.fileEditor.ex.FileEditorProviderManager
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class OfficeFileTypeTest : BasePlatformTestCase() {
  fun `test office extensions are binary read-only office files`() {
    for (extension in listOf("xlsx", "xls", "docx", "doc", "pptx", "ppt")) {
      val type = FileTypeManager.getInstance().getFileTypeByFileName("a.$extension")
      assertSame(extension, OfficeFileType.INSTANCE, type)
      assertTrue(type.isBinary)
      assertTrue(type.isReadOnly)
    }
  }

  fun `test the viewer is the editor for an office file`() {
    val file = myFixture.tempDirFixture.createFile("book.xlsx")
    val providers = FileEditorProviderManager.getInstance().getProviderList(project, file)
    assertTrue(providers.toString(), providers.any { it is OfficeFileEditorProvider })
  }
}
