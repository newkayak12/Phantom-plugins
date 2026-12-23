// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.ide.actions.CreateFileFromTemplateAction
import com.intellij.ide.actions.CreateFileFromTemplateDialog
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDirectory

/** New | Swift File, with the kinds Xcode's new file sheet offers most: a plain file, a SwiftUI view and an XCTestCase. */
class NewSwiftFileAction : CreateFileFromTemplateAction(), DumbAware {
  override fun buildDialog(project: Project, directory: PsiDirectory, builder: CreateFileFromTemplateDialog.Builder) {
    val icon = SwiftFileType.INSTANCE.icon
    builder.setTitle(SwiftBundle.message("newFile.title"))
      .addKind(SwiftBundle.message("newFile.kind.file"), icon, TEMPLATE_FILE)
      .addKind(SwiftBundle.message("newFile.kind.swiftUiView"), icon, TEMPLATE_SWIFTUI_VIEW)
      .addKind(SwiftBundle.message("newFile.kind.xcTestCase"), icon, TEMPLATE_XCTEST_CASE)
  }

  override fun getActionName(directory: PsiDirectory, newName: String, templateName: String): String = SwiftBundle.message("newFile.title")

  companion object {
    const val TEMPLATE_FILE = "Swift File"
    const val TEMPLATE_SWIFTUI_VIEW = "SwiftUI View"
    const val TEMPLATE_XCTEST_CASE = "XCTestCase"
  }
}
