// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.grpc

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiManager
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import java.util.function.Function
import javax.swing.JComponent

/** Banner on a .proto file whose generated grpc-java / grpc-kotlin sources were written before its last change. */
class GrpcStaleNotificationProvider : EditorNotificationProvider {
  override fun collectNotificationData(project: Project, file: VirtualFile): Function<in FileEditor, out JComponent?>? {
    if (file.fileType != ProtoFileType.INSTANCE || DumbService.isDumb(project)) return null
    val proto = PsiManager.getInstance(project).findFile(file) as? ProtoFile ?: return null
    val stale = GrpcJava.staleGeneratedFiles(proto)
    if (stale.isEmpty()) return null
    return Function { editor ->
      EditorNotificationPanel(editor, EditorNotificationPanel.Status.Warning).text(GrpcBundle.message("stale.generated", stale.first().name))
    }
  }
}
