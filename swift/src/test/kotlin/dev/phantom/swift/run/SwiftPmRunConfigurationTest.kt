// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.util.ExecUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.swift.SwiftToolchain
import java.io.File
import java.nio.file.Files

class SwiftPmRunConfigurationTest : BasePlatformTestCase() {
  private fun configuration(command: SwiftPmCommand, product: String? = null, arguments: String? = null): SwiftPmRunConfiguration {
    val type = ConfigurationTypeUtil.findConfigurationType(SwiftPmConfigurationType::class.java)
    return (type.configurationFactories.single().createTemplateConfiguration(project) as SwiftPmRunConfiguration).apply {
      options.command = command
      options.product = product
      options.arguments = arguments
      options.packageDirectory = "/tmp/pkg"
    }
  }

  private fun SwiftPmRunConfiguration.parameters() = commandLine(File("/usr/bin/swift")).parametersList.list

  fun testCommandLines() {
    assertEquals(listOf("build"), configuration(SwiftPmCommand.BUILD).parameters())
    assertEquals(listOf("build", "--product", "Hello", "-c", "release"), configuration(SwiftPmCommand.BUILD, "Hello", "-c release").parameters())
    assertEquals(listOf("run", "Hello", "a b"), configuration(SwiftPmCommand.RUN, "Hello", "\"a b\"").parameters())
    assertEquals(listOf("test", "--filter", "HelloTests"), configuration(SwiftPmCommand.TEST, "HelloTests").parameters())
    assertEquals("/tmp/pkg", configuration(SwiftPmCommand.TEST).commandLine(File("swift")).workingDirectory.toString())
  }

  fun testExecutableProductsFromDescribe() {
    val json = """{"products": [{"name": "Hello", "type": {"executable": null}}, {"name": "Lib", "type": {"library": ["automatic"]}}]}"""
    assertEquals(listOf("Hello"), SwiftPackage.parseExecutableProducts(json))
    assertEquals(emptyList<String>(), SwiftPackage.parseExecutableProducts("not json"))
  }

  // With the installed toolchain, as on a developer's Mac; skipped where swift is missing (CI on Linux without it)
  fun testRealPackageBuildsAndRuns() {
    val swift = SwiftToolchain.find("swift", null) ?: return
    val dir = Files.createTempDirectory("swiftpm").toFile()
    File(dir, "Package.swift").writeText(
      "// swift-tools-version: 5.9\nimport PackageDescription\nlet package = Package(name: \"Hello\", targets: [.executableTarget(name: \"Hello\")])\n",
    )
    File(dir, "Sources/Hello").mkdirs()
    File(dir, "Sources/Hello/main.swift").writeText("print(\"hello from swift\")\n")
    assertEquals(listOf("Hello"), SwiftPackage.executableProducts(dir))

    val run = configuration(SwiftPmCommand.RUN, "Hello").apply { options.packageDirectory = dir.path }
    run.checkConfiguration()
    val output = ExecUtil.execAndGetOutput(run.commandLine(swift), 300_000)
    assertEquals(output.stderr, 0, output.exitCode)
    assertTrue(output.stdout, output.stdout.contains("hello from swift"))
  }

  fun testMissingPackageIsAnError() {
    assertThrows(Exception::class.java) { configuration(SwiftPmCommand.BUILD).apply { options.packageDirectory = "/nonexistent" }.checkConfiguration() }
  }
}
