// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.util.ExecUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.rust.RustToolchain
import java.io.File
import java.nio.file.Files

class CargoRunConfigurationTest : BasePlatformTestCase() {
  private fun configuration(command: CargoCommand, setup: CargoRunConfigurationOptions.() -> Unit = {}): CargoRunConfiguration {
    val type = ConfigurationTypeUtil.findConfigurationType(CargoConfigurationType::class.java)
    return (type.configurationFactories.single().createTemplateConfiguration(project) as CargoRunConfiguration).apply {
      options.command = command
      options.directory = "/tmp/crate"
      options.setup()
    }
  }

  private fun CargoRunConfiguration.parameters() = commandLine(File("/usr/bin/cargo")).parametersList.list

  fun testCommandLines() {
    assertEquals(listOf("build"), configuration(CargoCommand.BUILD).parameters())
    assertEquals(
      listOf("build", "--package", "app", "--bin", "tool", "--release"),
      configuration(CargoCommand.BUILD) { packageName = "app"; bin = "tool"; arguments = "--release" }.parameters(),
    )
    assertEquals(listOf("run", "--bin", "tool", "--", "a b"), configuration(CargoCommand.RUN) { bin = "tool"; arguments = "-- \"a b\"" }.parameters())
    // The filter is cargo test's TESTNAME; the binary of a run configuration does not narrow tests
    assertEquals(
      listOf("test", "tests::it_works", "--", "--nocapture"),
      configuration(CargoCommand.TEST) { bin = "tool"; testFilter = "tests::it_works"; arguments = "-- --nocapture" }.parameters(),
    )
    assertEquals("/tmp/crate", configuration(CargoCommand.TEST).commandLine(File("cargo")).workingDirectory.toString())
  }

  fun testMissingManifestIsAnError() {
    assertThrows(Exception::class.java) { configuration(CargoCommand.BUILD) { directory = "/nonexistent" }.checkConfiguration() }
  }

  fun testMetadataPackagesAndBinaries() {
    val json = """
      {"packages": [
        {"name": "app", "manifest_path": "/w/app/Cargo.toml", "targets": [
          {"kind": ["bin"], "name": "app"}, {"kind": ["bin"], "name": "tool"}, {"kind": ["lib"], "name": "app"},
          {"kind": ["test"], "name": "integration"}]},
        {"name": "core", "manifest_path": "/w/core/Cargo.toml", "targets": [{"kind": ["lib"], "name": "core"}]}
      ], "workspace_members": []}
    """.trimIndent()
    assertEquals(
      listOf(CargoMetadata.Package("app", "/w/app/Cargo.toml", listOf("app", "tool")), CargoMetadata.Package("core", "/w/core/Cargo.toml", emptyList())),
      CargoMetadata.parse(json),
    )
    assertEquals(emptyList<CargoMetadata.Package>(), CargoMetadata.parse("not json"))
  }

  // With the installed toolchain, as on a developer's machine; skipped where cargo is missing (CI without Rust)
  fun testRealPackageBuildsAndRuns() {
    val cargo = RustToolchain.find("cargo", null, File(System.getProperty("user.home"), ".cargo/bin")) { null } ?: return
    val dir = Files.createTempDirectory("cargo").toFile()
    File(dir, "Cargo.toml").writeText("[package]\nname = \"hello\"\nversion = \"0.1.0\"\nedition = \"2021\"\n")
    File(dir, "src").mkdirs()
    File(dir, "src/main.rs").writeText("fn main() { println!(\"hello from cargo\"); }\n")
    assertEquals(listOf("hello"), CargoMetadata.read(dir).single().binaries)

    val run = configuration(CargoCommand.RUN) { directory = dir.path; bin = "hello" }
    run.checkConfiguration()
    val output = ExecUtil.execAndGetOutput(run.commandLine(cargo), 300_000)
    assertEquals(output.stderr, 0, output.exitCode)
    assertTrue(output.stdout, output.stdout.contains("hello from cargo"))
  }

  // cargo names each test binary on stderr and the tests report on stdout; the test tree needs them in one ordered stream
  fun testRealTestRunKeepsBinariesAndTestsInOrder() {
    val cargo = RustToolchain.find("cargo", null, File(System.getProperty("user.home"), ".cargo/bin")) { null } ?: return
    val dir = Files.createTempDirectory("cargo").toFile()
    File(dir, "Cargo.toml").writeText("[package]\nname = \"hello\"\nversion = \"0.1.0\"\nedition = \"2021\"\n")
    File(dir, "src").mkdirs()
    File(dir, "src/lib.rs").writeText("#[test]\nfn inner() {}\n")
    File(dir, "tests").mkdirs()
    File(dir, "tests/api.rs").writeText("#[test]\nfn outer() {}\n")
    val output = ExecUtil.execAndGetOutput(configuration(CargoCommand.TEST) { directory = dir.path }.commandLine(cargo), 300_000)
    assertEquals(output.stdout, 0, output.exitCode)
    val parser = CargoTestOutputParser()
    val messages = output.stdout.lines().flatMap(parser::parse).filter { it.contains("testStarted") || it.contains("testSuiteStarted") }
    val names = messages.map { it.substringAfter("name='").substringBefore("'") }
    assertEquals(listOf("src/lib.rs", "inner", "tests/api.rs", "outer", "hello"), names)
  }
}
