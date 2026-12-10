// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

import com.intellij.util.io.HttpRequests
import java.net.HttpURLConnection

/** A request Datadog answered with an error, or that never got there; [message] is what the user is told. */
class DatadogError(message: String, val status: Int = 0, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * One call to the API of the configured site: [path] starts with "/" (`/api/v1/...`), [body] is JSON or null.
 * Returns the response body. The seam the tests replace; never called on the EDT.
 */
fun interface DatadogTransport {
  fun send(method: String, path: String, body: String?): String
}

/** The Datadog sites a key can belong to; the API is `api.<site>`. */
object DatadogSites {
  val ALL = listOf("datadoghq.com", "us3.datadoghq.com", "us5.datadoghq.com", "datadoghq.eu", "ap1.datadoghq.com", "ddog-gov.com")

  /** The API base URL of [site], or null for a site not in [ALL], so the keys never go anywhere else. */
  fun apiUrl(site: String): String? = site.takeIf { it in ALL }?.let { "https://api.$it" }

  /**
   * The web app of [site] for links to the browser. Regional sites with their own subdomain (`us3.datadoghq.com`) serve
   * the app there; the others under `app.` (`app.datadoghq.com`, `app.datadoghq.eu`).
   */
  fun appUrl(site: String): String = if (site.count { it == '.' } >= 2) "https://$site" else "https://app.$site"
}

/** How requests authenticate: the API key plus application key, or a personal access token alone. */
enum class DatadogAuth { KEYS, TOKEN }

/**
 * The credentials in headers over the IDE's HTTP stack, so its proxy and certificate settings apply. [secrets] are the API
 * key and application key for [DatadogAuth.KEYS], or the access token alone for [DatadogAuth.TOKEN].
 */
class HttpDatadogTransport(private val site: String, private val auth: DatadogAuth, private val secrets: List<String>) : DatadogTransport {
  /** The URL of [path] on the site's API, or the reason no request can be made; nothing is sent here. */
  private fun url(path: String): String {
    val base = DatadogSites.apiUrl(site) ?: throw DatadogError(DatadogBundle.message("error.site"))
    return base + path
  }

  override fun send(method: String, path: String, body: String?): String {
    val url = url(path)
    val headers = authHeaders(auth, secrets)
    val request = when (method) {
      "GET" -> HttpRequests.request(url)
      "POST" -> HttpRequests.post(url, JSON)
      else -> error("Unsupported method $method")
    }
    return try {
      request.accept(JSON).isReadResponseOnError(true).throwStatusCodeException(false)
        .tuner { c -> headers.forEach { (name, value) -> c.setRequestProperty(name, value) } }
        .connect { r ->
          if (body != null) r.write(body)
          val status = (r.connection as HttpURLConnection).responseCode
          val text = r.readString()
          if (status !in 200..299) throw DatadogError(DatadogJson.errorText(status, text), status)
          text
        }
    } catch (e: java.io.IOException) {
      throw DatadogError(DatadogBundle.message("error.io", e.message ?: e.toString()), cause = e)
    }
  }

  companion object {
    private const val JSON = "application/json"

    /**
     * Pure: the headers of every request. A token goes alone as `Authorization: Bearer`, without DD-API-KEY or
     * DD-APPLICATION-KEY. Throws the "not configured" error when a needed secret is blank.
     */
    fun authHeaders(auth: DatadogAuth, secrets: List<String>): Map<String, String> = when (auth) {
      DatadogAuth.KEYS -> {
        val apiKey = secrets.getOrElse(0) { "" }
        val appKey = secrets.getOrElse(1) { "" }
        if (apiKey.isBlank() || appKey.isBlank()) throw DatadogError(DatadogBundle.message("error.not.configured"))
        mapOf("DD-API-KEY" to apiKey, "DD-APPLICATION-KEY" to appKey)
      }
      DatadogAuth.TOKEN -> {
        val token = secrets.getOrElse(0) { "" }
        if (token.isBlank()) throw DatadogError(DatadogBundle.message("error.not.configured.token"))
        mapOf("Authorization" to "Bearer $token")
      }
    }
  }
}
