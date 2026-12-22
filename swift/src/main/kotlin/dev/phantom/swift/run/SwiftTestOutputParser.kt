// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.testframework.sm.ServiceMessageBuilder

/**
 * Turns `swift test` output into test tree service messages, one line at a time. Both test libraries print to the
 * console: XCTest names its test case on every line, swift-testing runs tests in parallel and names only the test, so
 * the tree is id based (nodeId / parentNodeId): XCTest tests sit under their class, swift-testing tests at the top.
 */
class SwiftTestOutputParser {
  private val openSuites = mutableSetOf<String>()
  private val failures = mutableMapOf<String, StringBuilder>()

  // swift-testing's "↳" detail lines belong to the issue line above them
  private var lastIssue: String? = null

  fun parse(rawLine: String): List<String> {
    val line = rawLine.replace(ANSI, "").trimEnd()
    if (line.startsWith("↳ ")) {
      lastIssue?.let { failures[it]?.append('\n')?.append(line.removePrefix("↳ ")) }
      return emptyList()
    }
    lastIssue = null
    return parseXcTest(line) ?: parseSwiftTesting(line).orEmpty()
  }

  private fun parseXcTest(line: String): List<String>? {
    XC_CASE.matchEntire(line)?.let { match ->
      val (suite, test) = xcTestName(match.groupValues[1])
      val id = "xctest:$suite/$test"
      val messages = mutableListOf<String>()
      if (openSuites.add(suite)) messages += message("testSuiteStarted", suite, "xctest:$suite", ROOT)
      return when (val event = match.groupValues[2]) {
        "started" -> messages + message("testStarted", test, id, "xctest:$suite")
        else -> messages + finish(id, event, seconds(match.groupValues[3]))
      }
    }
    XC_ISSUE.matchEntire(line)?.let { match ->
      val (suite, test) = xcTestName(match.groupValues[3])
      failures.getOrPut("xctest:$suite/$test") { StringBuilder() }
        .appendLine(match.groupValues[4]).append("at ").append(match.groupValues[1]).append(':').append(match.groupValues[2]).append('\n')
      return emptyList()
    }
    XC_SUITE_END.matchEntire(line)?.let { match ->
      val suite = match.groupValues[1]
      return if (openSuites.remove(suite)) listOf(ServiceMessageBuilder.testSuiteFinished(suite).node("xctest:$suite").toString()) else emptyList()
    }
    return null
  }

  private fun parseSwiftTesting(line: String): List<String>? {
    // The first word is the event symbol (◇ ✔ ✘ ➜, or SF Symbols in a terminal on macOS)
    val text = line.substringAfter(' ', "").takeIf { line.isNotEmpty() && !line[0].isLetterOrDigit() } ?: return null
    if (text.startsWith("Test run ")) return null
    ST_ISSUE.matchEntire(text)?.let { match ->
      val id = "st:" + match.groupValues[1]
      failures.getOrPut(id) { StringBuilder() }.apply { if (isNotEmpty()) append('\n') }.append(match.groupValues[3]).append("\nat ").append(match.groupValues[2])
      lastIssue = id
      return emptyList()
    }
    ST_SKIPPED.matchEntire(text)?.let { match ->
      val name = match.groupValues[1]
      val id = "st:$name"
      return listOf(message("testStarted", displayName(name), id, ROOT)) + finish(id, "skipped", null, match.groupValues[2])
    }
    val match = ST_EVENT.matchEntire(text) ?: return null
    val id = "st:" + match.groupValues[1]
    return when (val event = match.groupValues[2]) {
      "started" -> listOf(message("testStarted", displayName(match.groupValues[1]), id, ROOT))
      else -> finish(id, event, seconds(match.groupValues[3]))
    }
  }

  private fun finish(id: String, event: String, durationMs: Long?, reason: String = ""): List<String> {
    val failure = failures.remove(id)?.toString()?.trim()
    val result = when (event) {
      "failed" -> ServiceMessageBuilder.testFailed(id).addAttribute("message", failure.orEmpty())
      "skipped" -> ServiceMessageBuilder.testIgnored(id).addAttribute("message", reason.ifEmpty { failure.orEmpty() })
      else -> null
    }
    val finished = ServiceMessageBuilder.testFinished(id)
    durationMs?.let { finished.addAttribute("duration", it.toString()) }
    return listOfNotNull(result?.node(id)?.toString(), finished.node(id).toString())
  }

  private fun message(kind: String, name: String, id: String, parent: String) =
    ServiceMessageBuilder(kind).addAttribute("name", name).node(id).addAttribute("parentNodeId", parent).toString()

  private fun ServiceMessageBuilder.node(id: String) = addAttribute("nodeId", id)

  private companion object {
    const val ROOT = "0"
    val ANSI = Regex("\u001B\\[[0-9;]*m")

    // macOS: '-[Module.Class testName]'; Linux: 'Class.testName'
    val XC_CASE = Regex("""Test Case '(.+)' (started|passed|failed|skipped)(?: at .*|\.| \((\d+(?:\.\d+)?) seconds\)\.?)""")
    val XC_ISSUE = Regex("""(.+?):(\d+): (?:error: )?(-\[.+?]|\S+\.\S+) : (.*)""")
    val XC_SUITE_END = Regex("""Test Suite '(.+)' (?:passed|failed) at .*""")

    val ST_EVENT = Regex("""Test (.+) (started|passed|failed)(?: after (\d+(?:\.\d+)?) seconds)?(?: with .*)?\.""")
    val ST_ISSUE = Regex("""Test (.+) recorded an issue at (\S+): (.*)""")
    val ST_SKIPPED = Regex("""Test (.+) skipped(?:: "(.*)")?\.?""")

    fun xcTestName(name: String): Pair<String, String> {
      val bare = name.removePrefix("-[").removeSuffix("]")
      val separator = if (' ' in bare) ' ' else '.'
      val test = bare.substringAfterLast(separator)
      val suite = bare.substringBeforeLast(separator).substringAfterLast('.')
      return suite to test
    }

    fun displayName(name: String) = name.removeSurrounding("\"")

    fun seconds(value: String): Long? = value.toDoubleOrNull()?.let { (it * 1000).toLong() }
  }
}
