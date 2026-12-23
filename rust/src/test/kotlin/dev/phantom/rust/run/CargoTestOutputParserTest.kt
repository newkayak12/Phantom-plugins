// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import junit.framework.TestCase

class CargoTestOutputParserTest : TestCase() {
  private fun parse(text: String): List<String> {
    val parser = CargoTestOutputParser()
    return text.lines().flatMap(parser::parse)
  }

  private fun resource(name: String) = javaClass.getResource("/cargotest/$name")!!.readText()

  // A real run: unit tests with a pass, a failure and an ignored test, an integration test file and doc tests
  fun testCargoTestRun() {
    val messages = parse(resource("cargo-test.txt"))
    val expected = listOf(
      "testSuiteStarted name='src/lib.rs' nodeId='suite:0' parentNodeId='0'",
      "testStarted name='tests::slow' nodeId='suite:0/tests::slow' parentNodeId='suite:0' locationHint='cargo-test://tests::slow'",
      "testIgnored name='tests::slow' nodeId='suite:0/tests::slow' message='slow'",
      "testFinished name='tests::slow' nodeId='suite:0/tests::slow'",
      "testStarted name='tests::it_works' nodeId='suite:0/tests::it_works' parentNodeId='suite:0' locationHint='cargo-test://tests::it_works'",
      "testFinished name='tests::it_works' nodeId='suite:0/tests::it_works'",
      "testStarted name='tests::it_fails' nodeId='suite:0/tests::it_fails' parentNodeId='suite:0' locationHint='cargo-test://tests::it_fails'",
      "testFailed name='tests::it_fails' nodeId='suite:0/tests::it_fails' message='some output|n|nthread |'tests::it_fails|' panicked at src/lib.rs:11:46:" +
        "|nassertion `left == right` failed|n  left: 4|n right: 5|nnote: run with `RUST_BACKTRACE=1` environment variable to display a backtrace'",
      "testFinished name='tests::it_fails' nodeId='suite:0/tests::it_fails'",
      "testSuiteFinished name='suite:0' nodeId='suite:0'",
      "testSuiteStarted name='tests/integration.rs' nodeId='suite:1' parentNodeId='0'",
      "testStarted name='outside' nodeId='suite:1/outside' parentNodeId='suite:1' locationHint='cargo-test://outside'",
      "testFinished name='outside' nodeId='suite:1/outside'",
      "testSuiteFinished name='suite:1' nodeId='suite:1'",
      "testSuiteStarted name='sample' nodeId='suite:2' parentNodeId='0'",
      "testStarted name='src/lib.rs - add (line 1)' nodeId='suite:2/src/lib.rs - add (line 1)' parentNodeId='suite:2' " +
        "locationHint='cargo-test://src/lib.rs - add (line 1)'",
      "testFinished name='src/lib.rs - add (line 1)' nodeId='suite:2/src/lib.rs - add (line 1)'",
      "testSuiteFinished name='suite:2' nodeId='suite:2'",
    )
    assertEquals(expected.joinToString("\n"), messages.joinToString("\n") { it.removePrefix("##teamcity[").removeSuffix("]") })
  }

  // Test lines without a "Running" line before them, as when the output is cut, still get a suite
  fun testTestsWithoutSuiteLine() {
    val messages = parse("test a ... ok\ntest result: ok. 1 passed")
    assertEquals(4, messages.size)
    assertTrue(messages[0], messages[0].contains("testSuiteStarted name='tests'"))
  }
}
