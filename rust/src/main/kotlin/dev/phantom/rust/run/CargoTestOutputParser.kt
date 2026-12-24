// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import com.intellij.execution.testframework.sm.ServiceMessageBuilder

/**
 * Turns `cargo test` output into test tree service messages, one line at a time. Each test binary (unit tests,
 * each file in tests/, doc tests) is a suite. libtest prints a failure's output only after all results of its binary, so
 * a failed test stays open until its binary's "test result:" line and then gets that output as its message.
 */
class CargoTestOutputParser {
  private var suite: String? = null
  private var suites = 0
  private val failed = mutableListOf<Pair<String, String>>()
  private val output = mutableMapOf<String, StringBuilder>()
  private var collecting: StringBuilder? = null
  private var running: String? = null

  fun parse(rawLine: String): List<String> {
    val line = ANSI.replace(rawLine, "").trimEnd()
    val trimmed = line.trim()
    SUITE.matchEntire(trimmed)?.let { return startSuite(it.groupValues[1].ifEmpty { it.groupValues[2] }) }
    TEST.matchEntire(line)?.let { return test(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }
    RESULT.matchEntire(line)?.let { result ->
      running?.let {
        running = null
        return test(it, result.groupValues[1], result.groupValues[2])
      }
    }
    TEST_START.matchEntire(line)?.let {
      running = it.groupValues[1]
      return emptyList()
    }
    OUTPUT_START.matchEntire(line)?.let {
      collecting = output.getOrPut(it.groupValues[1]) { StringBuilder() }
      return emptyList()
    }
    if (line.startsWith("test result:")) return finishSuite()
    // The second "failures:" lists the failed names; it ends the last output block
    if (line == "failures:") {
      collecting = null
      return emptyList()
    }
    collecting?.append(line)?.append('\n')
    return emptyList()
  }

  private fun startSuite(name: String): List<String> {
    val messages = finishSuite()
    val id = "suite:" + suites++
    suite = id
    return messages + message("testSuiteStarted", name, id, ROOT)
  }

  private fun test(name: String, result: String, reason: String): List<String> {
    val messages = mutableListOf<String>()
    val parent = suite ?: startSuite(TESTS).let { messages += it; suite!! }
    val id = "$parent/$name"
    messages += message("testStarted", name, id, parent, PROTOCOL + name)
    when (result) {
      "FAILED" -> failed += id to name
      "ignored" -> {
        messages += ServiceMessageBuilder.testIgnored(name).node(id).addAttribute("message", reason).toString()
        messages += ServiceMessageBuilder.testFinished(name).node(id).toString()
      }
      else -> messages += ServiceMessageBuilder.testFinished(name).node(id).toString()
    }
    return messages
  }

  private fun finishSuite(): List<String> {
    val id = suite ?: return emptyList()
    val messages = failed.flatMap { (testId, name) ->
      val details = output.remove(name)?.toString()?.trim().orEmpty()
      listOf(
        ServiceMessageBuilder.testFailed(name).node(testId).addAttribute("message", details).toString(),
        ServiceMessageBuilder.testFinished(name).node(testId).toString(),
      )
    }
    failed.clear()
    output.clear()
    collecting = null
    running = null
    suite = null
    return messages + ServiceMessageBuilder.testSuiteFinished(id).node(id).toString()
  }

  private fun message(kind: String, name: String, id: String, parent: String, location: String? = null) =
    ServiceMessageBuilder(kind).addAttribute("name", name).node(id).addAttribute("parentNodeId", parent)
      .apply { location?.let { addAttribute("locationHint", it) } }.toString()

  private fun ServiceMessageBuilder.node(id: String) = addAttribute("nodeId", id)

  companion object {
    /** Location of a test: `cargo-test://<path as printed>`, such as `cargo-test://tests::it_works`. */
    const val PROTOCOL = "cargo-test://"

    private const val ROOT = "0"
    private const val TESTS = "tests"
    private val ANSI = Regex("\u001B\\[[0-9;]*m")

    // "Running unittests src/lib.rs (target/debug/deps/x-1a2b)", "Running tests/it.rs (...)", "Doc-tests x"
    private val SUITE = Regex("""Running (?:unittests )?(.+?)(?: \(.*\))?|Doc-tests (.+)""")

    // "test tests::a - should panic ... ok": the mode is not part of the name, and the output block's header lacks it
    private val TEST = Regex("""test (.+?)(?: - (?:should panic|compile fail|compile))? \.\.\. (ok|FAILED|ignored)(?:, (.*))?""")

    // With --nocapture --test-threads=1 a test's output comes between its name and its result
    private val TEST_START = Regex("""test (.+?)(?: - should panic)? \.\.\. .*""")
    private val RESULT = Regex("""(ok|FAILED|ignored)(?:, (.*))?""")
    private val OUTPUT_START = Regex("""---- (.+?) std(?:out|err) ----""")
  }
}
