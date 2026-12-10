// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.terminal.java.backend

import com.intellij.platform.eel.provider.asEelPath
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.jetbrains.plugins.terminal.startup.MutableShellExecOptionsImpl
import org.jetbrains.plugins.terminal.startup.ShellExecCommandImpl
import java.nio.file.Path

class JavaTerminalSettingsReloadTest : BasePlatformTestCase() {
  /** The notifier collects workspace model events only once a terminal has started in the project. */
  fun testNotifierStartsWithTheFirstTerminal() {
    val notifier = JavaTerminalSettingsReloadNotifier.getInstance(project)
    assertFalse(notifier.isSubscribed)

    fun startTerminal() = JdkCustomizer().customizeExecOptions(
      project,
      MutableShellExecOptionsImpl(ShellExecCommandImpl(listOf("sh")), Path.of(System.getProperty("java.io.tmpdir")).asEelPath(), HashMap(), false,
                                  JdkCustomizer::class.java),
    )
    startTerminal()
    assertTrue(notifier.isSubscribed)

    // a second terminal subscribes nothing more
    startTerminal()
    assertTrue(notifier.isSubscribed)
  }
}
