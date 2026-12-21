// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.run

import com.google.gson.JsonParser
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.util.ExecUtil
import dev.phantom.swift.SwiftToolchain
import java.io.File

/** The products of a SwiftPM package, from `swift package describe --type json`, as vscode-swift reads them. */
object SwiftPackage {
  /** Runs swift, so only on a user action and not on the EDT. Empty when swift is missing or the manifest fails. */
  fun executableProducts(packageDir: File): List<String> {
    val swift = SwiftToolchain.find("swift") ?: return emptyList()
    val output = runCatching {
      ExecUtil.execAndGetOutput(GeneralCommandLine(swift.path, "package", "describe", "--type", "json").withWorkingDirectory(packageDir.toPath()), 60_000)
    }.getOrNull()?.takeIf { it.exitCode == 0 } ?: return emptyList()
    return parseExecutableProducts(output.stdout)
  }

  internal fun parseExecutableProducts(json: String): List<String> {
    val products = runCatching { JsonParser.parseString(json).asJsonObject.getAsJsonArray("products") }.getOrNull() ?: return emptyList()
    return products.map { it.asJsonObject }
      .filter { it.get("type")?.takeIf { type -> type.isJsonObject }?.asJsonObject?.has("executable") == true }
      .map { it.get("name").asString }
  }
}
