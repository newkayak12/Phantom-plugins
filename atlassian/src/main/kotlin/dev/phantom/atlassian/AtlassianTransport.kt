// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import com.intellij.util.io.HttpRequests
import com.intellij.util.io.RequestBuilder
import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64

/** A request Atlassian answered with an error, or that never got there; [message] is what the user or agent is told. */
class AtlassianError(message: String, val status: Int = 0, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * One call to the configured site: [path] starts with "/" (`/rest/api/3/...`, `/wiki/api/v2/...`), [body] is JSON or
 * null. Returns the response body ("" for 204). The seam the tests replace; never called on the EDT.
 */
fun interface AtlassianTransport {
  fun send(method: String, path: String, body: String?): String

  /** The bytes at [path] on the site (an attachment); null when there are none or they exceed [limit]. */
  fun download(path: String, limit: Int): ByteArray? = null
}

/**
 * Basic auth (account e-mail and API token) over the IDE's HTTP stack, so its proxy and certificate settings apply.
 * Only `https://<name>.atlassian.net` is ever called: [site] is checked on every request, so a mistyped or hostile
 * site in the settings never receives the token.
 */
class HttpAtlassianTransport(private val site: String, private val email: String, private val token: String) : AtlassianTransport {
  override fun send(method: String, path: String, body: String?): String {
    val request = request(method, path)
    return try {
      request.connect { r ->
        if (body != null) r.write(body)
        val status = (r.connection as HttpURLConnection).responseCode
        val text = if (status == HttpURLConnection.HTTP_NO_CONTENT) "" else r.readString()
        if (status !in 200..299) throw AtlassianError(AtlassianResponses.errorText(status, text), status)
        text
      }
    } catch (e: java.io.IOException) {
      throw AtlassianError(AtlassianBundle.message("error.io", e.message ?: e.toString()), cause = e)
    }
  }

  override fun download(path: String, limit: Int): ByteArray? = try {
    request("GET", path).accept("*/*").connect { r ->
      val connection = r.connection as HttpURLConnection
      if (connection.responseCode !in 200..299 || connection.contentLengthLong > limit) null
      else r.inputStream.readNBytes(limit + 1).takeIf { it.size <= limit }
    }
  } catch (_: java.io.IOException) {
    null
  }

  /** The request with its credentials, or the reason none can be made; nothing is sent here. */
  private fun request(method: String, path: String): RequestBuilder {
    val base = siteUrl(site)
    val problem = when {
      base == null -> "error.site"
      email.isBlank() || token.isBlank() -> "error.not.configured"
      else -> null
    }
    if (problem != null) throw AtlassianError(AtlassianBundle.message(problem))
    val siteBase = base ?: error("checked above")
    val auth = "Basic " + Base64.getEncoder().encodeToString("$email:$token".toByteArray())
    val url = base + path
    val request = when (method) {
      "GET" -> HttpRequests.request(url)
      "POST" -> HttpRequests.post(url, JSON)
      "PUT" -> HttpRequests.put(url, JSON)
      "DELETE" -> HttpRequests.delete(url, JSON)
      else -> error("Unsupported method $method")
    }
    return request.accept(JSON).isReadResponseOnError(true).throwStatusCodeException(false)
      // HttpRequests runs the tuner again on every redirect: attachments redirect to Atlassian's media host with a
      // signed URL, which rejects Basic auth, so the image failed and the token left the site. Only the site gets it.
      .tuner { if (sendsCredentials(it.url.toString(), siteBase)) it.setRequestProperty("Authorization", auth) }
  }

  companion object {
    private const val JSON = "application/json"
    private val HOST = Regex("^[a-z0-9][a-z0-9-]*\\.atlassian\\.net$")

    /**
     * Pure: the base URL of an Atlassian Cloud site typed as `acme`, `acme.atlassian.net` or its https URL; null for
     * anything else (another host, http, a path that is not /wiki or empty).
     */
    /** Pure: whether a request to [url] (a redirect target too) may carry the site's credentials: only to [site] itself. */
    fun sendsCredentials(url: String, site: String): Boolean = url == site || url.startsWith("$site/")

    fun siteUrl(typed: String): String? {
      val text = typed.trim().trimEnd('/').removeSuffix("/wiki")
      if (text.isEmpty()) return null
      val host = when {
        text.startsWith("https://") -> runCatching { URI(text) }.getOrNull()?.takeIf { it.path.isNullOrEmpty() && it.userInfo == null && it.port == -1 }?.host
        "://" in text -> null
        "." in text -> text
        else -> "$text.atlassian.net"
      }?.lowercase() ?: return null
      return if (HOST.matches(host)) "https://$host" else null
    }
  }
}
