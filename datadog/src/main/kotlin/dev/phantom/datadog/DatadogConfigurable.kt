// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.components.JBRadioButton
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.Cell
import com.intellij.ui.dsl.builder.bind
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.selected
import com.intellij.ui.layout.not

/** Settings | Tools | Datadog: the site and either the API key and application key or a personal access token. */
class DatadogConfigurable : BoundConfigurable(DatadogBundle.message("settings.title")) {
  private val settings get() = DatadogSettings.getInstance()
  private val apiKeyField = JBPasswordField()
  private val appKeyField = JBPasswordField()
  private val tokenField = JBPasswordField()

  override fun createPanel(): DialogPanel {
    val state = settings.state
    lateinit var tokenMode: Cell<JBRadioButton>
    return panel {
      row(DatadogBundle.message("settings.site")) {
        comboBox(DatadogSites.ALL).bindItem({ settings.site }, { state.site = it ?: DatadogSites.ALL.first() })
          .comment(DatadogBundle.message("settings.site.help"))
      }
      buttonsGroup(DatadogBundle.message("settings.auth")) {
        row {
          radioButton(DatadogBundle.message("settings.auth.keys"), DatadogAuth.KEYS)
          tokenMode = radioButton(DatadogBundle.message("settings.auth.token"), DatadogAuth.TOKEN)
        }
      }.bind({ settings.auth }, { state.authMode = it.name })
      // never filled from the password store: an empty field keeps the stored secret
      keyRow("settings.api.key", "settings.api.key.help", apiKeyField, { settings.setApiKey(it) }) { state.keysSaved = true }
        .visibleIf(tokenMode.selected.not())
      keyRow("settings.app.key", "settings.app.key.help", appKeyField, { settings.setAppKey(it) }) { state.keysSaved = true }
        .visibleIf(tokenMode.selected.not())
      keyRow("settings.token", "settings.token.help", tokenField, { settings.setToken(it) }) { state.tokenSaved = true }
        .visibleIf(tokenMode.selected)
      row {
        button(DatadogBundle.message("settings.test")) { test() }
        comment(DatadogBundle.message("settings.test.help"))
      }
    }
  }

  private fun com.intellij.ui.dsl.builder.Panel.keyRow(
    label: String,
    help: String,
    field: JBPasswordField,
    save: (String) -> Unit,
    saved: () -> Unit,
  ) = row(DatadogBundle.message(label)) {
    cell(field).align(AlignX.FILL).comment(DatadogBundle.message(help))
      .onIsModified { field.password.isNotEmpty() }
      .onApply {
        if (field.password.isNotEmpty()) {
          save(String(field.password))
          field.text = ""
          saved()
        }
      }
      .onReset { field.text = "" }
  }

  /** Asks Datadog whether the saved credentials are valid for the site; typed ones count only after Apply. */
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
