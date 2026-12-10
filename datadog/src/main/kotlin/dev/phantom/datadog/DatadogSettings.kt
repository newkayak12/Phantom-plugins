// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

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

class DatadogState : BaseState() {
  /** One of [DatadogSites.ALL]. */
  var site by string(DatadogSites.ALL.first())
  /** The key of the [TimeRange] last picked, kept between runs. */
  var timeRange by string(TimeRange.HOUR.name)
  /** The queries of the Logs and APM tabs, kept between runs. */
  var logQuery by string()
  var spanQuery by string()
  /** Set when the settings page saved both keys; the keys themselves are in the password store. */
  var keysSaved by property(false)
  /** A [DatadogAuth] name: the API key plus application key, or a personal access token. */
  var authMode by string(DatadogAuth.KEYS.name)
  /** Set when the settings page saved an access token; the token itself is in the password store. */
  var tokenSaved by property(false)
}

/**
 * The one Datadog site of this IDE. The API key and application key are kept in the IDE's password store, never in the
 * settings file, and are read only when a request is made (off the EDT).
 */
@Service(Service.Level.APP)
@State(name = "PhantomDatadog", storages = [Storage("phantom-datadog.xml")])
class DatadogSettings : SimplePersistentStateComponent<DatadogState>(DatadogState()) {
  @Volatile private var replacedTransport: DatadogTransport? = null
  @Volatile private var configuredForTests: Boolean? = null

  val site: String get() = state.site?.takeIf { it in DatadogSites.ALL } ?: DatadogSites.ALL.first()

  val auth: DatadogAuth get() = DatadogAuth.entries.firstOrNull { it.name == state.authMode } ?: DatadogAuth.KEYS

  /** Whether credentials were saved; asked on the EDT, so it reads flags the settings page writes, not the password store. */
  val isConfigured: Boolean get() = configuredForTests ?: if (auth == DatadogAuth.TOKEN) state.tokenSaved else state.keysSaved

  fun appUrl(): String = DatadogSites.appUrl(site)

  fun apiKey(): String? = PasswordSafe.instance.getPassword(attributes("api-key"))

  fun appKey(): String? = PasswordSafe.instance.getPassword(attributes("application-key"))

  fun setApiKey(key: String?) = PasswordSafe.instance.set(attributes("api-key"), key?.takeIf { it.isNotEmpty() }?.let { Credentials("api-key", it) })

  fun setAppKey(key: String?) =
    PasswordSafe.instance.set(attributes("application-key"), key?.takeIf { it.isNotEmpty() }?.let { Credentials("application-key", it) })

  var range: TimeRange
    get() = TimeRange.entries.firstOrNull { it.name == state.timeRange } ?: TimeRange.HOUR
    set(value) {
      state.timeRange = value.name
    }

  fun token(): String? = PasswordSafe.instance.getPassword(attributes("access-token"))

  fun setToken(token: String?) =
    PasswordSafe.instance.set(attributes("access-token"), token?.takeIf { it.isNotEmpty() }?.let { Credentials("access-token", it) })

  /** A transport for the current settings; the secrets are read here, so not on the EDT. */
  fun transport(): DatadogTransport = replacedTransport ?: when (auth) {
    DatadogAuth.KEYS -> HttpDatadogTransport(site, auth, listOf(apiKey().orEmpty(), appKey().orEmpty()))
    DatadogAuth.TOKEN -> HttpDatadogTransport(site, auth, listOf(token().orEmpty()))
  }

  fun client(): DatadogClient = DatadogClient(transport(), auth)

  @TestOnly fun replaceTransport(next: DatadogTransport?, configured: Boolean? = next?.let { true }) {
    replacedTransport = next
    configuredForTests = configured
  }

  private fun attributes(key: String) = CredentialAttributes(generateServiceName("Phantom Datadog", key))

  companion object {
    fun getInstance(): DatadogSettings = ApplicationManager.getApplication().getService(DatadogSettings::class.java)
  }
}
