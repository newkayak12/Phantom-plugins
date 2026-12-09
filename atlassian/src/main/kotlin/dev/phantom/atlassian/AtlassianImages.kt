// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import java.util.Base64

/**
 * The site's images in rendered Jira and Confluence HTML, inlined as data URIs: the browser showing the HTML has no
 * credentials, so an attachment URL would load the site's login page instead. Images on other hosts, over [LIMIT] or
 * past [COUNT] stay as they are.
 */
object AtlassianImages {
  private const val LIMIT = 5 * 1024 * 1024
  private const val COUNT = 40
  private val IMG_SRC = Regex("""(<img\b[^>]*?\bsrc=")([^"]+)(")""", RegexOption.IGNORE_CASE)
  private val SITE_PATHS = listOf("/wiki/", "/rest/api/", "/secure/attachment/", "/secure/thumbnail/")

  /** [resolve] turns a site path into the one to download (Confluence's browser paths reject API tokens); null skips it. */
  fun inline(html: String, site: String, transport: AtlassianTransport, resolve: (String) -> String? = { it }): String {
    var count = 0
    return IMG_SRC.replace(html) { m ->
      val path = sitePath(m.groupValues[2].replace("&amp;", "&"), site)?.let(resolve)
      if (path == null || count >= COUNT) return@replace m.value
      count++
      val bytes = transport.download(path, LIMIT) ?: return@replace m.value
      m.groupValues[1] + "data:${type(bytes)};base64," + Base64.getEncoder().encodeToString(bytes) + m.groupValues[3]
    }
  }

  /** Pure: the site path of an image source, for the site's own images only. */
  fun sitePath(src: String, site: String): String? {
    val path = when {
      src.startsWith("/") -> src
      site.isNotEmpty() && src.startsWith("$site/") -> src.removePrefix(site)
      else -> return null
    }
    return path.takeIf { p -> SITE_PATHS.any(p::startsWith) }
  }

  /** Pure: the MIME type of an image by its first bytes, as the browser needs it in a data URI. */
  fun type(bytes: ByteArray): String {
    fun at(i: Int, c: Int) = bytes.size > i && bytes[i] == c.toByte()
    return when {
      at(0, 0x89) && at(1, 'P'.code) -> "image/png"
      at(0, 0xFF) && at(1, 0xD8) -> "image/jpeg"
      at(0, 'G'.code) && at(1, 'I'.code) -> "image/gif"
      String(bytes, 0, minOf(bytes.size, 256)).contains("<svg") -> "image/svg+xml"
      else -> "application/octet-stream"
    }
  }
}
