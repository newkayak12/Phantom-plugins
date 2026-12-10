// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.atlassian

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AtlassianImagesTest {
  /** A page inlines at most the budget; the images past it become links to the site. */
  @Test fun imagesPastThePageBudgetBecomeLinks() {
    val limits = ArrayList<Int>()
    val transport = object : AtlassianTransport {
      override fun send(method: String, path: String, body: String?): String = ""

      override fun download(path: String, limit: Int): ByteArray? {
        limits += limit
        val size = 4 * 1024 * 1024
        return if (size > limit) null else ByteArray(size).also { it[0] = 0x89.toByte(); it[1] = 'P'.code.toByte() }
      }
    }
    val site = "https://acme.atlassian.net"
    val html = (1..6).joinToString("") { """<img src="/secure/attachment/$it/a.png" alt="a">""" }
    val out = AtlassianImages.inline(html, site, transport, skipped = { "too big" })

    assertEquals(3, Regex("data:image/png;base64,").findAll(out).count())
    assertEquals(3, Regex("""<a href="$site/secure/attachment/\d/a.png">too big</a>""").findAll(out).count())
    assertTrue(limits.all { it <= 5 * 1024 * 1024 })
    // each image past the third is asked for with what is left of the budget, too little for it; a smaller one would fit
    assertEquals(listOf(5, 5, 5, 3, 3, 3).map { it * 1024 * 1024 }, limits)
  }
}
