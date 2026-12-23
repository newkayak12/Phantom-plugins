// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.swift.simulator

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class DevicectlTest : BasePlatformTestCase() {
  // Recorded shape of `xcrun devicectl list devices --json-output` (Xcode 16), with the names and ids replaced
  private val json = DevicectlTest::class.java.getResource("/devicectl/list-devices.json")!!.readText()

  // Paired iOS devices only: an unavailable, unpaired or watchOS device is left out
  fun testPairedIosDevicesFromDevicectlJson() {
    assertEquals(
      listOf(
        SimDevice("00008103-0011223344556677", "Test iPad", "iOS 17.6.1", "localNetwork", physical = true),
        SimDevice("00008120-000A1B2C3D4E5F60", "Test iPhone", "iOS 18.2", "wired", physical = true),
      ),
      Devicectl.parseDevices(json),
    )
  }

  fun testNoResultIsNoDevices() {
    assertEmpty(Devicectl.parseDevices("""{"info": {"outcome": "failed"}}"""))
  }

  fun testPanelListsDevicesApartFromSimulators() {
    val panel = SimulatorPanel()
    panel.deviceModel.replaceAll(Devicectl.parseDevices(json))
    assertEquals(2, panel.deviceModel.size)
    assertEquals(0, panel.model.size)
  }
}
