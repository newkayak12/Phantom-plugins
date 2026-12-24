// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.openapi.util.Ref
import com.intellij.psi.PsiElement
import com.intellij.util.execution.ParametersListUtil

private fun cargoFactory(): ConfigurationFactory = ConfigurationTypeUtil.findConfigurationType(CargoConfigurationType::class.java)

/** cargo run --bin <name> for the `fn main` at the context. */
class CargoRunConfigurationProducer : LazyRunConfigurationProducer<CargoRunConfiguration>() {
  override fun getConfigurationFactory(): ConfigurationFactory = cargoFactory()

  override fun setupConfigurationFromContext(configuration: CargoRunConfiguration, context: ConfigurationContext, sourceElement: Ref<PsiElement>): Boolean {
    val binary = context.psiLocation?.let(RustRunTargets::binaryAt) ?: return false
    configuration.options.command = CargoCommand.RUN
    configuration.options.directory = binary.directory.path
    configuration.options.bin = binary.name
    configuration.name = binary.name
    return true
  }

  override fun isConfigurationFromContext(configuration: CargoRunConfiguration, context: ConfigurationContext): Boolean {
    val binary = context.psiLocation?.let(RustRunTargets::binaryAt) ?: return false
    return configuration.options.command == CargoCommand.RUN && configuration.directory() == binary.directory.path && configuration.options.bin == binary.name
  }
}

/** cargo test <path> for the #[test] function or test module at the context. */
class CargoTestConfigurationProducer : LazyRunConfigurationProducer<CargoRunConfiguration>() {
  override fun getConfigurationFactory(): ConfigurationFactory = cargoFactory()

  override fun setupConfigurationFromContext(configuration: CargoRunConfiguration, context: ConfigurationContext, sourceElement: Ref<PsiElement>): Boolean {
    val test = context.psiLocation?.let(RustRunTargets::testAt) ?: return false
    configuration.options.command = CargoCommand.TEST
    configuration.options.directory = test.directory.path
    configuration.options.testFilter = test.filter
    if (test.exact) configuration.options.arguments = withExact(configuration.options.arguments.orEmpty())
    configuration.name = test.path
    return true
  }

  override fun isConfigurationFromContext(configuration: CargoRunConfiguration, context: ConfigurationContext): Boolean {
    val test = context.psiLocation?.let(RustRunTargets::testAt) ?: return false
    return configuration.options.command == CargoCommand.TEST && configuration.directory() == test.directory.path && configuration.options.testFilter == test.filter
  }

  // --exact is an option of the test binary, so it goes after `--`; the template may already have arguments
  private fun withExact(arguments: String): String =
    if ("--" in ParametersListUtil.parse(arguments)) "$arguments --exact" else "$arguments -- --exact".trim()
}
