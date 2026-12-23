// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.google.gson.JsonParser
import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.util.ExecUtil
import dev.phantom.swift.SwiftBundle

/** A simulator, or with [physical] a connected device from [Devicectl], whose [state] is then its transport (wired, localNetwork). */
data class SimDevice(val udid: String, val name: String, val runtime: String, val state: String, val physical: Boolean = false) {
  val booted: Boolean get() = state == "Booted"
}

/** The iOS Simulator through `xcrun simctl` (Xcode only), as vscode-swift's and Xcode's own tools drive it. Not on the EDT. */
object Simctl {
  fun devices(): List<SimDevice> = parseDevices(run("list", "devices", "available", "--json"))

  fun boot(udid: String) {
    run("boot", udid)
  }

  fun shutdown(udid: String) {
    run("shutdown", udid)
  }

  private fun run(vararg arguments: String): String {
    val output = ExecUtil.execAndGetOutput(GeneralCommandLine("xcrun", "simctl", *arguments), 60_000)
    if (output.exitCode != 0) throw ExecutionException(output.stderr.trim().ifEmpty { SwiftBundle.message("simulator.error.simctl") })
    return output.stdout
  }

  /** `simctl list devices --json`: devices grouped by runtime id, such as com.apple.CoreSimulator.SimRuntime.iOS-18-2. */
  internal fun parseDevices(json: String): List<SimDevice> {
    val byRuntime = JsonParser.parseString(json).asJsonObject.getAsJsonObject("devices") ?: return emptyList()
    return byRuntime.entrySet().flatMap { (runtime, devices) ->
      devices.asJsonArray.map { it.asJsonObject }
        .filter { it.get("isAvailable")?.asBoolean != false }
        .map { SimDevice(it.get("udid").asString, it.get("name").asString, runtimeName(runtime), it.get("state").asString) }
    }.sortedWith(compareBy({ it.runtime }, { it.name }))
  }

  internal fun runtimeName(id: String): String =
    id.substringAfterLast('.').split('-', limit = 2).let { parts -> if (parts.size == 2) parts[0] + " " + parts[1].replace('-', '.') else id }
}
