// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import com.intellij.execution.Executor
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.testframework.TestConsoleProperties
import com.intellij.execution.testframework.sm.SMCustomMessagesParsing
import com.intellij.execution.testframework.sm.runner.OutputToGeneralTestEventsConverter
import com.intellij.execution.testframework.sm.runner.SMTRunnerConsoleProperties
import com.intellij.openapi.util.Key
import jetbrains.buildServer.messages.serviceMessages.ServiceMessageVisitor

/** The test tree of a `cargo test` run, built from its console output by [CargoTestOutputParser]. */
class CargoTestConsoleProperties(configuration: RunConfiguration, executor: Executor) :
  SMTRunnerConsoleProperties(configuration, FRAMEWORK, executor),
  SMCustomMessagesParsing {
  init {
    isIdBasedTestTree = true
  }

  override fun createTestEventsConverter(testFrameworkName: String, consoleProperties: TestConsoleProperties): OutputToGeneralTestEventsConverter =
    object : OutputToGeneralTestEventsConverter(testFrameworkName, consoleProperties) {
      private val parser = CargoTestOutputParser()

      // Returning false keeps every line in the console as well
      override fun processServiceMessages(text: String, outputType: Key<*>, visitor: ServiceMessageVisitor): Boolean {
        for (message in parser.parse(text)) super.processServiceMessages(message, outputType, visitor)
        return false
      }
    }

  companion object {
    const val FRAMEWORK = "Cargo"
  }
}
