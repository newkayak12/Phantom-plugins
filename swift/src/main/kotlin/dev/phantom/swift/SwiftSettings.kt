// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

class SwiftSettingsState : BaseState() {
  /** A toolchain's bin directory; blank means xcrun, then the PATH. */
  var toolchainPath by string()
}

@State(name = "PhantomSwift", storages = [Storage("phantom-swift.xml")])
class SwiftSettings : SimplePersistentStateComponent<SwiftSettingsState>(SwiftSettingsState()) {
  companion object {
    fun getInstance(): SwiftSettings = ApplicationManager.getApplication().getService(SwiftSettings::class.java)
  }
}
