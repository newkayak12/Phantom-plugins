// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.Credentials
import com.intellij.credentialStore.generateServiceName
import com.intellij.ide.passwordSafe.PasswordSafe
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import org.jetbrains.annotations.TestOnly

class AtlassianState : BaseState() {
  /** The Cloud site as typed: `acme`, `acme.atlassian.net` or its https URL. */
  var site by string()
  /** The Atlassian account e-mail the API token belongs to. */
  var email by string()
  /** Agents may read issues and pages; what they read goes to their AI provider. Off by default. */
  var agentTools by property(false)
  /** Agents may also ask to change things; every change is still confirmed in the IDE. Off by default. */
  var agentWrites by property(false)
  /** The key of the space the Confluence tab shows, kept between runs. */
  var confluenceSpace by string()
  /** The project key and quick filter of the Jira tab, kept between runs. */
  var jiraProject by string()
  var jiraFilter by string()
  /** The JQL of the Jira tab, kept between runs. */
  var jql by string()
}

/**
 * The one Atlassian Cloud site of this IDE. The API token is kept in the IDE's password store, never in the settings
 * file, and is read only when a request is made (off the EDT).
 */
@Service(Service.Level.APP)
@State(name = "PhantomAtlassian", storages = [Storage("phantom-atlassian.xml")])
class AtlassianSettings : SimplePersistentStateComponent<AtlassianState>(AtlassianState()) {
  @Volatile private var replacedTransport: AtlassianTransport? = null

  val isConfigured: Boolean get() = HttpAtlassianTransport.siteUrl(state.site.orEmpty()) != null && !state.email.isNullOrBlank()

  /** The base URL for links to the browser; null until a valid site is set. */
  fun siteUrl(): String? = HttpAtlassianTransport.siteUrl(state.site.orEmpty())

  fun token(): String? = PasswordSafe.instance.getPassword(attributes())

  fun setToken(token: String?) {
    PasswordSafe.instance.set(attributes(), token?.takeIf { it.isNotEmpty() }?.let { Credentials(state.email, it) })
  }

  /** A transport for the current settings; the token is read here, so not on the EDT. */
  fun transport(): AtlassianTransport =
    replacedTransport ?: HttpAtlassianTransport(state.site.orEmpty(), state.email.orEmpty(), token().orEmpty())

  fun jira(): JiraClient = JiraClient(transport())

  fun confluence(): ConfluenceClient = ConfluenceClient(transport())

  @TestOnly fun replaceTransport(next: AtlassianTransport?) {
    replacedTransport = next
  }

  private fun attributes() = CredentialAttributes(generateServiceName("Phantom Atlassian", "api-token"))

  companion object {
    fun getInstance(): AtlassianSettings = ApplicationManager.getApplication().getService(AtlassianSettings::class.java)
  }
}
