// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.project.Project
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import java.nio.file.Path

class AndroidSettingsState : BaseState() {
  var sdkPath by string()
}

@Service(Service.Level.APP)
@State(name = "PhantomAndroid", storages = [Storage("phantom-android.xml")])
class AndroidSettings : SimplePersistentStateComponent<AndroidSettingsState>(AndroidSettingsState()) {
  companion object {
    fun getInstance(): AndroidSettings = service()

    /** The SDK for this project, or null when none is configured or installed. */
    fun sdk(project: Project?): Path? = AndroidSdk.resolve(
      getInstance().state.sdkPath,
      System::getenv,
      project?.basePath?.let(Path::of),
      System.getProperty("user.home")?.let(Path::of),
    )
  }
}

class AndroidSettingsConfigurable : BoundConfigurable(AndroidBundle.message("settings.title")) {
  override fun createPanel() = panel {
    val state = AndroidSettings.getInstance().state
    row(AndroidBundle.message("settings.sdk")) {
      val path = textFieldWithBrowseButton(FileChooserDescriptorFactory.createSingleFolderDescriptor())
        .bindText({ state.sdkPath.orEmpty() }, { state.sdkPath = it.trim().ifEmpty { null } })
        .comment(AndroidBundle.message("settings.sdk.comment"))
      button(AndroidBundle.message("sdk.install.action")) {
        AndroidSdkInstaller.start(null, path.component.text)
      }
    }
  }
}
