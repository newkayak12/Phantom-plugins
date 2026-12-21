// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path

/** Shown only in Android projects; the check reads a few build files on a background thread. */
class AndroidToolWindowFactory : ToolWindowFactory, DumbAware {
  override suspend fun isApplicableAsync(project: Project): Boolean {
    val base = project.basePath ?: return false
    return withContext(Dispatchers.IO) { AndroidProjects.isAndroidProject(Path.of(base)) }
  }

  override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
    val factory = toolWindow.contentManager.factory
    val devices = DevicesPanel(project)
    toolWindow.contentManager.addContent(factory.createContent(devices.component, AndroidBundle.message("tab.devices"), false))
    val logcat = LogcatPanel(project, devices::selectedDevice)
    Disposer.register(toolWindow.disposable, logcat)
    toolWindow.contentManager.addContent(factory.createContent(logcat.component, AndroidBundle.message("tab.logcat"), false))
  }
}
