// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.SimpleConfigurationType
import com.intellij.icons.AllIcons
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.NotNullLazyValue
import dev.phantom.rust.RustBundle

class CargoConfigurationType : SimpleConfigurationType(
  "PhantomCargo",
  RustBundle.message("run.type.name"),
  RustBundle.message("run.type.description"),
  NotNullLazyValue.createValue { AllIcons.RunConfigurations.Application },
) {
  override fun createTemplateConfiguration(project: Project): RunConfiguration = CargoRunConfiguration(project, this, "Cargo")

  override fun getOptionsClass(): Class<CargoRunConfigurationOptions> = CargoRunConfigurationOptions::class.java
}
