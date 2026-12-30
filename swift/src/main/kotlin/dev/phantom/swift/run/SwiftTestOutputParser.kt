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
  private val startedTests = mutableSetOf<String>()
  private val failures = mutableMapOf<String, StringBuilder>()

  // Swift Testing's detail lines belong to the issue line above them.
  private var lastIssue: String? = null

  fun parse(rawLine: String): List<String> {
    val line = rawLine.replace(ANSI, "").trimEnd()
    val detail = ST_DETAIL.find(line)
    val issue = lastIssue
    if (detail != null && issue != null) {
      failures[issue]?.append('\n')?.append(line.drop(detail.value.length))
      return emptyList()
    }
    lastIssue = null
    return parseXcTest(line) ?: parseSwiftTesting(line).orEmpty()
  }

  private fun parseXcTest(line: String): List<String>? {
    XC_CASE.matchEntire(line)?.let { match ->
      val (module, suite, test) = xcTestName(match.groupValues[1])
      val id = "xctest:$suite/$test"
      val messages = mutableListOf<String>()
      if (openSuites.add(suite)) messages += message("testSuiteStarted", suite, "xctest:$suite", ROOT)
      // xcodebuild's parallel testing prints only the result line of a test, so a result can start the test too
      if (startedTests.add(id)) messages += message("testStarted", test, id, "xctest:$suite", "$XCTEST_PROTOCOL$module/$suite/$test")
      val event = match.groupValues[2]
      return if (event == "started") messages else messages + finish(id, event, seconds(match.groupValues[3]))
    }
    XC_ISSUE.matchEntire(line)?.let { match ->
      val (_, suite, test) = xcTestName(match.groupValues[3])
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
    // Swift Testing uses two spaces after the SF Symbol on recent macOS toolchains.
    val text = line.substringAfter(' ', "").trimStart().takeIf { line.isNotEmpty() && !line[0].isLetterOrDigit() } ?: return null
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
      return listOf(message("testStarted", displayName(name), id, ROOT, SWIFT_TESTING_PROTOCOL + name)) + finish(id, "skipped", null, match.groupValues[2])
    }
    val match = ST_EVENT.matchEntire(text) ?: return null
    val id = "st:" + match.groupValues[1]
    return when (val event = match.groupValues[2]) {
      "started" -> listOf(message("testStarted", displayName(match.groupValues[1]), id, ROOT, SWIFT_TESTING_PROTOCOL + match.groupValues[1]))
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

  private fun message(kind: String, name: String, id: String, parent: String, location: String? = null) =
    ServiceMessageBuilder(kind).addAttribute("name", name).node(id).addAttribute("parentNodeId", parent)
      .apply { location?.let { addAttribute("locationHint", it) } }.toString()

  private fun ServiceMessageBuilder.node(id: String) = addAttribute("nodeId", id)

  companion object {
    /** Location of an XCTest test: `swift-xctest://<module>/<class>/<method>`, the module empty on Linux. */
    const val XCTEST_PROTOCOL = "swift-xctest://"

    /** Location of a swift-testing test: `swift-testing://<name as printed>`. */
    const val SWIFT_TESTING_PROTOCOL = "swift-testing://"

    private const val ROOT = "0"
    val ANSI = Regex("\u001B\\[[0-9;]*m")

    // macOS: '-[Module.Class testName]'; Linux: 'Class.testName'. xcodebuild's parallel testing prints
    // "Test case '-[Module.Class testName]' passed on 'Clone 1 of iPhone 16' (0.001 seconds)".
    private val XC_CASE =
      Regex("""Test [Cc]ase '(.+)' (started|passed|failed|skipped)(?: on '[^']*')?(?: at .*|\.| \((\d+(?:\.\d+)?) seconds\)\.?)""")
    private val XC_ISSUE = Regex("""(.+?):(\d+): (?:error: )?(-\[.+?]|\S+\.\S+) : (.*)""")
    private val XC_SUITE_END = Regex("""Test Suite '(.+)' (?:passed|failed) at .*""")

    private val ST_EVENT = Regex("""Test (.+) (started|passed|failed)(?: after (\d+(?:\.\d+)?) seconds)?(?: with .*)?\.""")
    private val ST_DETAIL = Regex("""^(?:↳ |\x{100135} {1,2})""")
    private val ST_ISSUE = Regex("""Test (.+) recorded an issue at (\S+): (.*)""")
    private val ST_SKIPPED = Regex("""Test (.+) skipped(?:: "(.*)")?\.?""")

    /** Module (empty when the name has none), class and test method. */
    private fun xcTestName(name: String): Triple<String, String, String> {
      val bare = name.removePrefix("-[").removeSuffix("]")
      val separator = if (' ' in bare) ' ' else '.'
      val test = bare.substringAfterLast(separator)
      val qualified = bare.substringBeforeLast(separator)
      return Triple(qualified.substringBeforeLast('.', ""), qualified.substringAfterLast('.'), test)
    }

    private fun displayName(name: String) = name.removeSurrounding("\"")

    private fun seconds(value: String): Long? = value.toDoubleOrNull()?.let { (it * 1000).toLong() }
  }
}
