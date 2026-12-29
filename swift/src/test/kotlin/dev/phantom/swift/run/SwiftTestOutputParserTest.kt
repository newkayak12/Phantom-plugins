// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.execution.testframework.sm.runner.GeneralIdBasedToSMTRunnerEventsConvertor
import com.intellij.execution.testframework.sm.runner.SMTestProxy
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.util.Disposer
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.ui.UIUtil
import dev.phantom.swift.SwiftToolchain
import dev.phantom.swift.simulator.SimulatorConfigurationType
import dev.phantom.swift.simulator.SimulatorRunConfiguration
import java.io.File
import java.nio.file.Files

class SwiftTestOutputParserTest : BasePlatformTestCase() {
  private fun recorded(name: String) = javaClass.getResource("/swifttest/$name")!!.readText()

  /** Feeds [output] through the run configuration's converter into a test tree, as the test runner console does. */
  private fun tree(output: String): SMTestProxy.SMRootTestProxy {
    val configuration = ConfigurationTypeUtil.findConfigurationType(SwiftPmConfigurationType::class.java).configurationFactories.single()
      .createTemplateConfiguration(project) as SwiftPmRunConfiguration
    val properties = SwiftTestConsoleProperties(configuration, DefaultRunExecutor.getRunExecutorInstance())
    val root = SMTestProxy.SMRootTestProxy()
    val processor = GeneralIdBasedToSMTRunnerEventsConvertor(project, root, SwiftTestConsoleProperties.FRAMEWORK)
    val converter = properties.createTestEventsConverter(SwiftTestConsoleProperties.FRAMEWORK, properties)
    converter.setProcessor(processor)
    processor.onStartTesting()
    output.lines().forEach { converter.process(it + "\n", ProcessOutputTypes.STDOUT) }
    converter.flushBufferOnProcessTermination(0)
    processor.onFinishTesting()
    UIUtil.dispatchAllInvocationEvents()
    converter.dispose()
    processor.dispose()
    Disposer.dispose(properties)
    return root
  }

  private fun SMTestProxy.find(name: String): SMTestProxy = allTests.single { it.name == name }

  fun testSwiftTestingRecorded() {
    val root = tree(recorded("swift-testing.txt"))
    assertTrue(root.find("freeTest()").isPassed)
    assertTrue(root.find("good()").isPassed)
    assertTrue(root.find("off()").isIgnored)
    val failed = root.find("Named display")
    assertTrue(failed.isDefect && !failed.isIgnored)
    val message = failed.errorMessage.orEmpty()
    assertTrue(message, message.contains("Expectation failed: add(2, 2) == 5"))
    assertTrue(message, message.contains("add(2, 2) → 4"))
    assertTrue(message, message.contains("STests.swift:5:39"))
  }

  fun testSwiftTestingWithMacSymbolsAndDoubleSpacing() {
    val start = String(Character.toChars(0x1007C8))
    val error = String(Character.toChars(0x100884))
    val detail = String(Character.toChars(0x100135))
    val root = tree(
      """
      $start  Test wrong() started.
      $error  Test wrong() recorded an issue at T.swift:4:22: Expectation failed
      $detail    add(1, 2) → 3
      $error  Test wrong() failed after 0.001 seconds with 1 issue.
      """.trimIndent(),
    )
    val failed = root.find("wrong()")
    assertTrue(failed.isDefect)
    assertTrue(failed.errorMessage.orEmpty().contains("\n  add(1, 2) → 3"))
  }

  fun testXcTestRecorded() {
    val root = tree(recorded("xctest.txt"))
    val suite = root.find("XTests")
    assertEquals(listOf("testAdd", "testFail", "testSkip"), suite.children.map { it.name })
    assertTrue(suite.find("testAdd").isPassed)
    assertEquals(1L, suite.find("testAdd").duration)
    val message = suite.find("testFail").errorMessage.orEmpty()
    assertTrue(message, message.contains("bad sum") && message.contains("XTests.swift:5"))
    assertTrue(suite.find("testSkip").isIgnored)
  }

  // xcodebuild test: Module.Class names, file:line failures, and parallel testing's result lines without a started line
  fun testXcodebuildTestRecorded() {
    val root = tree(recorded("xcodebuild-test.txt"))
    val suite = root.find("AppTests")
    assertTrue(suite.find("testExample").isPassed)
    val broken = suite.find("testBroken")
    assertEquals("swift-xctest://AppTests/AppTests/testBroken", broken.locationUrl)
    val message = broken.errorMessage.orEmpty()
    assertTrue(message, message.contains("broken") && message.contains("at /Users/dev/App/AppTests/AppTests.swift:14"))
    val parallel = root.find("ParallelTests")
    assertTrue(parallel.find("testOne").isPassed)
    assertTrue(parallel.find("testTwo").isDefect)
  }

  // Rerun Failed Tests: swift test --filter for SwiftPM, -only-testing for xcodebuild (XCTest names only)
  fun testRerunFilters() {
    val swiftPm = ConfigurationTypeUtil.findConfigurationType(SwiftPmConfigurationType::class.java).configurationFactories.single()
      .createTemplateConfiguration(project) as SwiftPmRunConfiguration
    val locations = listOf("swift-xctest://AppTests/AppTests/testBroken", "swift-xctest:///XTests/testFail", "swift-testing://wrong()")
    assertTrue(SwiftTestConsoleProperties.filterTo(swiftPm, locations))
    assertEquals("AppTests/testBroken$|XTests/testFail$|wrong\\(\\)", swiftPm.options.product)
    val simulator = ConfigurationTypeUtil.findConfigurationType(SimulatorConfigurationType::class.java).configurationFactories.single()
      .createTemplateConfiguration(project) as SimulatorRunConfiguration
    assertTrue(SwiftTestConsoleProperties.filterTo(simulator, locations))
    assertEquals("AppTests/AppTests/testBroken", simulator.options.onlyTesting)
    assertFalse(SwiftTestConsoleProperties.filterTo(simulator, listOf("swift-testing://wrong()")))
  }

  fun testLinuxXcTestNames() {
    val parser = SwiftTestOutputParser()
    val started = parser.parse("Test Case 'XTests.testAdd' started at 2026-12-22 13:08:30.124")
    assertTrue(started.toString(), started.any { "nodeId='xctest:XTests/testAdd'" in it && "name='testAdd'" in it })
    assertTrue(parser.parse("Test Case 'XTests.testAdd' passed (0.010 seconds)").any { "duration='10'" in it })
    assertTrue(parser.parse("Compiling plain output").isEmpty())
  }

  // The installed toolchain's real swift test output; skipped where swift is missing. Uses swift-testing only: the
  // Command Line Tools have no XCTest.
  fun testRealSwiftTest() {
    val swift = SwiftToolchain.find("swift", null) ?: return
    val dir = Files.createTempDirectory("swifttest").toFile()
    File(dir, "Package.swift").writeText(
      "// swift-tools-version: 6.0\nimport PackageDescription\n" +
        "let package = Package(name: \"Tiny\", targets: [.target(name: \"Tiny\"), .testTarget(name: \"TinyTests\", dependencies: [\"Tiny\"])])\n",
    )
    File(dir, "Sources/Tiny").mkdirs()
    File(dir, "Sources/Tiny/Tiny.swift").writeText("public func add(_ a: Int, _ b: Int) -> Int { a + b }\n")
    File(dir, "Tests/TinyTests").mkdirs()
    File(dir, "Tests/TinyTests/T.swift").writeText(
      "import Testing\n@testable import Tiny\n@Test func sums() { #expect(add(1, 2) == 3) }\n@Test func wrong() { #expect(add(1, 2) == 4) }\n",
    )
    val output = ExecUtil.execAndGetOutput(GeneralCommandLine(swift.path, "test").withWorkingDirectory(dir.toPath()), 600_000)
    // The test is about the tree, not the toolchain: a package that does not build (the Command Line Tools'
    // swift-testing macros failed once on a first build here) skips it
    if (!output.stdout.contains("Test run started")) return
    val root = tree(output.stdout)
    assertTrue(output.stdout, root.find("sums()").isPassed)
    assertTrue(output.stdout, root.find("wrong()").isDefect)
  }
}
