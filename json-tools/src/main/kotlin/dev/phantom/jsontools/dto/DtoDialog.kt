// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.jsontools.dto

import com.google.gson.JsonParseException
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import dev.phantom.jsontools.JsonToolsBundle
import javax.swing.JComponent

/** Asks for a JSON sample and a class name; [fixedLanguage] hides the language choice when the target file decides it. */
class DtoDialog(project: Project, json: String, private val fixedLanguage: DtoLanguage?) : DialogWrapper(project) {
  private val nameField = JBTextField()
  private val languageBox = ComboBox(DtoLanguage.entries.toTypedArray()).apply {
    renderer = SimpleListCellRenderer.create("") { JsonToolsBundle.message("dto.language.${it.name.lowercase()}") }
  }
  private val jsonArea = JBTextArea(json, 16, 60)

  val className: String get() = nameField.text.trim()
  val language: DtoLanguage get() = fixedLanguage ?: languageBox.item
  val json: String get() = jsonArea.text

  init {
    title = JsonToolsBundle.message("dto.dialog.title")
    init()
  }

  override fun createCenterPanel(): JComponent = FormBuilder.createFormBuilder()
    .addLabeledComponent(JsonToolsBundle.message("dto.dialog.name"), nameField)
    .apply { if (fixedLanguage == null) addLabeledComponent(JsonToolsBundle.message("dto.dialog.language"), languageBox) }
    .addLabeledComponentFillVertically(JsonToolsBundle.message("dto.dialog.json"), JBScrollPane(jsonArea))
    .panel

  override fun getPreferredFocusedComponent(): JComponent = nameField

  override fun doValidate(): ValidationInfo? {
    if (!StringUtil.isJavaIdentifier(className)) return ValidationInfo(JsonToolsBundle.message("dto.error.name"), nameField)
    return try {
      DtoGenerator.generate(json, className, language)
      null
    } catch (e: JsonParseException) {
      ValidationInfo(JsonToolsBundle.message("dto.error.json", e.cause?.message ?: e.message.orEmpty()), jsonArea)
    } catch (_: IllegalArgumentException) {
      ValidationInfo(JsonToolsBundle.message("dto.error.root"), jsonArea)
    }
  }
}
