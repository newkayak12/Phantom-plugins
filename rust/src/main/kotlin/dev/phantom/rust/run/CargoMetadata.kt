// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.rust.run

import com.google.gson.JsonParser
import com.intellij.execution.util.ExecUtil
import dev.phantom.rust.RustToolchain
import java.io.File

/** The packages of a Cargo workspace and their binaries, from `cargo metadata --format-version 1 --no-deps`. */
object CargoMetadata {
  data class Package(val name: String, val manifestPath: String, val binaries: List<String>)

  /** Runs cargo, so only on a user action and not on the EDT. Empty when cargo is missing or the manifest fails. */
  fun read(directory: File): List<Package> {
    val cargo = RustToolchain.find("cargo") ?: return emptyList()
    val commandLine = RustToolchain.commandLine(cargo).withParameters("metadata", "--format-version", "1", "--no-deps")
      .withWorkingDirectory(directory.toPath())
    val output = runCatching { ExecUtil.execAndGetOutput(commandLine, 60_000) }.getOrNull()?.takeIf { it.exitCode == 0 } ?: return emptyList()
    return parse(output.stdout)
  }

  internal fun parse(json: String): List<Package> {
    val packages = runCatching { JsonParser.parseString(json).asJsonObject.getAsJsonArray("packages") }.getOrNull() ?: return emptyList()
    return packages.map { it.asJsonObject }.map { pkg ->
      val binaries = pkg.getAsJsonArray("targets").orEmpty().map { it.asJsonObject }
        .filter { target -> target.getAsJsonArray("kind").orEmpty().any { it.asString == "bin" } }
        .map { it.get("name").asString }
      Package(pkg.get("name").asString, pkg.get("manifest_path")?.asString.orEmpty(), binaries)
    }
  }

  private fun com.google.gson.JsonArray?.orEmpty(): List<com.google.gson.JsonElement> = this?.toList().orEmpty()
}
