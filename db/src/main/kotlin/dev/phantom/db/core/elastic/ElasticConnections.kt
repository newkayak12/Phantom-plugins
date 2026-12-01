// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.elastic

import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.generateServiceName
import com.intellij.ide.passwordSafe.PasswordSafe
import com.intellij.openapi.components.*
import com.intellij.openapi.project.Project
import com.intellij.util.xmlb.annotations.Tag
import com.intellij.util.xmlb.annotations.XCollection
import java.util.UUID

enum class ElasticAuth { NONE, BASIC, API_KEY }

/** An Elasticsearch or OpenSearch server. The password or API key lives in the IDE password safe, not here. */
@Tag("elastic-connection")
class ElasticConnection {
  var id: String = UUID.randomUUID().toString()
  var name: String = ""
  var url: String = "http://localhost:9200"
  var auth: ElasticAuth = ElasticAuth.NONE
  var user: String = ""

  override fun toString(): String = name.ifBlank { url }
}

@Service(Service.Level.PROJECT)
@State(name = "PhantomElasticConnections", storages = [Storage("phantomElasticConnections.xml")])
class ElasticConnections : PersistentStateComponent<ElasticConnections.State> {
  class State {
    @XCollection(style = XCollection.Style.v2)
    var connections: MutableList<ElasticConnection> = ArrayList()
  }

  private var state = State()

  override fun getState(): State = state

  override fun loadState(state: State) {
    this.state = state
  }

  companion object {
    fun getInstance(project: Project): ElasticConnections = project.service()

    private fun attributes(id: String) = CredentialAttributes(generateServiceName("Phantom Elasticsearch", id))

    /** The password for basic authentication, or the API key. */
    fun secret(id: String): String? = PasswordSafe.instance.getPassword(attributes(id))

    fun setSecret(id: String, secret: String?) = PasswordSafe.instance.setPassword(attributes(id), secret?.ifEmpty { null })
  }
}
