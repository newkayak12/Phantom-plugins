// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.xcode

import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import com.intellij.ui.EditorNotifications
import com.redhat.devtools.lsp4ij.LanguageServerManager
import dev.phantom.swift.SourceKitLspFactory
import dev.phantom.swift.SwiftBundle
import java.util.function.Function
import javax.swing.JComponent

/** Banner on a .swift file in a folder with only an Xcode project, offering to set up xcode-build-server. */
class XcodeBuildServerNotificationProvider : EditorNotificationProvider, DumbAware {
  override fun collectNotificationData(project: Project, file: VirtualFile): Function<in FileEditor, out JComponent?>? {
    if (!SystemInfo.isMac || file.extension != "swift") return null
    val root = project.guessProjectDir() ?: return null
    val setup = XcodeBuildServer.setupNeeded(file, root) ?: return null
    return Function { editor ->
      EditorNotificationPanel(editor, EditorNotificationPanel.Status.Info).apply {
        if (setup.generate) {
          text(SwiftBundle.message("xcodeBuildServer.banner.xcodegen"))
          createActionLabel(SwiftBundle.message("xcodeBuildServer.generate")) { XcodeBuildServerSetup.start(project, setup) }
        } else {
          text(SwiftBundle.message("xcodeBuildServer.banner"))
          createActionLabel(SwiftBundle.message("xcodeBuildServer.setUp")) { XcodeBuildServerSetup.start(project, setup) }
        }
      }
    }
  }
}

/**
 * Runs only on the user's click: generates the .xcodeproj with xcodegen when only project.yml exists, lists the schemes,
 * asks for one, runs xcode-build-server config, restarts sourcekit-lsp.
 */
internal object XcodeBuildServerSetup {
  private val title get() = SwiftBundle.message("xcodeBuildServer.setUp")

  fun start(project: Project, setup: XcodeBuildServer.Setup) {
    val folder = setup.folder
    background(project) {
      val tool = XcodeBuildServer.findTool() ?: return@background onEdt { Messages.showInfoMessage(project, SwiftBundle.message("xcodeBuildServer.missing"), title) }
      if (setup.generate) {
        val xcodegen = XcodeBuildServer.findXcodeGen()
          ?: return@background onEdt { Messages.showInfoMessage(project, SwiftBundle.message("xcodeBuildServer.xcodegenMissing"), title) }
        val generated = ExecUtil.execAndGetOutput(XcodeBuildServer.generateCommand(xcodegen, folder.toNioPath()), 120_000)
        if (generated.exitCode != 0) {
          return@background onEdt { Messages.showErrorDialog(project, (generated.stderr + generated.stdout).trim(), title) }
        }
        VfsUtil.markDirtyAndRefresh(false, false, true, folder)
      }
      val container = XcodeBuildServer.container(folder)?.name
        ?: return@background onEdt { Messages.showErrorDialog(project, SwiftBundle.message("xcodeBuildServer.noProject"), title) }
      val list = ExecUtil.execAndGetOutput(XcodeBuildServer.listCommand(folder.toNioPath(), container), 120_000)
      val schemes = if (list.exitCode == 0) XcodeBuildServer.parseSchemes(list.stdout) else emptyList()
      if (schemes.isEmpty()) {
        return@background onEdt { Messages.showErrorDialog(project, SwiftBundle.message("xcodeBuildServer.noSchemes", list.stderr.trim()), title) }
      }
      onEdt {
        val scheme = if (schemes.size == 1) {
          schemes.single()
        } else {
          val index = Messages.showChooseDialog(project, SwiftBundle.message("xcodeBuildServer.scheme"), title, null, schemes.toTypedArray(), schemes.first())
          schemes.getOrNull(index) ?: return@onEdt
        }
        background(project) {
          val output = ExecUtil.execAndGetOutput(XcodeBuildServer.configCommand(tool, folder.toNioPath(), container, scheme), 120_000)
          if (output.exitCode != 0) {
            return@background onEdt { Messages.showErrorDialog(project, (output.stderr + output.stdout).trim(), title) }
          }
          VfsUtil.markDirtyAndRefresh(false, false, true, folder)
          EditorNotifications.getInstance(project).updateAllNotifications()
          // sourcekit-lsp reads buildServer.json when it opens a workspace, so the running server has to start again
          LanguageServerManager.getInstance(project).stop(SourceKitLspFactory.ID)
          LanguageServerManager.getInstance(project).start(SourceKitLspFactory.ID)
        }
      }
    }
  }

  private fun background(project: Project, work: () -> Unit) {
    object : Task.Backgroundable(project, SwiftBundle.message("xcodeBuildServer.progress"), true) {
      override fun run(indicator: ProgressIndicator) = work()
    }.queue()
  }

  private fun onEdt(work: () -> Unit) = ApplicationManager.getApplication().invokeLater(work)
}
