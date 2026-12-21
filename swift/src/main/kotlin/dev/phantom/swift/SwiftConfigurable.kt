// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel

class SwiftConfigurable : BoundConfigurable(SwiftBundle.message("settings.title")) {
  override fun createPanel(): DialogPanel {
    val state = SwiftSettings.getInstance().state
    return panel {
      row(SwiftBundle.message("settings.toolchain")) {
        textFieldWithBrowseButton(FileChooserDescriptorFactory.createSingleFolderDescriptor())
          .bindText({ state.toolchainPath.orEmpty() }, { state.toolchainPath = it.trim().ifEmpty { null } })
          .align(AlignX.FILL)
          .comment(SwiftBundle.message("settings.toolchain.comment"))
      }
    }
  }
}
