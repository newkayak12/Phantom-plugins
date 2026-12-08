// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.selected

/** Settings | Tools | Atlassian: the site, the account, the API token and what agents may do. */
class AtlassianConfigurable : BoundConfigurable(AtlassianBundle.message("settings.title")) {
  private val settings get() = AtlassianSettings.getInstance()
  private val tokenField = JBPasswordField()

  override fun createPanel(): DialogPanel {
    val state = settings.state
    return panel {
      row(AtlassianBundle.message("settings.site")) {
        textField().bindText({ state.site.orEmpty() }, { state.site = it.trim() }).align(AlignX.FILL)
          .comment(AtlassianBundle.message("settings.site.help"))
          .validationOnInput { if (it.text.isNotBlank() && HttpAtlassianTransport.siteUrl(it.text) == null) error(AtlassianBundle.message("error.site")) else null }
      }
      row(AtlassianBundle.message("settings.email")) {
        textField().bindText({ state.email.orEmpty() }, { state.email = it.trim() }).align(AlignX.FILL)
      }
      row(AtlassianBundle.message("settings.token")) {
        // never filled from the password store: an empty field keeps the stored token
        cell(tokenField).align(AlignX.FILL).comment(AtlassianBundle.message("settings.token.help"))
          .onIsModified { tokenField.password.isNotEmpty() }
          .onApply { if (tokenField.password.isNotEmpty()) settings.setToken(String(tokenField.password)).also { tokenField.text = "" } }
          .onReset { tokenField.text = "" }
      }
      row {
        button(AtlassianBundle.message("settings.test")) { test() }
        comment(AtlassianBundle.message("settings.test.help"))
      }
      group(AtlassianBundle.message("settings.agents")) {
        lateinit var tools: com.intellij.ui.dsl.builder.Cell<javax.swing.JCheckBox>
        row {
          tools = checkBox(AtlassianBundle.message("settings.agent.tools")).bindSelected(state::agentTools)
            .comment(AtlassianBundle.message("settings.agent.tools.help"))
        }
        row {
          checkBox(AtlassianBundle.message("settings.agent.writes")).bindSelected(state::agentWrites)
            .comment(AtlassianBundle.message("settings.agent.writes.help"))
        }.enabledIf(tools.selected)
      }
    }
  }

  /** Asks the site who the saved account is; what is typed here counts only after Apply. */
  private fun test() {
    val answer = ProgressManager.getInstance().runProcessWithProgressSynchronously<Result<String>, RuntimeException>(
      { runCatching { AtlassianResponses.parse(settings.transport().send("GET", "/rest/api/3/myself", null)).string("displayName").orEmpty() } },
      AtlassianBundle.message("settings.test"), true, null,
    )
    answer.fold(
      { Messages.showInfoMessage(AtlassianBundle.message("settings.test.ok", it), AtlassianBundle.message("settings.title")) },
      { Messages.showErrorDialog(it.message ?: it.toString(), AtlassianBundle.message("settings.title")) },
    )
  }
}
