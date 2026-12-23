// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.util.SystemInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.io.File
import java.nio.file.Files

class SimulatorRunConfigurationTest : BasePlatformTestCase() {
  private fun configuration(container: String?) =
    (ConfigurationTypeUtil.findConfigurationType(SimulatorConfigurationType::class.java).configurationFactories.single()
      .createTemplateConfiguration(project) as SimulatorRunConfiguration).apply {
      options.scheme = "My App"
      options.deviceUdid = "UDID-1"
      options.container = container
    }

  fun testIncompleteConfigurationIsAnError() {
    assertThrows(Exception::class.java) { configuration(null).apply { options.scheme = null }.checkConfiguration() }
    assertThrows(Exception::class.java) { configuration(null).apply { options.deviceUdid = null }.checkConfiguration() }
  }

  // The script's steps against stand-ins for xcodebuild and xcrun on the PATH (a Mac without Xcode cannot run the real
  // ones): build for the simulator, boot, install the built .app and launch its bundle id with the console attached
  fun testBuildsInstallsAndLaunches() {
    if (!SystemInfo.isMac) return
    val bin = Files.createTempDirectory("fakexcode").toFile()
    val log = File(bin, "log")
    for (name in listOf("xcodebuild", "xcrun")) {
      File(bin, name).apply { writeText(SimulatorRunConfigurationTest::class.java.getResource("/fakexcode/" + name)!!.readText()); setExecutable(true) }
    }

    // Another scheme's app built earlier into the same derived data, listed before "My App.app"
    val projectDir = Files.createTempDirectory("iosproject")
    File(projectDir.toFile(), ".build/phantom-xcode/Build/Products/Debug-iphonesimulator/Another.app").mkdirs()
    val commandLine = configuration("/work/App.xcodeproj").commandLine()
      .withWorkingDirectory(projectDir)
      .withEnvironment(mapOf("PATH" to bin.path + ":/usr/bin:/bin", "FAKE_XCODE_LOG" to log.path))
    val output = ExecUtil.execAndGetOutput(commandLine, 60_000)
    assertEquals(output.stderr, 0, output.exitCode)
    assertTrue(output.stdout.contains("app console line"))
    val steps = log.readLines()
    assertTrue(steps[0], steps[0].startsWith("xcodebuild -project /work/App.xcodeproj -scheme My App -destination platform=iOS Simulator,id=UDID-1"))
    assertTrue(steps[0], steps[0].endsWith(" build"))
    assertTrue(steps[1], steps[1].endsWith(" -showBuildSettings"))
    assertEquals("xcrun simctl boot UDID-1", steps[2])
    assertTrue(steps[3], steps[3].startsWith("xcrun simctl install UDID-1 ") && steps[3].endsWith("/My App.app"))
    assertEquals("xcrun simctl launch --console-pty --terminate-running-process UDID-1 dev.example.app", steps[4])
  }

  // Build only stops after xcodebuild build: nothing is booted, installed or launched
  fun testBuildOnlyStopsAfterTheBuild() {
    if (!SystemInfo.isMac) return
    val bin = Files.createTempDirectory("fakexcode").toFile()
    val log = File(bin, "log")
    for (name in listOf("xcodebuild", "xcrun")) {
      File(bin, name).apply { writeText(SimulatorRunConfigurationTest::class.java.getResource("/fakexcode/" + name)!!.readText()); setExecutable(true) }
    }
    val commandLine = configuration("/work/App.xcodeproj").apply { options.buildOnly = true }.commandLine()
      .withWorkingDirectory(Files.createTempDirectory("iosproject"))
      .withEnvironment(mapOf("PATH" to bin.path + ":/usr/bin:/bin", "FAKE_XCODE_LOG" to log.path))
    val output = ExecUtil.execAndGetOutput(commandLine, 60_000)
    assertEquals(output.stderr, 0, output.exitCode)
    val steps = log.readLines()
    assertEquals(steps.toString(), 1, steps.size)
    assertTrue(steps[0], steps[0].endsWith(" build"))
  }
}
