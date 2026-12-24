// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust

import junit.framework.TestCase
import java.io.File
import java.nio.file.Files

class RustToolchainTest : TestCase() {
  private fun tool(dir: File, name: String) = File(dir, name).apply {
    dir.mkdirs()
    writeText("#!/bin/sh\n")
    setExecutable(true)
  }

  fun testSettingsDirectoryThenCargoBinThenPath() {
    val settings = Files.createTempDirectory("settings").toFile()
    val cargoBin = Files.createTempDirectory("cargo-bin").toFile()
    val onPath = File("/usr/bin/rust-analyzer")
    tool(cargoBin, "rust-analyzer")

    // The settings directory wins, and a tool missing there is missing: it does not fall back to another toolchain
    assertNull(RustToolchain.find("rust-analyzer", settings.path, cargoBin) { onPath })
    val fromSettings = tool(settings, "rust-analyzer")
    assertEquals(fromSettings, RustToolchain.find("rust-analyzer", settings.path, cargoBin) { onPath })

    assertEquals(File(cargoBin, "rust-analyzer"), RustToolchain.find("rust-analyzer", null, cargoBin) { onPath })
    assertEquals(onPath, RustToolchain.find("cargo", " ", cargoBin) { onPath })
    assertNull(RustToolchain.find("cargo", null, cargoBin) { null })
  }

  // rustup's proxy for a component that is not installed is executable, prints an error and exits with 1
  fun testAProxyWithoutItsComponentDoesNotRun() {
    val cargoBin = Files.createTempDirectory("cargo-bin").toFile()
    val proxy = tool(cargoBin, "rust-analyzer").apply { writeText("#!/bin/sh\necho \"error: Unknown binary\" >&2\nexit 1\n") }
    val installed = tool(Files.createTempDirectory("path").toFile(), "rust-analyzer")
    assertEquals(listOf(proxy, installed), RustToolchain.candidates("rust-analyzer", null, cargoBin) { listOf(proxy, installed) })
    assertFalse(RustToolchain.runs(proxy, null))
    assertTrue(RustToolchain.runs(installed, null))
  }

  fun testCommandLinePutsTheToolDirectoryFirstOnPath() {
    val cargoBin = Files.createTempDirectory("cargo-bin").toFile()
    val path = RustToolchain.commandLine(tool(cargoBin, "cargo")).environment["PATH"].orEmpty()
    assertTrue(path, path.startsWith(cargoBin.path + File.pathSeparator))
  }

  fun testLinkedManifestsOnlyWithoutARootManifest() {
    val root = Files.createTempDirectory("projects")
    fun manifest(path: String) = root.resolve(path).also { Files.createDirectories(it.parent) }.also { Files.writeString(it, "[package]\n") }
    val deep = manifest("apps/server/Cargo.toml")
    manifest("apps/server/crates/inner/Cargo.toml")
    manifest("apps/server/target/x/Cargo.toml")
    val shallow = manifest("cli/Cargo.toml")
    manifest(".hidden/Cargo.toml")
    assertEquals(listOf(deep.toString(), shallow.toString()), CargoProjects.linkedManifests(root))

    manifest("Cargo.toml")
    assertEquals(emptyList<String>(), CargoProjects.linkedManifests(root))
  }

  fun testBinaryPaths() {
    val manifest = """
      [package]
      name = "app"
      [[bin]]
      name = "custom"
      path = "./src/main.rs"
      [[bin]] # without a path cargo looks in src/bin
      name = "tool"
      [[bin]]
      path = 'src/cli/entry.rs' # path first
      name = 'cli'
      [lib]
      name = "core"
      path = "src/core.rs"
    """.trimIndent()
    assertEquals(mapOf("src/main.rs" to "custom", "src/cli/entry.rs" to "cli"), CargoProjects.binaryPaths(manifest))
  }

  fun testPackageName() {
    assertEquals("hello-world", CargoProjects.packageName("[package]\nname = \"hello-world\"\nversion = \"0.1.0\"\n"))
    assertEquals("app", CargoProjects.packageName("[workspace]\nmembers = []\n\n[package]\n  name='app'\n[dependencies]\nname = \"x\"\n"))
    assertNull(CargoProjects.packageName("[workspace]\nmembers = [\"a\"]\n"))
    assertNull(CargoProjects.packageName("[package]\nversion = \"1\"\n[bin]\nname = \"x\"\n"))
  }
}
