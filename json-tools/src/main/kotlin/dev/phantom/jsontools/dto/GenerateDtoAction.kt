// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jsontools.dto

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.LangDataKeys
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.ui.Messages
import com.intellij.psi.JavaDirectoryService
import com.intellij.psi.PsiDirectory
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiFileFactory
import dev.phantom.jsontools.JsonToolsBundle

/** New | DTO from JSON on a source package: writes the generated types into a new file there. */
class GenerateDtoAction : DumbAwareAction() {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabledAndVisible = directory(e)?.let { JavaDirectoryService.getInstance().getPackage(it) } != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val directory = directory(e) ?: return
    val dialog = DtoDialog(project, "", null)
    if (!dialog.showAndGet()) return
    val packageName = JavaDirectoryService.getInstance().getPackage(directory)?.qualifiedName
    val text = DtoGenerator.generate(dialog.json, dialog.className, dialog.language, packageName)
    val fileName = DtoGenerator.typeName(dialog.className) + "." + dialog.language.extension
    if (directory.findFile(fileName) != null) {
      Messages.showErrorDialog(project, JsonToolsBundle.message("dto.error.exists", fileName), JsonToolsBundle.message("dto.dialog.title"))
      return
    }
    val created = WriteCommandAction.writeCommandAction(project).withName(JsonToolsBundle.message("dto.dialog.title")).compute<PsiFile, Throwable> {
      val file = PsiFileFactory.getInstance(project)
        .createFileFromText(fileName, FileTypeManager.getInstance().getFileTypeByFileName(fileName), text)
      directory.add(file) as PsiFile
    }
    created.navigate(true)
  }

  private fun directory(e: AnActionEvent): PsiDirectory? =
    e.getData(LangDataKeys.IDE_VIEW)?.directories?.singleOrNull() ?: e.getData(CommonDataKeys.PSI_ELEMENT) as? PsiDirectory
}
