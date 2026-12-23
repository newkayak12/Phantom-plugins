// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.RunManager
import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.openapi.util.Ref
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import dev.phantom.swift.simulator.SimulatorConfigurationType
import dev.phantom.swift.simulator.SimulatorRunConfiguration

private fun testAt(context: ConfigurationContext): Triple<SwiftTestDeclaration, VirtualFile, Boolean>? {
  val element = context.psiLocation ?: return null
  val test = SwiftTestDeclarations.at(element) ?: return null
  val (owner, isPackage) = element.containingFile?.virtualFile?.let(SwiftTestDeclarations::owner) ?: return null
  return Triple(test, owner, isPackage)
}

/** swift test --filter for a test in a Swift package. */
class SwiftPmTestConfigurationProducer : LazyRunConfigurationProducer<SwiftPmRunConfiguration>() {
  override fun getConfigurationFactory(): ConfigurationFactory = ConfigurationTypeUtil.findConfigurationType(SwiftPmConfigurationType::class.java)

  override fun setupConfigurationFromContext(
    configuration: SwiftPmRunConfiguration,
    context: ConfigurationContext,
    sourceElement: Ref<PsiElement>,
  ): Boolean {
    val (test, dir) = testAt(context)?.takeIf { it.third } ?: return false
    configuration.options.command = SwiftPmCommand.TEST
    configuration.options.packageDirectory = dir.path
    configuration.options.product = test.swiftPmFilter
    configuration.name = test.displayName
    return true
  }

  override fun isConfigurationFromContext(configuration: SwiftPmRunConfiguration, context: ConfigurationContext): Boolean {
    val (test, dir) = testAt(context)?.takeIf { it.third } ?: return false
    return configuration.options.command == SwiftPmCommand.TEST &&
      configuration.packageDirectory() == dir.path &&
      configuration.options.product == test.swiftPmFilter
  }
}

/**
 * xcodebuild test -only-testing for a test in an Xcode project. The test target is taken to be the folder holding the
 * file, as Xcode lays out new test targets; the scheme and simulator come from an iOS Simulator configuration the
 * project already has, else the scheme is the project's name and the simulator is chosen when the run asks for it.
 */
class SimulatorTestConfigurationProducer : LazyRunConfigurationProducer<SimulatorRunConfiguration>() {
  override fun getConfigurationFactory(): ConfigurationFactory = ConfigurationTypeUtil.findConfigurationType(SimulatorConfigurationType::class.java)

  override fun setupConfigurationFromContext(
    configuration: SimulatorRunConfiguration,
    context: ConfigurationContext,
    sourceElement: Ref<PsiElement>,
  ): Boolean {
    val (test, container) = testAt(context)?.takeIf { !it.third } ?: return false
    val template = RunManager.getInstance(context.project).getConfigurationsList(configurationType)
      .filterIsInstance<SimulatorRunConfiguration>().firstOrNull { it.options.container.isNullOrBlank() || it.options.container == container.path }
    configuration.options.container = container.path
    configuration.options.scheme = template?.options?.scheme ?: container.nameWithoutExtension
    configuration.options.deviceUdid = template?.options?.deviceUdid
    configuration.options.physicalDevice = template?.options?.physicalDevice == true
    configuration.options.test = true
    configuration.options.onlyTesting = onlyTesting(context, test)
    configuration.name = test.displayName
    return true
  }

  override fun isConfigurationFromContext(configuration: SimulatorRunConfiguration, context: ConfigurationContext): Boolean {
    val (test, container) = testAt(context)?.takeIf { !it.third } ?: return false
    return configuration.options.test && configuration.options.container == container.path && configuration.options.onlyTesting == onlyTesting(context, test)
  }

  private fun onlyTesting(context: ConfigurationContext, test: SwiftTestDeclaration): String =
    test.onlyTesting(context.psiLocation?.containingFile?.virtualFile?.parent?.name.orEmpty())
}
