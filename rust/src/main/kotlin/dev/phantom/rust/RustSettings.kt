// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

class RustSettingsState : BaseState() {
  /** The directory holding cargo and rust-analyzer; blank means ~/.cargo/bin, then the PATH. */
  var toolchainPath by string()
}

@State(name = "PhantomRust", storages = [Storage("phantom-rust.xml")])
class RustSettings : SimplePersistentStateComponent<RustSettingsState>(RustSettingsState()) {
  companion object {
    fun getInstance(): RustSettings = ApplicationManager.getApplication().getService(RustSettings::class.java)
  }
}
