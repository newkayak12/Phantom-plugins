// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.elastic

import com.google.gson.JsonParser
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

data class ElasticResponse(val status: Int, val body: String)

/** Sends one request. Tests pass a fake; the console uses [HTTP], which opens connections only when the user runs something. */
fun interface ElasticTransport {
  fun send(request: HttpRequest): ElasticResponse

  companion object {
    val HTTP = ElasticTransport { request ->
      val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
      val response = client.send(request, HttpResponse.BodyHandlers.ofString())
      ElasticResponse(response.statusCode(), response.body().orEmpty())
    }
  }
}

class ElasticClient(private val connection: ElasticConnection, private val secret: String?, private val transport: ElasticTransport) {
  fun execute(request: ElasticRequest): ElasticResponse = transport.send(request.build(connection, secret))

  /** Index names for the schema tree, without hidden and system indices (those whose names start with a dot). */
  fun indices(): List<String> {
    val response = execute(ElasticRequest("GET", "/_cat/indices?format=json&h=index", null))
    if (response.status !in 200..299) throw ElasticQueryException(response.body.ifBlank { "HTTP ${response.status}" })
    return JsonParser.parseString(response.body).asJsonArray
      .mapNotNull { it.asJsonObject.get("index")?.asString }
      .filterNot { it.startsWith(".") }
      .sorted()
  }
}
