// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import com.redhat.devtools.lsp4ij.LanguageServerManager

class RustConfigurable : BoundConfigurable(RustBundle.message("settings.title")) {
  override fun createPanel(): DialogPanel {
    val state = RustSettings.getInstance().state
    return panel {
      row(RustBundle.message("settings.toolchain")) {
        textFieldWithBrowseButton(FileChooserDescriptorFactory.createSingleFolderDescriptor())
          .bindText({ state.toolchainPath.orEmpty() }, { state.toolchainPath = it.trim().ifEmpty { null } })
          .align(AlignX.FILL)
          .comment(RustBundle.message("settings.toolchain.comment"))
      }
    }
  }

  // A running rust-analyzer, or one that failed to start, would otherwise keep the old directory until the project reopens
  override fun apply() {
    val before = RustSettings.getInstance().state.toolchainPath
    super.apply()
    if (RustSettings.getInstance().state.toolchainPath == before) return
    ApplicationManager.getApplication().executeOnPooledThread {
      // Restarts it where it ran and starts it where a .rs file is open; other projects are left alone
      ProjectManager.getInstance().openProjects.filterNot { it.isDisposed }.forEach { LanguageServerManager.getInstance(it).start(RustAnalyzerFactory.ID) }
    }
  }
}
