// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class SimctlTest : BasePlatformTestCase() {
  // The shape of `xcrun simctl list devices available --json` (Xcode 16)
  private val json = """
    {"devices": {
      "com.apple.CoreSimulator.SimRuntime.iOS-18-2": [
        {"udid": "B2", "name": "iPhone 16", "state": "Booted", "isAvailable": true},
        {"udid": "A1", "name": "iPad Air", "state": "Shutdown", "isAvailable": true},
        {"udid": "X", "name": "Broken", "state": "Shutdown", "isAvailable": false}
      ],
      "com.apple.CoreSimulator.SimRuntime.watchOS-11-0": []
    }}
  """

  fun testDevicesFromSimctlJson() {
    assertEquals(
      listOf(SimDevice("A1", "iPad Air", "iOS 18.2", "Shutdown"), SimDevice("B2", "iPhone 16", "iOS 18.2", "Booted")),
      Simctl.parseDevices(json),
    )
    assertTrue(Simctl.parseDevices(json)[1].booted)
  }

  fun testRuntimeNames() {
    assertEquals("iOS 18.2", Simctl.runtimeName("com.apple.CoreSimulator.SimRuntime.iOS-18-2"))
    assertEquals("visionOS 2.0", Simctl.runtimeName("com.apple.CoreSimulator.SimRuntime.visionOS-2-0"))
  }

  fun testPanelListsDevices() {
    val panel = SimulatorPanel()
    panel.model.replaceAll(Simctl.parseDevices(json))
    assertEquals(2, panel.model.size)
  }
}
