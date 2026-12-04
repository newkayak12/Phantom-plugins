// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.EditorKind
import com.intellij.openapi.editor.event.EditorFactoryEvent
import com.intellij.openapi.editor.event.EditorFactoryListener
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.Key
import java.awt.BorderLayout
import javax.swing.JComponent

/**
 * Puts a [MinimapPanel] beside each main text editor when it is created and disposes it with the editor. Registered as
 * an editorFactoryListener extension, so nothing runs at startup beyond the editors the IDE opens anyway.
 */
class MinimapEditorListener : EditorFactoryListener {
  override fun editorCreated(event: EditorFactoryEvent) {
    install(event.editor)
  }

  override fun editorReleased(event: EditorFactoryEvent) {
    uninstall(event.editor)
  }

  companion object {
    private val PANEL = Key.create<MinimapPanel>("dev.phantom.minimap.panel")

    fun panelOf(editor: Editor): MinimapPanel? = editor.getUserData(PANEL)

    fun install(editor: Editor, kind: EditorKind = EditorKind.MAIN_EDITOR) {
      val settings = MinimapSettings.getInstance().state
      if (!settings.enabled || editor !is EditorEx) return
      if (editor.isOneLineMode || editor.editorKind != kind) return
      if (editor.document.lineCount > settings.maxLines || panelOf(editor) != null) return
      val file = FileDocumentManager.getInstance().getFile(editor.document)
      if (!MinimapRules.allowedFor(settings, file?.extension, file?.fileType?.name)) return
      // The editor component lays out its scroll pane in the center of a BorderLayout; any other layout is left alone.
      val host = editor.component as? JComponent ?: return
      if (host.layout !is BorderLayout) return
      val panel = MinimapPanel(editor, settings)
      editor.putUserData(PANEL, panel)
      host.add(panel, if (settings.left) BorderLayout.WEST else BorderLayout.EAST)
      host.revalidate()
    }

    fun uninstall(editor: Editor) {
      val panel = panelOf(editor) ?: return
      editor.putUserData(PANEL, null)
      panel.parent?.let { it.remove(panel); it.revalidate(); it.repaint() }
      Disposer.dispose(panel)
    }

    /** Applies changed settings to every open editor. */
    fun reinstallAll() {
      for (editor in EditorFactory.getInstance().allEditors) {
        uninstall(editor)
        install(editor)
      }
    }
  }
}
