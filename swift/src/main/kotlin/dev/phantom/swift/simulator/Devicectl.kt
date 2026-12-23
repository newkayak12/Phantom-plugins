// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.util.io.FileUtil
import dev.phantom.swift.SwiftBundle

/** Physical iOS devices through `xcrun devicectl` (Xcode 15 and later), the tool Xcode itself uses for them. Not on the EDT. */
object Devicectl {
  fun devices(): List<SimDevice> {
    // devicectl writes JSON only to a file; its stdout is a human-readable table that changes between Xcode versions
    val json = FileUtil.createTempFile("phantom-devicectl", ".json", true)
    try {
      val output = ExecUtil.execAndGetOutput(GeneralCommandLine("xcrun", "devicectl", "list", "devices", "--json-output", json.path), 60_000)
      if (output.exitCode != 0) throw ExecutionException(output.stderr.trim().ifEmpty { SwiftBundle.message("device.error.devicectl") })
      return parseDevices(json.readText())
    } finally {
      FileUtil.delete(json)
    }
  }

  /**
   * `devicectl list devices --json-output`: the paired iOS devices that are not unavailable. A device that is reachable but
   * idle reports its tunnel as disconnected; devicectl and xcodebuild connect to it on demand.
   */
  internal fun parseDevices(json: String): List<SimDevice> {
    val devices = JsonParser.parseString(json).asJsonObject.getAsJsonObject("result")?.getAsJsonArray("devices") ?: return emptyList()
    return devices.map { it.asJsonObject }.mapNotNull { device ->
      val hardware = device.getAsJsonObject("hardwareProperties") ?: return@mapNotNull null
      val connection = device.getAsJsonObject("connectionProperties") ?: return@mapNotNull null
      val properties = device.getAsJsonObject("deviceProperties")
      val udid = hardware.string("udid")
      val usable = hardware.string("platform") == "iOS" && connection.string("pairingState") == "paired" &&
        connection.string("tunnelState") != "unavailable"
      if (udid == null || !usable) return@mapNotNull null
      val name = properties?.string("name") ?: hardware.string("marketingName") ?: udid
      val version = properties?.string("osVersionNumber")
      SimDevice(udid, name, if (version == null) "iOS" else "iOS $version", connection.string("transportType").orEmpty(), physical = true)
    }.sortedBy { it.name }
  }

  private fun JsonObject.string(key: String): String? = get(key)?.takeIf { it.isJsonPrimitive }?.asString
}
