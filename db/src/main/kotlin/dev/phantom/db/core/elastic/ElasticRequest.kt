// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.elastic

import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import dev.phantom.db.core.PhantomDbBundle
import java.net.URI
import java.net.http.HttpRequest
import java.time.Duration
import java.util.Base64

class ElasticQueryException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** One console request as Kibana Dev Tools writes it: `GET /index/_search` on the first line, an optional JSON body below. */
data class ElasticRequest(val method: String, val path: String, val body: String?) {
  /** The HTTP request for [connection]; [secret] is its password or API key from the password safe. */
  fun build(connection: ElasticConnection, secret: String?): HttpRequest {
    val builder = HttpRequest.newBuilder(URI.create(connection.url.trim().trimEnd('/') + path))
      .timeout(Duration.ofSeconds(60))
      .header("Accept", "application/json")
    if (body != null) builder.header("Content-Type", "application/json")
    authorization(connection, secret)?.let { builder.header("Authorization", it) }
    val publisher = body?.let { HttpRequest.BodyPublishers.ofString(it) } ?: HttpRequest.BodyPublishers.noBody()
    return builder.method(method, publisher).build()
  }

  companion object {
    private val METHODS = setOf("GET", "POST", "PUT", "DELETE", "HEAD")

    fun parse(text: String): ElasticRequest {
      val trimmed = text.trim()
      val firstLine = trimmed.substringBefore('\n').trim()
      val parts = firstLine.split(Regex("\\s+"), limit = 2)
      val method = parts[0].uppercase()
      if (method !in METHODS || parts.size < 2) throw ElasticQueryException(PhantomDbBundle.message("elastic.error.syntax"))
      val path = parts[1].trim().let { if (it.startsWith("/")) it else "/$it" }
      val body = trimmed.substringAfter('\n', "").trim().ifEmpty { null }
      if (body != null) {
        try {
          JsonParser.parseString(body)
        }
        catch (e: JsonParseException) {
          throw ElasticQueryException(PhantomDbBundle.message("elastic.error.json", e.message.orEmpty()), e)
        }
      }
      return ElasticRequest(method, path, body)
    }

    fun authorization(connection: ElasticConnection, secret: String?): String? = when (connection.auth) {
      ElasticAuth.NONE -> null
      ElasticAuth.BASIC -> "Basic " + Base64.getEncoder().encodeToString("${connection.user}:${secret.orEmpty()}".toByteArray())
      ElasticAuth.API_KEY -> secret?.let { "ApiKey $it" }
    }
  }
}
