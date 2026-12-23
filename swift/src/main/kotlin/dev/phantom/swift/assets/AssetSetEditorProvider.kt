// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.assets

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.ColorIcon
import com.intellij.util.ui.JBUI
import dev.phantom.swift.SwiftBundle
import java.awt.FlowLayout
import java.awt.Image
import java.beans.PropertyChangeListener
import javax.imageio.ImageIO
import javax.swing.Icon
import javax.swing.ImageIcon
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingConstants

/** A Preview tab for the Contents.json of an asset catalog set; the text editor stays as the second tab. */
class AssetSetEditorProvider : FileEditorProvider, DumbAware {
  override fun accept(project: Project, file: VirtualFile): Boolean =
    file.name == "Contents.json" && file.parent?.let { AssetSets.isSetFolder(it.name) } == true

  override fun createEditor(project: Project, file: VirtualFile): FileEditor = AssetSetEditor(file)

  override fun getEditorTypeId(): String = "swift-asset-set-preview"

  override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.PLACE_BEFORE_DEFAULT_EDITOR
}

private class AssetSetEditor(private val file: VirtualFile) : UserDataHolderBase(), FileEditor {
  private val panel = JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(12), JBUI.scale(12)))
  private val component = JBScrollPane(panel)

  init {
    // The preview is read once when the tab opens; the text tab shows edits.
    val set = AssetSets.parse(runCatching { VfsUtilCore.loadText(file) }.getOrDefault(""))
    for (image in set.images) panel.add(tile(image.label, image.filename?.let { icon(file.parent, it) }, image.filename ?: SwiftBundle.message("assets.empty")))
    for (color in set.colors) panel.add(tile(color.label, ColorIcon(JBUI.scale(PREVIEW_SIZE), color.color, true), null))
    if (set.images.isEmpty() && set.colors.isEmpty()) panel.add(JBLabel(SwiftBundle.message("assets.nothing")))
  }

  override fun getComponent(): JComponent = component

  override fun getPreferredFocusedComponent(): JComponent = component

  override fun getName(): String = SwiftBundle.message("assets.preview")

  override fun setState(state: FileEditorState) = Unit

  override fun isModified(): Boolean = false

  override fun isValid(): Boolean = file.isValid

  override fun getFile(): VirtualFile = file

  override fun addPropertyChangeListener(listener: PropertyChangeListener) = Unit

  override fun removePropertyChangeListener(listener: PropertyChangeListener) = Unit

  override fun dispose() = Unit
}

private const val PREVIEW_SIZE = 96

private fun icon(dir: VirtualFile?, name: String): ImageIcon? {
  val image = dir?.findChild(name)?.let { child -> runCatching { child.inputStream.use(ImageIO::read) }.getOrNull() } ?: return null
  val scale = JBUI.scale(PREVIEW_SIZE).toDouble() / maxOf(image.width, image.height)
  if (scale >= 1) return ImageIcon(image)
  return ImageIcon(image.getScaledInstance((image.width * scale).toInt().coerceAtLeast(1), (image.height * scale).toInt().coerceAtLeast(1), Image.SCALE_SMOOTH))
}

// A PDF or SVG asset, which ImageIO cannot read, shows its file name instead of a picture.
private fun tile(label: String, icon: Icon?, fallback: String?): JComponent =
  JBLabel(if (icon == null) "<html><center>$fallback<br>$label</center></html>" else label, icon, SwingConstants.CENTER).apply {
    verticalTextPosition = SwingConstants.BOTTOM
    horizontalTextPosition = SwingConstants.CENTER
  }
