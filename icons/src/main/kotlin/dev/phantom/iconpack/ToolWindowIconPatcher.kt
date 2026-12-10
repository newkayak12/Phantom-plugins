// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.iconpack

import com.intellij.ide.AppLifecycleListener
import com.intellij.ide.plugins.DynamicPluginListener
import com.intellij.ide.plugins.IdeaPluginDescriptor
import com.intellij.ide.ui.LafManager
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.IconLoader
import com.intellij.openapi.util.IconPathPatcher

/**
 * Replaces the tool window stripe icons (Project, Commit, Terminal, Gradle, ...) with the chosen style's drawing.
 * IconLoader asks every installed patcher for each icon path it loads and then looks for the size and `_dark`
 * variants next to the patched path, so one entry per tool window covers its 16 px, 20 px and dark icons.
 */
internal object ToolWindowIconPatcher : IconPathPatcher() {
  private const val PLUGIN_ID = "dev.phantom.iconpack"

  /** Platform icon path (with a leading slash, as IconTransform passes it) to our icon name; generated with the icons. */
  internal val iconNames: Map<String, String> by lazy {
    ToolWindowIconPatcher::class.java.getResourceAsStream("/icons/toolwindows/mapping.txt")!!.bufferedReader().useLines { lines ->
      lines.filter { it.isNotBlank() && !it.startsWith('#') }.associate { line -> line.substringBefore(' ') to line.substringAfter(' ') }
    }
  }

  private var installed = false

  override fun patchPath(path: String, classLoader: ClassLoader?): String? = patchedPath(path, IconPackSettings.getInstance().state)

  internal fun patchedPath(path: String, state: IconPackState): String? {
    if (!state.restyleToolWindows) return null
    val name = iconNames[path] ?: return null
    return "/icons/toolwindows/${state.style.directory}/$name.svg"
  }

  override fun getContextClassLoader(path: String, originalClassLoader: ClassLoader?): ClassLoader? =
    ToolWindowIconPatcher::class.java.classLoader

  /** Whether the patcher is installed in IconLoader now. */
  internal val isInstalled: Boolean
    @Synchronized get() = installed

  /**
   * Installs the patcher while the tool window checkbox is on and removes it while it is off: IconLoader asks every
   * installed patcher about every icon it loads, so an idle one still costs a map lookup per icon.
   */
  fun sync() {
    if (IconPackSettings.getInstance().restyleToolWindows) install() else uninstall()
  }

  @Synchronized
  fun install() {
    if (installed) return
    IconLoader.installPathPatcher(this)
    installed = true
  }

  @Synchronized
  fun uninstall() {
    if (!installed) return
    IconLoader.removePathPatcher(this)
    installed = false
  }

  /** Loads the stripe icons again after the style or the checkbox changed; the patcher reads the settings on each load. */
  fun refresh() {
    IconLoader.clearCache()
    ApplicationManager.getApplication().invokeLater { LafManager.getInstance().updateUI() }
  }

  /**
   * Installs the patcher with the first frame, before the stripes load their icons, and when the plugin is enabled
   * without a restart; removes it before the plugin unloads so the platform icons come back.
   */
  internal class Installer : AppLifecycleListener, DynamicPluginListener {
    override fun appFrameCreated(commandLineArgs: List<String>) = sync()

    override fun pluginLoaded(pluginDescriptor: IdeaPluginDescriptor) {
      if (pluginDescriptor.pluginId.idString != PLUGIN_ID) return
      sync()
      refresh()
    }

    override fun beforePluginUnload(pluginDescriptor: IdeaPluginDescriptor, isUpdate: Boolean) {
      if (pluginDescriptor.pluginId.idString != PLUGIN_ID) return
      uninstall()
      IconLoader.clearCache()
    }
  }
}
