// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.iconpack

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service

class IconPackState : BaseState() {
  var style by enum(IconStyle.MATERIAL)
  var restyleToolWindows by property(true)
}

/** The chosen [IconStyle], for the whole IDE. */
@Service(Service.Level.APP)
@State(name = "PhantomIconPack", storages = [Storage("phantom-icon-pack.xml")])
class IconPackSettings : SimplePersistentStateComponent<IconPackState>(IconPackState()) {
  var style: IconStyle
    get() = state.style
    set(value) {
      state.style = value
    }

  var restyleToolWindows: Boolean
    get() = state.restyleToolWindows
    set(value) {
      state.restyleToolWindows = value
    }

  companion object {
    fun getInstance(): IconPackSettings = service()
  }
}
