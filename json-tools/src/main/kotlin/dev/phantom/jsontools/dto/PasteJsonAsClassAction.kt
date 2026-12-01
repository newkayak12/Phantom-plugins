// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jsontools.dto

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.codeStyle.CodeStyleManager
import com.intellij.psi.codeStyle.JavaCodeStyleManager
import dev.phantom.jsontools.JsonToolsBundle
import java.awt.datatransfer.DataFlavor

/** Editor action for Java and Kotlin files: inserts the generated types at the caret, starting from JSON on the clipboard. */
class PasteJsonAsClassAction : DumbAwareAction() {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    val file = e.getData(CommonDataKeys.PSI_FILE)
    e.presentation.isEnabledAndVisible = e.getData(CommonDataKeys.EDITOR)?.document?.isWritable == true && file != null && language(file.name) != null
  }

  override fun actionPerformed(e: AnActionEvent) {
    val project = e.project ?: return
    val editor = e.getData(CommonDataKeys.EDITOR) ?: return
    val file = e.getData(CommonDataKeys.PSI_FILE) ?: return
    val language = language(file.name) ?: return
    val clipboard = CopyPasteManager.getInstance().getContents<String>(DataFlavor.stringFlavor)?.trim().orEmpty()
    val dialog = DtoDialog(project, if (clipboard.startsWith("{") || clipboard.startsWith("[")) clipboard else "", language)
    if (!dialog.showAndGet()) return
    val text = DtoGenerator.generate(dialog.json, dialog.className, language, standalone = false)
    WriteCommandAction.runWriteCommandAction(project, JsonToolsBundle.message("action.PhantomPasteJsonAsClass.text"), null, {
      val start = editor.caretModel.offset
      editor.document.insertString(start, text)
      PsiDocumentManager.getInstance(project).commitDocument(editor.document)
      // Qualified names keep the pasted text valid in any file; Java shortens them to imports, Kotlin files keep them because
      // Phantom does not bundle the Kotlin plugin that would resolve them.
      val end = start + text.length
      if (language == DtoLanguage.JAVA) {
        val marker = editor.document.createRangeMarker(start, end)
        JavaCodeStyleManager.getInstance(project).shortenClassReferences(file, start, end)
        CodeStyleManager.getInstance(project).reformatText(file, marker.startOffset, marker.endOffset)
        marker.dispose()
      }
    }, file)
  }

  private fun language(name: String) = DtoLanguage.entries.firstOrNull { name.endsWith("." + it.extension) }
}
