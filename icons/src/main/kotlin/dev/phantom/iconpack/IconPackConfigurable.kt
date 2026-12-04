// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.iconpack

import com.intellij.ide.projectView.ProjectView
import com.intellij.ide.ui.UISettings
import com.intellij.openapi.fileEditor.ex.FileEditorManagerEx
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.vcs.FileStatusManager
import com.intellij.ui.IconDeferrer
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.listCellRenderer.textListCellRenderer

/** Settings | Appearance & Behavior | Phantom Icon Pack: the icon style, applied without a restart. */
internal class IconPackConfigurable : BoundConfigurable(IconsPluginBundle.message("settings.title")) {
  private val settings = IconPackSettings.getInstance()

  override fun createPanel() = panel {
    row(IconsPluginBundle.message("settings.style.label")) {
      comboBox(IconStyle.entries, textListCellRenderer { it?.let { style -> IconsPluginBundle.message(style.messageKey) } })
        .bindItem({ settings.style }, { settings.style = it ?: IconStyle.MATERIAL })
    }
    row {
      checkBox(IconsPluginBundle.message("settings.toolWindows")).bindSelected(settings::restyleToolWindows)
    }
  }

  override fun apply() {
    val before = settings.style
    val toolWindowsBefore = settings.restyleToolWindows
    super.apply()
    if (settings.style != before) refreshIcons()
    if (settings.style != before || settings.restyleToolWindows != toolWindowsBefore) ToolWindowIconPatcher.refresh()
  }
}

/**
 * The Project view, editor tabs and other trees keep the icons they computed; ask each open project to compute them
 * again so the new style shows at once.
 */
internal fun refreshIcons() {
  IconDeferrer.getInstance().clearCache()
  for (project in ProjectManager.getInstance().openProjects) {
    if (project.isDisposed) continue
    ProjectView.getInstance(project).refresh()
    FileEditorManagerEx.getInstanceEx(project).refreshIcons()
    FileStatusManager.getInstance(project).fileStatusesChanged()
  }
  // The navigation bar keeps its items until something it listens to changes; UISettingsListener rebuilds it.
  UISettings.getInstance().fireUISettingsChanged()
}
