// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.Executor
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.testframework.TestConsoleProperties
import com.intellij.execution.testframework.actions.AbstractRerunFailedTestsAction
import com.intellij.execution.testframework.sm.SMCustomMessagesParsing
import com.intellij.execution.testframework.sm.runner.OutputToGeneralTestEventsConverter
import com.intellij.execution.testframework.sm.runner.SMTRunnerConsoleProperties
import com.intellij.execution.testframework.sm.runner.SMTestProxy
import com.intellij.execution.ui.ConsoleView
import com.intellij.openapi.module.Module
import com.intellij.openapi.util.Key
import dev.phantom.swift.simulator.SimulatorRunConfiguration
import dev.phantom.swift.simulator.XcodebuildOutputFilter
import jetbrains.buildServer.messages.serviceMessages.ServiceMessageVisitor

/**
 * The test tree of a `swift test` or `xcodebuild test` run, built from its console output by [SwiftTestOutputParser].
 * Rerun Failed Tests runs a copy of the configuration filtered to the failed tests.
 */
class SwiftTestConsoleProperties(configuration: RunConfiguration, executor: Executor) :
  SMTRunnerConsoleProperties(configuration, FRAMEWORK, executor),
  SMCustomMessagesParsing {
  init {
    isIdBasedTestTree = true
    // Failure lines (path:line: error:) and the "at path:line" of failure messages open the source
    addStackTraceFilter(XcodebuildOutputFilter(configuration.project))
  }

  override fun createTestEventsConverter(testFrameworkName: String, consoleProperties: TestConsoleProperties): OutputToGeneralTestEventsConverter =
    object : OutputToGeneralTestEventsConverter(testFrameworkName, consoleProperties) {
      private val parser = SwiftTestOutputParser()

      // Returning false keeps every line in the console as well
      override fun processServiceMessages(text: String, outputType: Key<*>, visitor: ServiceMessageVisitor): Boolean {
        for (message in parser.parse(text)) super.processServiceMessages(message, outputType, visitor)
        return false
      }
    }

  override fun createRerunFailedTestsAction(consoleView: ConsoleView): AbstractRerunFailedTestsAction =
    RerunFailedTests(consoleView, this)

  private class RerunFailedTests(consoleView: ConsoleView, properties: SwiftTestConsoleProperties) : AbstractRerunFailedTestsAction(consoleView) {
    init {
      init(properties)
    }

    override fun getRunProfile(environment: ExecutionEnvironment): MyRunProfile? {
      val locations = getFailedTests(environment.project).mapNotNull { (it as? SMTestProxy)?.locationUrl }
      val configuration = (myConsoleProperties.configuration as RunConfiguration).clone() as RunConfigurationBase<*>
      if (!filterTo(configuration, locations)) return null
      return object : MyRunProfile(configuration) {
        override fun getModules(): Array<Module> = Module.EMPTY_ARRAY

        override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState? = configuration.getState(executor, environment)
      }
    }
  }

  companion object {
    const val FRAMEWORK = "SwiftPM"

    /** Restricts [configuration] to the tests at [locations] (from [SwiftTestOutputParser]); false when none can be named. */
    internal fun filterTo(configuration: RunConfiguration, locations: List<String>): Boolean {
      when (configuration) {
        is SwiftPmRunConfiguration -> {
          val filters = locations.mapNotNull(::swiftPmFilter).distinct().ifEmpty { return false }
          configuration.options.product = filters.joinToString("|")
        }
        is SimulatorRunConfiguration -> {
          // xcodebuild needs the test target, which only XCTest's '-[Module.Class test]' names
          val tests = locations.mapNotNull { it.removePrefix(SwiftTestOutputParser.XCTEST_PROTOCOL).takeIf { id -> id != it && !id.startsWith("/") } }
          configuration.options.onlyTesting = tests.distinct().ifEmpty { return false }.joinToString(" ")
        }
        else -> return false
      }
      return true
    }

    // swift test --filter is a regular expression over "Module.Class/test"
    private fun swiftPmFilter(location: String): String? = when {
      location.startsWith(SwiftTestOutputParser.XCTEST_PROTOCOL) ->
        location.removePrefix(SwiftTestOutputParser.XCTEST_PROTOCOL).split('/').takeLast(2).joinToString("/") + "$"
      location.startsWith(SwiftTestOutputParser.SWIFT_TESTING_PROTOCOL) ->
        Regex("""[\\^$.|?*+()\[\]{}]""").replace(location.removePrefix(SwiftTestOutputParser.SWIFT_TESTING_PROTOCOL).removeSurrounding("\"")) { "\\" + it.value }
      else -> null
    }
  }
}
