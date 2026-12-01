// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.elastic

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.net.http.HttpRequest
import java.nio.ByteBuffer
import java.util.concurrent.Flow

class ElasticRequestTest : BasePlatformTestCase() {
  fun testParseMethodPathAndBody() {
    val request = ElasticRequest.parse("get my-index/_search\n{\"query\": {\"match_all\": {}}}\n")
    assertEquals("GET", request.method)
    assertEquals("/my-index/_search", request.path)
    assertEquals("{\"query\": {\"match_all\": {}}}", request.body)
    assertNull(ElasticRequest.parse("DELETE /old").body)
  }

  fun testParseErrors() {
    for (text in listOf("", "FETCH /x", "GET", "POST /x\n{\"a\": }")) {
      try {
        ElasticRequest.parse(text)
        fail(text)
      }
      catch (_: ElasticQueryException) {
      }
    }
  }

  fun testBuildAddsUrlBodyAndAuthorization() {
    val connection = ElasticConnection().apply {
      url = "https://es.example:9200/"
      auth = ElasticAuth.BASIC
      user = "elastic"
    }
    val http = ElasticRequest("POST", "/i/_doc", "{\"a\": 1}").build(connection, "pw")
    assertEquals("https://es.example:9200/i/_doc", http.uri().toString())
    assertEquals("POST", http.method())
    assertEquals("Basic ZWxhc3RpYzpwdw==", http.headers().firstValue("Authorization").get())
    assertEquals("application/json", http.headers().firstValue("Content-Type").get())
    assertEquals("{\"a\": 1}", bodyOf(http))
    connection.auth = ElasticAuth.API_KEY
    assertEquals("ApiKey k", ElasticRequest.authorization(connection, "k"))
    connection.auth = ElasticAuth.NONE
    assertFalse(ElasticRequest("GET", "/", null).build(connection, "pw").headers().firstValue("Authorization").isPresent)
  }

  fun testIndicesThroughAFakeTransport() {
    val sent = ArrayList<HttpRequest>()
    val client = ElasticClient(ElasticConnection(), null) {
      sent += it
      ElasticResponse(200, """[{"index": "orders"}, {"index": ".kibana"}, {"index": "logs"}]""")
    }
    assertEquals(listOf("logs", "orders"), client.indices())
    assertEquals("http://localhost:9200/_cat/indices?format=json&h=index", sent.single().uri().toString())
    try {
      ElasticClient(ElasticConnection(), null) { ElasticResponse(401, "denied") }.indices()
      fail()
    }
    catch (e: ElasticQueryException) {
      assertEquals("denied", e.message)
    }
  }

  fun testSearchHitsFlattenToColumns() {
    val table = ElasticResult.table(
      """{"hits": {"hits": [
        {"_index": "i", "_id": "1", "_source": {"name": "a", "address": {"city": "Seoul"}, "tags": ["x", "y"]}},
        {"_index": "i", "_id": "2", "_source": {"name": "b", "n": 5, "none": null}}
      ]}}""",
    )
    assertEquals(listOf("_id", "_index", "name", "address.city", "tags", "n", "none"), table.columns)
    assertEquals(listOf("1", "i", "a", "Seoul", "[\"x\",\"y\"]", "", ""), table.rows[0])
    assertEquals(listOf("2", "i", "b", "", "", "5", "null"), table.rows[1])
  }

  fun testOtherResponses() {
    assertEquals(listOf(listOf("green", "a"), listOf("yellow", "b")), ElasticResult.table("""[{"health": "green", "index": "a"}, {"health": "yellow", "index": "b"}]""").rows)
    val ack = ElasticResult.table("""{"acknowledged": true, "shards": {"total": 2}}""")
    assertEquals(listOf("acknowledged", "shards.total"), ack.columns)
    assertEquals(listOf("true", "2"), ack.rows.single())
    assertEquals(listOf("response"), ElasticResult.table("not json").columns)
    assertEquals("{\n  \"a\": 1\n}", ElasticResult.raw("{\"a\":1}"))
  }

  private fun bodyOf(request: HttpRequest): String {
    val out = StringBuilder()
    request.bodyPublisher().get().subscribe(object : Flow.Subscriber<ByteBuffer> {
      override fun onSubscribe(subscription: Flow.Subscription) = subscription.request(Long.MAX_VALUE)
      override fun onNext(item: ByteBuffer) {
        out.append(Charsets.UTF_8.decode(item))
      }
      override fun onError(throwable: Throwable) = Unit
      override fun onComplete() = Unit
    })
    return out.toString()
  }
}
