// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.util.SystemInfo
import com.intellij.ui.EditorNotifications
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.system.CpuArch
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.JComponent

internal object AndroidSdkInstaller {
  private val installing = AtomicBoolean()

  fun start(project: Project?, configuredPath: String?, suggestedApi: String? = null, gradleRoot: Path? = null) {
    val title = AndroidBundle.message("sdk.install.title")
    val sdk = try {
      configuredPath?.trim()?.takeIf(String::isNotEmpty)?.let { Path.of(it).toAbsolutePath().normalize() }
        ?: AndroidSdk.resolve(null, System::getenv, gradleRoot, Path.of(System.getProperty("user.home")))
        ?: AndroidSdk.defaultPath(Path.of(System.getProperty("user.home")))
    }
    catch (_: IllegalArgumentException) {
      Messages.showErrorDialog(project, AndroidBundle.message("sdk.install.invalid.path"), title)
      return
    }
    val selection = Messages.showInputDialog(project, AndroidBundle.message("sdk.install.api", sdk), title, null, suggestedApi.orEmpty(), null)
      ?: return
    val api = selection.trim().toIntOrNull()
    if (api == null || api <= 0) {
      Messages.showErrorDialog(project, AndroidBundle.message("sdk.install.invalid.api"), title)
      return
    }
    val os = when {
      SystemInfo.isMac -> "macosx"
      SystemInfo.isWindows -> "windows"
      else -> "linux"
    }
    val arch = if (CpuArch.isArm64()) "aarch64" else "x64"
    object : Task.Backgroundable(project, AndroidBundle.message("sdk.install.loading"), true) {
      private lateinit var plan: AndroidSdkDownload.Plan

      override fun run(indicator: ProgressIndicator) {
        plan = AndroidSdkDownload.load(api, os, arch, indicator)
      }

      override fun onSuccess() {
        if (project?.isDisposed == true || !LicenseDialog(project, plan).showAndGet()) return
        install(project, gradleRoot, sdk, api, plan)
      }

      override fun onThrowable(error: Throwable) = showError(project, error)
    }.queue()
  }

  private fun install(project: Project?, gradleRoot: Path?, sdk: Path, api: Int, plan: AndroidSdkDownload.Plan) {
    if (!installing.compareAndSet(false, true)) {
      Messages.showInfoMessage(project, AndroidBundle.message("sdk.install.running"), AndroidBundle.message("sdk.install.title"))
      return
    }
    object : Task.Backgroundable(project, AndroidBundle.message("sdk.install.title"), true) {
      override fun run(indicator: ProgressIndicator) {
        AndroidSdkDownload.install(sdk, api, plan, indicator)
        if (gradleRoot != null && !AndroidSetup.hasSdkDir(gradleRoot)) AndroidSetup.writeSdkDir(gradleRoot, sdk)
      }

      override fun onSuccess() {
        AndroidSettings.getInstance().state.sdkPath = sdk.toString()
        if (project != null && !project.isDisposed) AndroidClasspathSync.schedule(project, gradleRoot)
        ProjectManager.getInstance().openProjects.forEach { EditorNotifications.getInstance(it).updateAllNotifications() }
        Messages.showInfoMessage(project, AndroidBundle.message("sdk.install.done", sdk), AndroidBundle.message("sdk.install.title"))
      }

      override fun onThrowable(error: Throwable) = showError(project, error)

      override fun onFinished() {
        installing.set(false)
      }
    }.queue()
  }

  private fun showError(project: Project?, error: Throwable) {
    Messages.showErrorDialog(
      project, AndroidBundle.message("sdk.install.error", error.localizedMessage.orEmpty()), AndroidBundle.message("sdk.install.title"),
    )
  }

  private class LicenseDialog(project: Project?, private val plan: AndroidSdkDownload.Plan) : DialogWrapper(project) {
    init {
      title = AndroidBundle.message("sdk.install.license")
      setOKButtonText(AndroidBundle.message("sdk.install.accept"))
      init()
    }

    override fun createCenterPanel(): JComponent = JBScrollPane(JBTextArea(plan.license, 24, 72).apply {
      isEditable = false
      lineWrap = true
      wrapStyleWord = true
      caretPosition = 0
    })
  }
}
