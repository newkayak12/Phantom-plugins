// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.openapi.util.Ref
import com.intellij.psi.PsiElement

/** swift run <product> for the executable target whose `@main` or main.swift is at the context. */
class SwiftPmRunConfigurationProducer : LazyRunConfigurationProducer<SwiftPmRunConfiguration>() {
  override fun getConfigurationFactory(): ConfigurationFactory = ConfigurationTypeUtil.findConfigurationType(SwiftPmConfigurationType::class.java)

  override fun setupConfigurationFromContext(
    configuration: SwiftPmRunConfiguration,
    context: ConfigurationContext,
    sourceElement: Ref<PsiElement>,
  ): Boolean {
    val target = context.psiLocation?.let(SwiftExecutableTargets::at) ?: return false
    configuration.options.command = SwiftPmCommand.RUN
    configuration.options.packageDirectory = target.packageDirectory.path
    configuration.options.product = target.name
    configuration.name = target.name
    return true
  }

  override fun isConfigurationFromContext(configuration: SwiftPmRunConfiguration, context: ConfigurationContext): Boolean {
    val target = context.psiLocation?.let(SwiftExecutableTargets::at) ?: return false
    return configuration.options.command == SwiftPmCommand.RUN &&
      configuration.packageDirectory() == target.packageDirectory.path &&
      configuration.options.product == target.name
  }
}
