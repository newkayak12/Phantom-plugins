// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.datadog

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors

class DashboardTest {
  private val json = JsonParser.parseString(
    """{"id":"abc-123","title":"Web <prod>","template_variables":[{"name":"env","defaults":["prod"]},{"name":"host"}],
      "widgets":[
        {"definition":{"type":"timeseries","title":"Requests","requests":[{"response_format":"timeseries",
          "queries":[{"data_source":"metrics","name":"query1","query":"sum:web.req{env:${'$'}env,host:${'$'}host.value}"}],
          "formulas":[{"formula":"query1","alias":"req"}]}]}},
        {"definition":{"type":"group","title":"Details","widgets":[
          {"definition":{"type":"query_value","title":"Errors","requests":[{"q":"sum:web.err{env:${'$'}env}","aggregator":"sum"}]}},
          {"definition":{"type":"toplist","title":"Hosts","requests":[{"queries":[{"name":"q","query":"avg:cpu{*} by {host}"}],"response_format":"scalar"}]}},
          {"definition":{"type":"note","content":"Line one\n<b>two</b>"}}]}},
        {"definition":{"type":"heatmap","title":"Latency"}}]}""",
  ).asJsonObject

  private val timeseries = """{"data":{"attributes":{"series":[{"group_tags":[],"query_index":0}],"times":[1000,2000,3000],"values":[[1.0,null,3.0]]}}}"""
  private val legacy = """{"series":[{"scope":"env:prod","pointlist":[[1000,2.0],[2000,5.0]]}]}"""
  private val scalar = """{"data":{"attributes":{"columns":[{"type":"group","values":[["host:a"],["host:b"]]},{"type":"number","values":[10.0,30.0]}]}}}"""

  @Test fun parsesWidgetsGroupsAndVariables() {
    val d = Dashboard.parse(json)
    assertEquals(mapOf("env" to "prod", "host" to "*"), d.variables)
    assertEquals(listOf("0", "1", "1.0", "1.1", "1.2", "2"), d.allWidgets().map { it.key })
    assertEquals("sum:web.req{env:prod,host:*}", Dashboard.substitute("sum:web.req{env:\$env,host:\$host.value}", d.variables))
    assertEquals("\$other", Dashboard.substitute("\$other", d.variables))
  }

  @Test fun eachWidgetAsksTheRightApiAndOneFailureStaysWithItsWidget() {
    val d = Dashboard.parse(json)
    val transport = object : DatadogTransport {
      val paths = java.util.Collections.synchronizedList(ArrayList<String>())
      override fun send(method: String, path: String, body: String?): String {
        paths += "$method $path"
        return when {
          path.startsWith("/api/v2/query/timeseries") -> {
            assertTrue(body!!.contains("env:prod,host:*"))
            assertTrue(body.contains("\"from\":1000") && body.contains("\"to\":9000"))
            timeseries
          }
          path.startsWith("/api/v1/query") -> {
            assertTrue(path, path.contains("from=1&to=9&query=sum%3Aweb.err%7Benv%3Aprod%7D"))
            legacy
          }
          else -> throw DatadogError("HTTP 429")
        }
      }
    }
    val pool = Executors.newFixedThreadPool(2)
    val data = try {
      DashboardData(DatadogClient(transport), d.variables, 1000, 9000).loadAll(d, pool)
    } finally {
      pool.shutdown()
    }
    assertEquals(setOf("0", "1.0", "1.1"), data.keys)
    assertEquals(WidgetData.Series(listOf(Line("req", listOf(1000L to 1.0, 2000L to null, 3000L to 3.0)))), data["0"]!!.getOrThrow())
    assertEquals(WidgetData.Value(7.0), data["1.0"]!!.getOrThrow())
    assertEquals("HTTP 429", data["1.1"]!!.exceptionOrNull()!!.message)

    val html = DashboardRenderer.body(d, data, "https://app.datadoghq.com")
    assertTrue(html.contains("Web &lt;prod&gt;"))
    assertTrue(html.contains("<svg") && html.contains("<polyline"))
    assertTrue(html.contains("<div class=\"value\">7</div>"))
    assertTrue(html.contains("HTTP 429"))
    assertTrue(html.contains("Line one<br>&lt;b&gt;two&lt;/b&gt;"))
    assertTrue(html.contains("<section class=\"group\"><h2>Details</h2>"))
    assertTrue(html.contains("href=\"https://app.datadoghq.com/dashboard/abc-123\""))
    val text = DashboardText.of(d, data, "https://app.datadoghq.com")
    assertTrue(text, text.contains("req  3"))
  }

  @Test fun toplistReadsScalarRowsLargestFirst() {
    val d = Dashboard.parse(json)
    val bars = DashboardData(DatadogClient(FakeTransport(scalar)), d.variables, 0, 1).load(d.allWidgets().single { it.key == "1.1" })
    assertEquals(WidgetData.Bars(listOf("host:b" to 30.0, "host:a" to 10.0)), bars)
    assertTrue(DashboardRenderer.body(d, mapOf("1.1" to Result.success(bars)), "x").contains("width:33.3%"))
  }

  @Test fun chartSplitsAtGapsAndShowsNoDataWhenEmpty() {
    val svg = DashboardRenderer.svg(listOf(Line("a", listOf(0L to 1.0, 1L to 2.0, 2L to null, 3L to 4.0, 4L to 3.0))))
    assertEquals(2, Regex("<polyline").findAll(svg).count())
    assertTrue(svg.contains(">4<") && svg.contains(">1<"))
    val empty = DashboardRenderer.svg(listOf(Line("a", listOf(0L to null))))
    assertFalse(empty.contains("<svg"))
    assertEquals("1.23M", DashboardRenderer.format(1_234_567.0))
    assertEquals("0.50", DashboardRenderer.format(0.5))
  }
}
