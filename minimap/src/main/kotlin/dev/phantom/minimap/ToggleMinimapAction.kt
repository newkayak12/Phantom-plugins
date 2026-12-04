// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.DumbAwareToggleAction

/**
 * Turns the minimap off or on for the file type of the current editor. The choice is kept in the settings, so every
 * editor of that file type follows it, now and after a restart.
 */
class ToggleMinimapAction : DumbAwareToggleAction() {
  override fun getActionUpdateThread() = ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    super.update(e)
    e.presentation.isEnabled = MinimapSettings.getInstance().state.enabled && fileTypeName(e) != null
  }

  override fun isSelected(e: AnActionEvent): Boolean {
    val state = MinimapSettings.getInstance().state
    val type = fileTypeName(e) ?: return false
    return state.enabled && type !in state.hiddenFileTypes
  }

  override fun setSelected(e: AnActionEvent, state: Boolean) {
    val type = fileTypeName(e) ?: return
    MinimapSettings.getInstance().setHidden(type, !state)
    MinimapEditorListener.reinstallAll()
  }

  private fun fileTypeName(e: AnActionEvent): String? {
    val editor = e.getData(CommonDataKeys.EDITOR) ?: return null
    return FileDocumentManager.getInstance().getFile(editor.document)?.fileType?.name
  }
}
