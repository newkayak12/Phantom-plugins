// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.execution.Executor
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.SimpleConfigurationType
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.icons.AllIcons
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.NotNullLazyValue
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import javax.swing.JComponent

class AndroidRunConfigurationType : SimpleConfigurationType(
  "PhantomAndroidApp",
  AndroidBundle.message("run.type.name"),
  AndroidBundle.message("run.type.description"),
  NotNullLazyValue.createValue { AllIcons.RunConfigurations.Application },
) {
  override fun createTemplateConfiguration(project: Project): RunConfiguration = AndroidRunConfiguration(project, this)
}

class AndroidRunOptions : RunConfigurationOptions() {
  var modulePath by string(":app")
  var variant by string("debug")
  var deviceSerial by string()
}

class AndroidRunConfiguration(project: Project, factory: ConfigurationFactory) :
  RunConfigurationBase<AndroidRunOptions>(project, factory, AndroidBundle.message("run.type.name")) {
  public override fun getOptions(): AndroidRunOptions = super.getOptions() as AndroidRunOptions

  override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = AndroidRunEditor()

  override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState =
    AndroidRunState(project, options.modulePath.orEmpty(), options.variant.orEmpty(), options.deviceSerial, executor)
}

class AndroidRunEditor : SettingsEditor<AndroidRunConfiguration>() {
  private val module = JBTextField()
  private val variant = JBTextField()
  private val device = JBTextField().apply { emptyText.text = AndroidBundle.message("run.device.any") }

  override fun resetEditorFrom(configuration: AndroidRunConfiguration) {
    module.text = configuration.options.modulePath.orEmpty()
    variant.text = configuration.options.variant.orEmpty()
    device.text = configuration.options.deviceSerial.orEmpty()
  }

  override fun applyEditorTo(configuration: AndroidRunConfiguration) {
    configuration.options.modulePath = module.text.trim()
    configuration.options.variant = variant.text.trim()
    configuration.options.deviceSerial = device.text.trim().ifEmpty { null }
  }

  override fun createEditor(): JComponent = FormBuilder.createFormBuilder()
    .addLabeledComponent(AndroidBundle.message("run.module"), module)
    .addLabeledComponent(AndroidBundle.message("run.variant"), variant)
    .addLabeledComponent(AndroidBundle.message("run.device"), device)
    .panel
}
