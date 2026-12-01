// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.elastic

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Sends console requests to a real server over HTTP; skipped unless PHANTOM_IT_ELASTIC holds its URL (http://localhost:9201). */
class ElasticIntegrationTest {
  private val url: String? = System.getenv("PHANTOM_IT_ELASTIC")
  private val index = "phantom-it-" + System.nanoTime()
  private lateinit var client: ElasticClient

  @Before
  fun requireServer() {
    assumeTrue("PHANTOM_IT_ELASTIC is not set", !url.isNullOrBlank())
    client = ElasticClient(ElasticConnection().also { it.url = url!! }, null, ElasticTransport.HTTP)
  }

  @After
  fun deleteIndex() {
    if (!url.isNullOrBlank()) client.execute(ElasticRequest("DELETE", "/$index", null))
  }

  private fun send(text: String): ElasticResponse = client.execute(ElasticRequest.parse(text))

  @Test
  fun requestsRunEndToEnd() {
    val created = send("PUT /$index\n{\"mappings\": {\"properties\": {\"title\": {\"type\": \"keyword\"}}}}")
    assertEquals(created.body, 200, created.status)
    assertTrue(index in client.indices())

    val indexed = send("PUT /$index/_doc/1?refresh=true\n{\"title\": \"hello\", \"author\": {\"name\": \"ann\", \"age\": 31}, \"tags\": [\"x\"]}")
    assertEquals(indexed.body, 201, indexed.status)

    val search = send("GET /$index/_search\n{\"query\": {\"term\": {\"title\": \"hello\"}}}")
    assertEquals(search.body, 200, search.status)
    val table = ElasticResult.table(search.body)
    assertEquals(listOf("_id", "_index", "title", "author.name", "author.age", "tags"), table.columns)
    assertEquals(listOf(listOf("1", index, "hello", "ann", "31", "[\"x\"]")), table.rows)
    assertTrue(ElasticResult.raw(search.body).contains("\"hits\""))

    val all = send("GET $index/_search")
    assertEquals(1, ElasticResult.table(all.body).rows.size)

    val cat = ElasticResult.table(send("GET /_cat/indices/$index?format=json").body)
    assertTrue("index" in cat.columns)
    assertEquals(listOf(index), cat.rows.map { it[cat.columns.indexOf("index")] })

    assertEquals(200, send("HEAD /$index").status)
  }

  @Test
  fun errorResponsesAreShownNotThrown() {
    val missing = send("GET /$index-missing/_search")
    assertEquals(404, missing.status)
    val table = ElasticResult.table(missing.body)
    assertTrue(table.columns.contains("error.type"))
    assertEquals("index_not_found_exception", table.rows[0][table.columns.indexOf("error.type")])

    val bad = send("POST /$index-bad/_search\n{\"query\": {\"nope\": {}}}")
    assertEquals(400, bad.status)
    assertFalse(ElasticResult.raw(bad.body).isBlank())

    val refused = ElasticClient(ElasticConnection().also { it.url = url!!.trimEnd('/') + "/" }, null, ElasticTransport.HTTP)
    assertEquals(404, refused.execute(ElasticRequest("GET", "/$index-missing", null)).status)
    try {
      ElasticClient(ElasticConnection().also { it.url = url!! }, null) { ElasticResponse(500, "") }.indices()
      fail("indices() must fail on HTTP 500")
    }
    catch (e: ElasticQueryException) {
      assertEquals("HTTP 500", e.message)
    }
  }
}
