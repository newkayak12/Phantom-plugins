// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.xcode

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.execution.process.ProcessOutput
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.application.PathManager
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
import java.nio.file.Files
import java.nio.file.Path
import java.util.function.Function
import javax.swing.JComponent

/** Banner on a .swift file in a folder with only an Xcode project, offering to write compile_commands.json. */
class XcodeBuildServerNotificationProvider : EditorNotificationProvider, DumbAware {
  override fun collectNotificationData(project: Project, file: VirtualFile): Function<in FileEditor, out JComponent?>? {
    if (!SystemInfo.isMac || file.extension != "swift") return null
    val root = project.guessProjectDir() ?: return null
    val setup = XcodeBuildServer.setupNeeded(file, root) ?: return null
    return Function { editor ->
      EditorNotificationPanel(editor, EditorNotificationPanel.Status.Info).apply {
        when {
          setup.refresh -> {
            text(SwiftBundle.message("xcodeBuildServer.banner.stale"))
            createActionLabel(SwiftBundle.message("xcodeBuildServer.refresh")) { XcodeBuildServerSetup.start(project, setup) }
          }
          setup.generate -> {
            text(SwiftBundle.message("xcodeBuildServer.banner.xcodegen"))
            createActionLabel(SwiftBundle.message("xcodeBuildServer.setUp")) { XcodeBuildServerSetup.start(project, setup) }
          }
          else -> {
            text(SwiftBundle.message("xcodeBuildServer.banner"))
            createActionLabel(SwiftBundle.message("xcodeBuildServer.setUp")) { XcodeBuildServerSetup.start(project, setup) }
          }
        }
      }
    }
  }
}

/**
 * Runs only on the user's click: generates the .xcodeproj with xcodegen when only project.yml exists, lists the schemes,
 * asks for one, builds it, writes compile_commands.json from the build log and restarts sourcekit-lsp.
 */
internal object XcodeBuildServerSetup {
  private val title get() = SwiftBundle.message("xcodeBuildServer.setUp")

  // Tried first because most Xcode projects without Package.swift are iOS apps; a macOS-only scheme rejects it
  private const val SIMULATOR = "generic/platform=iOS Simulator"
  private const val BUILD_TIMEOUT_MS = 60 * 60 * 1000

  fun start(project: Project, setup: XcodeBuildServer.Setup) {
    val folder = setup.folder
    background(project) {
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
        background(project) { indicator -> build(project, folder, container, scheme, indicator) }
      }
    }
  }

  private fun build(project: Project, folder: VirtualFile, container: String, scheme: String, indicator: ProgressIndicator) {
    val dir = folder.toNioPath()
    val derivedData = PathManager.getSystemDir().resolve("swift-code-insight").resolve(Integer.toHexString(dir.toString().hashCode()))
    indicator.text = SwiftBundle.message("xcodeBuildServer.building", scheme)
    var output = run(XcodeBuildServer.buildCommand(dir, container, scheme, SIMULATOR, derivedData), indicator) ?: return
    var entries = CompileCommands.parse(output.stdout, ::readFileList)
    if (entries.isEmpty() && output.exitCode != 0) {
      output = run(XcodeBuildServer.buildCommand(dir, container, scheme, null, derivedData), indicator) ?: return
      entries = CompileCommands.parse(output.stdout, ::readFileList)
    }
    val target = dir.resolve(CompileCommands.FILE)
    val existing = runCatching { Files.readString(target) }.getOrNull()
    if (entries.isEmpty() && existing == null) {
      // A build that fails before compiling anything prints no command; its last lines say why
      val tail = (output.stdout + output.stderr).lines().takeLast(20).joinToString("\n").trim()
      return onEdt { Messages.showErrorDialog(project, SwiftBundle.message("xcodeBuildServer.noCommands", tail), title) }
    }
    Files.writeString(target, CompileCommands.toJson(CompileCommands.merge(existing, entries)))
    VfsUtil.markDirtyAndRefresh(false, false, true, folder)
    EditorNotifications.getInstance(project).updateAllNotifications()
    // sourcekit-lsp reads compile_commands.json when it opens a workspace, so the running server has to start again
    LanguageServerManager.getInstance(project).stop(SourceKitLspFactory.ID)
    LanguageServerManager.getInstance(project).start(SourceKitLspFactory.ID)
  }

  /** Null when the user cancelled; the process is killed then. */
  private fun run(command: GeneralCommandLine, indicator: ProgressIndicator): ProcessOutput? {
    val output = CapturingProcessHandler(command).runProcessWithProgressIndicator(indicator, BUILD_TIMEOUT_MS)
    return output.takeUnless { it.isCancelled }
  }

  private fun readFileList(path: Path): List<String>? =
    runCatching { Files.readAllLines(path).map { it.trim() }.filter { it.isNotEmpty() } }.getOrNull()

  private fun background(project: Project, work: (ProgressIndicator) -> Unit) {
    object : Task.Backgroundable(project, SwiftBundle.message("xcodeBuildServer.progress"), true) {
      override fun run(indicator: ProgressIndicator) = work(indicator)
    }.queue()
  }

  private fun onEdt(work: () -> Unit) = ApplicationManager.getApplication().invokeLater(work)
}
