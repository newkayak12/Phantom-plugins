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
import com.intellij.ui.ColorPanel
import com.intellij.ui.ColorUtil
import com.intellij.ui.dsl.builder.MutableProperty
import com.intellij.ui.dsl.builder.bind
import com.intellij.ui.dsl.builder.bindIntText
import com.intellij.ui.dsl.builder.bindIntValue
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.columns
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.COLUMNS_MEDIUM
import org.jetbrains.annotations.Nls
import org.jetbrains.annotations.NonNls
import org.jetbrains.annotations.PropertyKey
import java.awt.Color

enum class RenderStyle { CODE, BLOCKS }

enum class ClickAction { CENTER, PROPORTIONAL }

class MinimapState : BaseState() {
  var enabled by property(true)
  var width by property(DEFAULT_WIDTH)
  var maxLines by property(DEFAULT_MAX_LINES)
  var left by property(false)
  var pixelsPerLine by property(DEFAULT_PIXELS_PER_LINE)
  var pixelsPerColumn by property(1)
  var renderStyle by enum(RenderStyle.CODE)

  /** "#RRGGBB", or empty for the color scheme's text color. */
  var viewportColor by string("")
  var viewportOpacity by property(DEFAULT_VIEWPORT_OPACITY)
  var viewportOnHover by property(false)
  var markErrors by property(true)
  var markWarnings by property(true)
  var markSearchResults by property(true)
  var markVcsChanges by property(true)
  var markBookmarks by property(true)
  var clickAction by enum(ClickAction.CENTER)
  var dragToScroll by property(true)

  /** The minimap hides while the editor is narrower than this; 0 never hides it. */
  var minEditorWidth by property(0)

  /** Extensions without the dot, separated by commas or spaces. */
  var disabledExtensions by string("")

  /** File type names the Toggle Minimap action turned the minimap off for. */
  var hiddenFileTypes by list<String>()
}

const val DEFAULT_WIDTH = 110
const val DEFAULT_MAX_LINES = 20_000
const val DEFAULT_PIXELS_PER_LINE = 2
const val DEFAULT_VIEWPORT_OPACITY = 19
const val MAX_SCALE = 3

@Service
@State(name = "PhantomMinimap", storages = [Storage("phantom-minimap.xml")])
class MinimapSettings : SimplePersistentStateComponent<MinimapState>(MinimapState()) {
  /** Remembers the Toggle Minimap choice for every file of [fileType]. */
  fun setHidden(fileType: String, hidden: Boolean) {
    val list = state.hiddenFileTypes
    if (hidden == fileType in list) return
    if (hidden) list += fileType else list -= fileType
    state.intIncrementModificationCount()
  }

  companion object {
    fun getInstance(): MinimapSettings = ApplicationManager.getApplication().getService(MinimapSettings::class.java)
  }
}

/** Decisions about where a minimap is shown, kept free of editors so they can be tested directly. */
object MinimapRules {
  fun parseList(text: String?): List<String> =
    text.orEmpty().split(',', ';', ' ', '\t', '\n').map { it.trim().removePrefix(".").lowercase() }.filter { it.isNotEmpty() }

  fun allowedFor(state: MinimapState, extension: String?, fileType: String?): Boolean {
    if (extension != null && extension.lowercase() in parseList(state.disabledExtensions)) return false
    return fileType == null || fileType !in state.hiddenFileTypes
  }

  fun fitsEditor(editorWidth: Int, minEditorWidth: Int): Boolean = minEditorWidth <= 0 || editorWidth >= minEditorWidth

  fun viewportColor(state: MinimapState, textColor: Color): Color {
    val base = state.viewportColor?.takeIf { it.isNotBlank() }?.let { runCatching { ColorUtil.fromHex(it) }.getOrNull() } ?: textColor
    val alpha = (state.viewportOpacity.coerceIn(0, 100) * 255 + 50) / 100
    return Color(base.red, base.green, base.blue, alpha)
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
      row(MinimapBundle.message("settings.minEditorWidth")) { intTextField(0..Int.MAX_VALUE).bindIntText(state::minEditorWidth) }
      row { checkBox(MinimapBundle.message("settings.left")).bindSelected(state::left) }

      group(MinimapBundle.message("settings.group.drawing")) {
        row(MinimapBundle.message("settings.pixelsPerLine")) {
          spinner(1..MAX_SCALE).bindIntValue(state::pixelsPerLine)
          label(MinimapBundle.message("settings.pixelsPerColumn"))
          spinner(1..MAX_SCALE).bindIntValue(state::pixelsPerColumn)
        }
        buttonsGroup(MinimapBundle.message("settings.style")) {
          row {
            radioButton(MinimapBundle.message("settings.style.code"), RenderStyle.CODE)
            radioButton(MinimapBundle.message("settings.style.blocks"), RenderStyle.BLOCKS)
          }
        }.bind(state::renderStyle)
      }

      group(MinimapBundle.message("settings.group.viewport")) {
        row(MinimapBundle.message("settings.viewportColor")) {
          val colorPanel = ColorPanel()
          cell(colorPanel).bind(
            { it.selectedColor },
            { panel, color -> panel.selectedColor = color },
            MutableProperty(
              { state.viewportColor?.takeIf { it.isNotBlank() }?.let { runCatching { ColorUtil.fromHex(it) }.getOrNull() } },
              { state.viewportColor = it?.let { color -> "#" + ColorUtil.toHex(color) } ?: "" },
            ),
          ).comment(MinimapBundle.message("settings.viewportColor.comment"))
          // ColorPanel has no way to clear a chosen color, so going back to the scheme's text color needs its own link.
          link(MinimapBundle.message("settings.viewportColor.reset")) { colorPanel.selectedColor = null }
        }
        row(MinimapBundle.message("settings.viewportOpacity")) { spinner(0..100).bindIntValue(state::viewportOpacity) }
        row { checkBox(MinimapBundle.message("settings.viewportOnHover")).bindSelected(state::viewportOnHover) }
      }

      group(MinimapBundle.message("settings.group.markers")) {
        row {
          checkBox(MinimapBundle.message("settings.markErrors")).bindSelected(state::markErrors)
          checkBox(MinimapBundle.message("settings.markWarnings")).bindSelected(state::markWarnings)
          checkBox(MinimapBundle.message("settings.markSearchResults")).bindSelected(state::markSearchResults)
        }
        row {
          checkBox(MinimapBundle.message("settings.markVcsChanges")).bindSelected(state::markVcsChanges)
          checkBox(MinimapBundle.message("settings.markBookmarks")).bindSelected(state::markBookmarks)
        }
      }

      group(MinimapBundle.message("settings.group.mouse")) {
        buttonsGroup {
          row { radioButton(MinimapBundle.message("settings.click.center"), ClickAction.CENTER) }
          row { radioButton(MinimapBundle.message("settings.click.proportional"), ClickAction.PROPORTIONAL) }
        }.bind(state::clickAction)
        row { checkBox(MinimapBundle.message("settings.dragToScroll")).bindSelected(state::dragToScroll) }
      }

      group(MinimapBundle.message("settings.group.files")) {
        row(MinimapBundle.message("settings.disabledExtensions")) {
          textField().columns(COLUMNS_MEDIUM)
            .bindText({ state.disabledExtensions.orEmpty() }, { state.disabledExtensions = it.trim() })
            .comment(MinimapBundle.message("settings.disabledExtensions.comment"))
        }
        row(MinimapBundle.message("settings.hiddenFileTypes")) {
          textField().columns(COLUMNS_MEDIUM)
            .bindText({ state.hiddenFileTypes.joinToString(", ") }, { text ->
              state.hiddenFileTypes.clear()
              state.hiddenFileTypes += text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
              state.intIncrementModificationCount()
            })
            .comment(MinimapBundle.message("settings.hiddenFileTypes.comment"))
        }
      }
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
