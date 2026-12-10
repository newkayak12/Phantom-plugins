// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.panel

/** Settings | Tools | Datadog: the site, the API key and the application key. */
class DatadogConfigurable : BoundConfigurable(DatadogBundle.message("settings.title")) {
  private val settings get() = DatadogSettings.getInstance()
  private val apiKeyField = JBPasswordField()
  private val appKeyField = JBPasswordField()

  override fun createPanel(): DialogPanel {
    val state = settings.state
    return panel {
      row(DatadogBundle.message("settings.site")) {
        comboBox(DatadogSites.ALL).bindItem({ settings.site }, { state.site = it ?: DatadogSites.ALL.first() })
          .comment(DatadogBundle.message("settings.site.help"))
      }
      // never filled from the password store: an empty field keeps the stored key
      keyRow("settings.api.key", "settings.api.key.help", apiKeyField) { settings.setApiKey(it) }
      keyRow("settings.app.key", "settings.app.key.help", appKeyField) { settings.setAppKey(it) }
      row {
        button(DatadogBundle.message("settings.test")) { test() }
        comment(DatadogBundle.message("settings.test.help"))
      }
    }
  }

  private fun com.intellij.ui.dsl.builder.Panel.keyRow(label: String, help: String, field: JBPasswordField, save: (String) -> Unit) {
    row(DatadogBundle.message(label)) {
      cell(field).align(AlignX.FILL).comment(DatadogBundle.message(help))
        .onIsModified { field.password.isNotEmpty() }
        .onApply {
          if (field.password.isNotEmpty()) {
            save(String(field.password))
            field.text = ""
            settings.state.keysSaved = true
          }
        }
        .onReset { field.text = "" }
    }
  }

  /** Asks Datadog whether the saved API key is valid for the site; typed keys count only after Apply. */
  private fun test() {
    val answer = ProgressManager.getInstance().runProcessWithProgressSynchronously<Result<Boolean>, RuntimeException>(
      { runCatching { settings.client().validate() } },
      DatadogBundle.message("settings.test"), true, null,
    )
    answer.fold(
      { valid ->
        if (valid) Messages.showInfoMessage(DatadogBundle.message("settings.test.ok", settings.site), DatadogBundle.message("settings.title"))
        else Messages.showErrorDialog(DatadogBundle.message("error.401"), DatadogBundle.message("settings.title"))
      },
      { Messages.showErrorDialog(it.message ?: it.toString(), DatadogBundle.message("settings.title")) },
    )
  }
}
