// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.runners.ExecutionEnvironmentBuilder
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.util.SystemInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.swift.SwiftBundle
import dev.phantom.swift.debug.SimulatorDapDescriptor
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
    val bin = fakeXcode()
    val log = File(bin, "log")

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
    assertEquals("xcrun simctl bootstatus UDID-1 -b", steps[2])
    assertTrue(steps[3], steps[3].startsWith("xcrun simctl install UDID-1 ") && steps[3].endsWith("/My App.app"))
    assertEquals("open -a ${bin.path}/Xcode.app/Contents/Developer/../Applications/DeviceHub.app devices://device/open?id=UDID-1", steps[4])
    assertEquals("xcrun simctl launch --console-pty --terminate-running-process UDID-1 dev.example.app", steps[5])
  }

  private fun fakeXcode(deviceHub: Boolean = true): File {
    val bin = Files.createTempDirectory("fakexcode").toFile()
    for (name in listOf("xcodebuild", "xcrun", "lldb-dap", "xcode-select", "open")) {
      File(bin, name).apply { writeText(SimulatorRunConfigurationTest::class.java.getResource("/fakexcode/" + name)!!.readText()); setExecutable(true) }
    }
    val developer = File(bin, "Xcode.app/Contents/Developer").apply { mkdirs() }
    val viewer = if (deviceHub) File(developer.parentFile, "Applications/DeviceHub.app") else File(developer, "Applications/Simulator.app")
    viewer.mkdirs()
    return bin
  }

  // Debug is offered only when the app is launched, and the platform's runner keeps Run
  fun testOnlyALaunchIsDebugged() {
    assertFalse(configuration(null).canRun(DefaultRunExecutor.EXECUTOR_ID))
    assertEquals(SystemInfo.isMac, configuration(null).canRun(DefaultDebugExecutor.EXECUTOR_ID))
    assertFalse(configuration(null).apply { options.buildOnly = true }.canRun(DefaultDebugExecutor.EXECUTOR_ID))
  }

  // The debug session attaches lldb-dap through the LLDB commands file that the script writes, as LSP4IJ reads these
  // arguments before the script has the app's process id
  fun testDebugAttachesThroughTheCommandsFile() {
    // Off macOS no runner takes Debug (canRun), so the environment builder has none to build with
    if (!SystemInfo.isMac) return
    val run = configuration(null)
    val environment = ExecutionEnvironmentBuilder.create(project, DefaultDebugExecutor.getDebugExecutorInstance(), run).build()
    val descriptor = run.debugAdapterServer!!.factory.createDebugAdapterDescriptor(run.options, environment) as SimulatorDapDescriptor
    val parameters = descriptor.dapParameters
    assertEquals("attach", parameters["request"])
    assertEquals("swift", parameters["type"])
    val commands = parameters["attachCommands"] as List<*>
    assertEquals(1, commands.size)
    assertTrue(commands[0].toString(), commands[0].toString().startsWith("command source -s 1 \"") && commands[0].toString().endsWith(".lldb\""))
    assertTrue(descriptor.isServerStartedForAttach)
  }

  // Debug launches the app waiting for the debugger, writes the attach command with simctl's process id, and execs
  // lldb-dap on stdout; the build and the app's console go to stderr, which the debug console shows
  fun testDebugLaunchesWaitingAndExecsLldbDap() {
    if (!SystemInfo.isMac) return
    val bin = fakeXcode(deviceHub = false)
    val log = File(bin, "log")
    val commands = File(bin, "attach.lldb")
    val commandLine = configuration("/work/App.xcodeproj").commandLine(listOf(File(bin, "lldb-dap").path, commands.path))
      .withWorkingDirectory(Files.createTempDirectory("iosproject"))
      .withEnvironment(mapOf("PATH" to bin.path + ":/usr/bin:/bin", "FAKE_XCODE_LOG" to log.path))
    val output = ExecUtil.execAndGetOutput(commandLine, 60_000)
    assertEquals(output.stderr, 0, output.exitCode)
    assertEquals("lldb-dap started", output.stdout.trim())
    assertTrue(output.stderr, output.stderr.contains("app console line"))
    assertEquals("process attach --pid 4321", commands.readText().trim())
    val steps = log.readLines()
    assertEquals("open -a ${bin.path}/Xcode.app/Contents/Developer/Applications/Simulator.app --args -CurrentDeviceUDID UDID-1", steps[4])
    assertEquals("xcrun simctl launch --wait-for-debugger --console-pty --terminate-running-process UDID-1 dev.example.app", steps.last())
  }

  // Test runs xcodebuild test with the -only-testing values and nothing else; Debug is not offered
  fun testTestRunsXcodebuildTest() {
    assertFalse(configuration(null).apply { options.test = true }.canRun(DefaultDebugExecutor.EXECUTOR_ID))
    if (!SystemInfo.isMac) return
    val bin = fakeXcode()
    val log = File(bin, "log")
    val commandLine = configuration("/work/App.xcodeproj").apply {
      options.test = true
      options.onlyTesting = "AppTests/MathTests/testAdd  AppTests/Other"
    }.commandLine()
      .withWorkingDirectory(Files.createTempDirectory("iosproject"))
      .withEnvironment(mapOf("PATH" to bin.path + ":/usr/bin:/bin", "FAKE_XCODE_LOG" to log.path))
    val output = ExecUtil.execAndGetOutput(commandLine, 60_000)
    assertEquals(output.stderr, 0, output.exitCode)
    val steps = log.readLines()
    assertEquals(steps.toString(), 1, steps.size)
    assertTrue(
      steps[0],
      steps[0].startsWith(
        "xcodebuild -project /work/App.xcodeproj -scheme My App -only-testing:AppTests/MathTests/testAdd -only-testing:AppTests/Other " +
          "-destination platform=iOS Simulator,id=UDID-1 -derivedDataPath ",
      ),
    )
    assertTrue(steps[0], steps[0].endsWith(" test"))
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

  private fun runOnDevice(debug: List<String> = emptyList()) =
    configuration("/work/App.xcodeproj").apply { options.physicalDevice = true }.commandLine(debug)
      .withWorkingDirectory(Files.createTempDirectory("iosproject"))

  fun testLibrarySchemeReportsNoAppBeforeInstallingOnDevice() {
    if (!SystemInfo.isMac) return
    val bin = fakeXcode()
    val log = File(bin, "log")
    val environment = mapOf("PATH" to bin.path + ":/usr/bin:/bin", "FAKE_XCODE_LOG" to log.path, "FAKE_XCODEBUILD_LIBRARY" to "1")
    val output = ExecUtil.execAndGetOutput(runOnDevice().withEnvironment(environment), 60_000)
    assertEquals(1, output.exitCode)
    assertEquals(SwiftBundle.message("simulator.error.noApp", "My App"), output.stderr.trim())
    val steps = log.readLines()
    assertEquals(2, steps.size)
    assertTrue(steps[0], steps[0].endsWith(" build -allowProvisioningUpdates"))
    assertTrue(steps[1], steps[1].endsWith(" -showBuildSettings"))
  }

  fun testInstallFailureReportsStageAndStopsBeforeLaunch() {
    if (!SystemInfo.isMac) return
    val bin = fakeXcode()
    val log = File(bin, "log")
    val environment = mapOf("PATH" to bin.path + ":/usr/bin:/bin", "FAKE_XCODE_LOG" to log.path, "FAKE_XCRUN_INSTALL_ERROR" to "1")
    val output = ExecUtil.execAndGetOutput(runOnDevice().withEnvironment(environment), 60_000)
    assertEquals(42, output.exitCode)
    assertEquals(listOf("installation rejected", SwiftBundle.message("simulator.error.install")), output.stderr.trim().lines())
    assertTrue(log.readLines().last().startsWith("xcrun devicectl device install app "))
  }

  fun testFindsNestedContainerOnlyWhenUnambiguous() {
    val root = Files.createTempDirectory("iosproject").toFile()
    try {
      val app = File(root, "ios/App.xcodeproj").apply { mkdirs() }
      assertEquals(app, SimulatorSchemes.findContainer(root))
      File(root, "ios/Other.xcodeproj").mkdirs()
      assertNull(SimulatorSchemes.findContainer(root))
      val workspace = File(root, "ios/Apps.xcworkspace").apply { mkdirs() }
      assertEquals(workspace, SimulatorSchemes.findContainer(root))
    }
    finally {
      root.deleteRecursively()
    }
  }

  fun testOnlyAUniqueKnownAppSchemeIsSuggested() {
    val container = Files.createTempDirectory("xcodeproject").toFile()
    try {
      val schemes = File(container, "xcshareddata/xcschemes").apply { mkdirs() }
      for ((name, product) in mapOf("App" to "App.app", "Kit" to "Kit.framework")) {
        File(schemes, "$name.xcscheme").writeText(
          """<Scheme><BuildAction><BuildActionEntries><BuildActionEntry>
            |<BuildableReference BuildableName="$product"/>
            |</BuildActionEntry></BuildActionEntries></BuildAction></Scheme>""".trimMargin(),
        )
      }
      val products = listOf("Kit", "App", "Generated").associateWith { SimulatorSchemes.product(container, it) }
      assertEquals(SimulatorSchemes.Product.NON_APP, products["Kit"])
      assertEquals(SimulatorSchemes.Product.UNKNOWN, products["Generated"])
      assertEquals("App", SimulatorSchemes.defaultScheme(products))
      assertNull(SimulatorSchemes.defaultScheme(products + ("Other" to SimulatorSchemes.Product.APP)))
      assertNull(SimulatorSchemes.defaultScheme(products - "App"))
    }
    finally {
      container.deleteRecursively()
    }
  }

  // A device is built for its id with automatic signing allowed to update profiles, installed and launched through
  // devicectl with its console in the run console; nothing touches the simulator
  fun testRunsOnADevice() {
    if (!SystemInfo.isMac) return
    val bin = fakeXcode()
    val log = File(bin, "log")
    val output = ExecUtil.execAndGetOutput(
      runOnDevice().withEnvironment(mapOf("PATH" to bin.path + ":/usr/bin:/bin", "FAKE_XCODE_LOG" to log.path)),
      60_000,
    )
    assertEquals(output.stderr, 0, output.exitCode)
    assertTrue(output.stdout, output.stdout.contains("device console line"))
    val steps = log.readLines()
    assertTrue(steps[0], steps[0].startsWith("xcodebuild -project /work/App.xcodeproj -scheme My App -destination id=UDID-1 "))
    assertTrue(steps[0], steps[0].endsWith(" build -allowProvisioningUpdates"))
    assertTrue(steps[1], steps[1].endsWith(" -showBuildSettings"))
    assertTrue(steps[2], steps[2].startsWith("xcrun devicectl device install app --device UDID-1 ") && steps[2].endsWith("/My App.app"))
    assertEquals("xcrun devicectl device process launch --device UDID-1 --console --terminate-existing dev.example.app", steps[3])
    assertEquals(steps.toString(), 4, steps.size)
  }

  // A devicectl without --console still launches the app and says why its output is missing
  fun testDeviceWithoutConsoleSaysSo() {
    if (!SystemInfo.isMac) return
    val bin = fakeXcode()
    val log = File(bin, "log")
    val environment = mapOf("PATH" to bin.path + ":/usr/bin:/bin", "FAKE_XCODE_LOG" to log.path, "FAKE_DEVICECTL_NO_CONSOLE" to "1")
    val output = ExecUtil.execAndGetOutput(runOnDevice().withEnvironment(environment), 60_000)
    assertEquals(output.stderr, 0, output.exitCode)
    assertTrue(output.stderr, output.stderr.contains(SwiftBundle.message("device.noConsole")))
    assertEquals("xcrun devicectl device process launch --device UDID-1 --terminate-existing dev.example.app", log.readLines().last())
  }

  // A signing failure stops the run and points to Signing & Capabilities in Xcode, where signing is set up
  fun testDeviceSigningErrorPointsToXcode() {
    if (!SystemInfo.isMac) return
    val bin = fakeXcode()
    val log = File(bin, "log")
    val environment = mapOf("PATH" to bin.path + ":/usr/bin:/bin", "FAKE_XCODE_LOG" to log.path, "FAKE_XCODEBUILD_SIGNING_ERROR" to "1")
    val output = ExecUtil.execAndGetOutput(runOnDevice().withEnvironment(environment), 60_000)
    assertEquals(65, output.exitCode)
    assertTrue(output.stdout, output.stdout.contains("requires a development team"))
    assertTrue(output.stderr, output.stderr.contains(SwiftBundle.message("device.error.signing")))
    assertEquals(1, log.readLines().size)
  }

  // Debug on a device launches the app stopped, then lldb-dap selects the device and attaches to devicectl's process id
  fun testDeviceDebugAttachesThroughLldbDeviceCommands() {
    if (!SystemInfo.isMac) return
    val bin = fakeXcode()
    val log = File(bin, "log")
    val commands = File(bin, "attach.lldb")
    val commandLine = runOnDevice(listOf(File(bin, "lldb-dap").path, commands.path))
      .withEnvironment(mapOf("PATH" to bin.path + ":/usr/bin:/bin", "FAKE_XCODE_LOG" to log.path))
    val output = ExecUtil.execAndGetOutput(commandLine, 60_000)
    assertEquals(output.stderr, 0, output.exitCode)
    assertEquals("lldb-dap started", output.stdout.trim())
    val lines = commands.readLines()
    assertTrue(lines[0], lines[0].startsWith("target create \"") && lines[0].endsWith("/My App.app\""))
    assertEquals(listOf("device select UDID-1", "device process attach --pid 5678"), lines.drop(1))
    val launch = log.readLines().last()
    assertTrue(launch, launch.startsWith("xcrun devicectl device process launch --device UDID-1 --start-stopped --terminate-existing --json-output "))
    assertTrue(launch, launch.endsWith(" dev.example.app"))
  }
}
