// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.SimpleConfigurationType
import com.intellij.icons.AllIcons
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.NotNullLazyValue
import dev.phantom.swift.SwiftBundle

class SwiftPmConfigurationType : SimpleConfigurationType(
  "PhantomSwiftPM",
  SwiftBundle.message("run.type.name"),
  SwiftBundle.message("run.type.description"),
  NotNullLazyValue.createValue { AllIcons.RunConfigurations.Application },
) {
  override fun createTemplateConfiguration(project: Project): RunConfiguration = SwiftPmRunConfiguration(project, this, "Swift")

  override fun getOptionsClass(): Class<SwiftPmRunConfigurationOptions> = SwiftPmRunConfigurationOptions::class.java
}
