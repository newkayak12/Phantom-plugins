// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.minimap

import com.intellij.DynamicBundle
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.dsl.builder.bindIntText
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.panel
import org.jetbrains.annotations.Nls
import org.jetbrains.annotations.NonNls
import org.jetbrains.annotations.PropertyKey

class MinimapState : BaseState() {
  var enabled by property(true)
  var width by property(DEFAULT_WIDTH)
  var maxLines by property(DEFAULT_MAX_LINES)
  var left by property(false)
}

const val DEFAULT_WIDTH = 110
const val DEFAULT_MAX_LINES = 20_000

@Service
@State(name = "PhantomMinimap", storages = [Storage("phantom-minimap.xml")])
class MinimapSettings : SimplePersistentStateComponent<MinimapState>(MinimapState()) {
  companion object {
    fun getInstance(): MinimapSettings = ApplicationManager.getApplication().getService(MinimapSettings::class.java)
  }
}

/** Editor | Phantom Minimap. */
class MinimapConfigurable : BoundConfigurable(MinimapBundle.message("settings.title")) {
  override fun createPanel(): DialogPanel {
    val state = MinimapSettings.getInstance().state
    return panel {
      row { checkBox(MinimapBundle.message("settings.enabled")).bindSelected(state::enabled) }
      row(MinimapBundle.message("settings.width")) { intTextField(MIN_WIDTH..MAX_WIDTH).bindIntText(state::width) }
      row(MinimapBundle.message("settings.maxLines")) { intTextField(1..Int.MAX_VALUE).bindIntText(state::maxLines) }
      row { checkBox(MinimapBundle.message("settings.left")).bindSelected(state::left) }
    }
  }

  override fun apply() {
    super.apply()
    MinimapEditorListener.reinstallAll()
  }
}

const val MIN_WIDTH = 30
const val MAX_WIDTH = 400

@NonNls
private const val BUNDLE = "messages.MinimapBundle"

object MinimapBundle : DynamicBundle(BUNDLE) {
  @Nls
  fun message(@PropertyKey(resourceBundle = BUNDLE) key: String, vararg params: Any): String = getMessage(key, *params)
}
