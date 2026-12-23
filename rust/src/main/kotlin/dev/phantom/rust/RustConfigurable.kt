// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel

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
}
